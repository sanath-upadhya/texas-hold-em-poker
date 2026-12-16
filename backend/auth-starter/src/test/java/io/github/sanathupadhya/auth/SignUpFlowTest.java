package io.github.sanathupadhya.auth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import io.github.sanathupadhya.auth.accounts.DefaultAccountsAutoConfiguration;
import io.github.sanathupadhya.auth.accounts.JdbcAccounts;
import io.github.sanathupadhya.auth.reset.PasswordResets;
import io.github.sanathupadhya.auth.signup.SignUps;
import io.github.sanathupadhya.migrations.ModuleMigrationsAutoConfiguration;
import io.github.sanathupadhya.users.AccountDeletedEvent;
import io.github.sanathupadhya.users.UserDirectory;
import io.github.sanathupadhya.webbasics.ConflictException;
import io.github.sanathupadhya.webbasics.InvalidFieldException;
import io.github.sanathupadhya.webbasics.TooManyRequestsException;
import io.github.sanathupadhya.webbasics.WebBasicsAutoConfiguration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.BiConsumer;
import javax.sql.DataSource;
import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.flyway.autoconfigure.FlywayAutoConfiguration;
import org.springframework.boot.jdbc.autoconfigure.DataSourceAutoConfiguration;
import org.springframework.boot.jdbc.autoconfigure.DataSourceTransactionManagerAutoConfiguration;
import org.springframework.boot.jdbc.autoconfigure.JdbcClientAutoConfiguration;
import org.springframework.boot.jdbc.autoconfigure.JdbcTemplateAutoConfiguration;
import org.springframework.boot.test.context.assertj.AssertableApplicationContext;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.boot.transaction.autoconfigure.TransactionAutoConfiguration;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.testcontainers.junit.jupiter.Testcontainers;

/**
 * Sign-up, password reset and the default accounts against a real Postgres, as an app without
 * accounts of its own would run them.
 */
@Testcontainers(disabledWithoutDocker = true)
class SignUpFlowTest {

    private final RecordingEmails emails = new RecordingEmails();

    private final ApplicationContextRunner runner = new ApplicationContextRunner()
            .withConfiguration(AutoConfigurations.of(DataSourceAutoConfiguration.class,
                    DataSourceTransactionManagerAutoConfiguration.class, TransactionAutoConfiguration.class,
                    JdbcTemplateAutoConfiguration.class, JdbcClientAutoConfiguration.class,
                    FlywayAutoConfiguration.class, ModuleMigrationsAutoConfiguration.class,
                    WebBasicsAutoConfiguration.class, DefaultAccountsAutoConfiguration.class,
                    AuthAutoConfiguration.class))
            .withBean(io.github.sanathupadhya.auth.mail.VerificationEmailSender.class, () -> emails)
            .withPropertyValues("spring.datasource.username=" + TestDatabases.POSTGRES.getUsername(),
                    "spring.datasource.password=" + TestDatabases.POSTGRES.getPassword(),
                    "auth.jwt-secret=test-only-secret-that-is-at-least-32-bytes");

    private void run(ApplicationContextRunner r, BiConsumer<AssertableApplicationContext, JdbcClient> test) {
        r.withPropertyValues("spring.datasource.url=" + TestDatabases.newDatabaseUrl()).run(context -> {
            assertThat(context).hasNotFailed();
            test.accept(context, JdbcClient.create(context.getBean(DataSource.class)));
        });
    }

    private void run(BiConsumer<AssertableApplicationContext, JdbcClient> test) {
        run(runner, test);
    }

    @Test
    void bringsItsOwnTables() {
        run((context, jdbc) -> {
            assertThat(jdbc.sql("SELECT version FROM flyway_auth_history WHERE type = 'SQL'")
                    .query(String.class).list()).containsExactly("1");
            assertThat(jdbc.sql("SELECT version FROM flyway_auth_accounts_history WHERE type = 'SQL'")
                    .query(String.class).list()).containsExactly("1");
            assertThat(context).hasSingleBean(JdbcAccounts.class).hasSingleBean(SignUps.class)
                    .hasSingleBean(PasswordResets.class);
        });
    }

    @Test
    void signUpThenLogIn() {
        run((context, jdbc) -> {
            SignUps signUps = context.getBean(SignUps.class);
            CodeSent sent = signUps.start(" Alice ", "Alice@Example.com", "password1", Map.of());
            assertThat(sent.email()).isEqualTo("a•••@example.com");
            assertThat(emails.sent).singleElement().satisfies(e -> {
                assertThat(e.to()).isEqualTo("alice@example.com");
                assertThat(e.username()).isEqualTo("Alice");
            });

            SignedIn signedIn = signUps.verify(sent.id(), emails.lastCode());

            assertThat(signedIn.account().username()).isEqualTo("Alice");
            assertThat(signedIn.accessToken()).isNotBlank();
            assertThat(count(jdbc, "pending_registrations")).isZero();
            SignedIn again = context.getBean(LoginService.class).login("ALICE@example.com", "password1", "1.2.3.4");
            assertThat(again.account().id()).isEqualTo(signedIn.account().id());
            assertThat(context.getBean(AuthAccounts.class).authoritiesIfActive(again.account().id()).orElseThrow())
                    .extracting(Object::toString).containsExactly("ROLE_USER");
            assertThat(context.getBean(UserDirectory.class).findByUsername("alice")).isPresent();
            assertThatThrownBy(() -> signUps.start("alice", "other@example.com", "password1", Map.of()))
                    .isInstanceOf(ConflictException.class);
        });
    }

    @Test
    void wrongCodesCountAndTheFifthDiscardsTheSignUp() {
        run((context, jdbc) -> {
            SignUps signUps = context.getBean(SignUps.class);
            UUID id = signUps.start("bob", "bob@example.com", "password1", Map.of()).id();
            String wrong = emails.lastCode().equals("000000") ? "111111" : "000000";
            for (int remaining = 4; remaining >= 1; remaining--) {
                int expected = remaining;
                assertThatThrownBy(() -> signUps.verify(id, wrong)).isInstanceOfSatisfying(
                        InvalidCodeException.class, e -> assertThat(e.getAttemptsRemaining()).isEqualTo(expected));
            }
            assertThatThrownBy(() -> signUps.verify(id, wrong)).isInstanceOf(InvalidCodeException.class);
            assertThat(count(jdbc, "pending_registrations")).isZero();
            assertThatThrownBy(() -> signUps.verify(id, emails.lastCode()))
                    .isInstanceOf(RegistrationNotFoundException.class);
        });
    }

    @Test
    void aSecondCodeWaitsForTheCooldown() {
        run((context, jdbc) -> {
            SignUps signUps = context.getBean(SignUps.class);
            UUID id = signUps.start("carol", "carol@example.com", "password1", Map.of()).id();
            assertThatThrownBy(() -> signUps.resend(id)).isInstanceOfSatisfying(TooManyRequestsException.class,
                    e -> assertThat(e.getMessage()).isEqualTo("Please wait before requesting another code."));
            assertThat(emails.sent).hasSize(1);
        });
    }

    @Test
    void hooksSeeTheDetails() {
        List<String> created = new ArrayList<>();
        SignUpHook hook = new SignUpHook() {
            @Override
            public void check(String username, String email, Map<String, String> details) {
                if ("bad".equals(details.get("inviteCode"))) {
                    throw new InvalidFieldException("inviteCode", "No such invite");
                }
            }

            @Override
            public void created(AuthAccount account, String email, Map<String, String> details) {
                created.add(account.username() + ":" + details.get("inviteCode"));
            }
        };
        run(runner.withBean(SignUpHook.class, () -> hook), (context, jdbc) -> {
            SignUps signUps = context.getBean(SignUps.class);
            assertThatThrownBy(() -> signUps.start("dan", "dan@example.com", "password1",
                    Map.of("inviteCode", "bad"))).isInstanceOf(InvalidFieldException.class);
            assertThat(emails.sent).isEmpty();

            UUID id = signUps.start("dan", "dan@example.com", "password1", Map.of("inviteCode", "ABCD1234")).id();
            signUps.verify(id, emails.lastCode());
            assertThat(created).containsExactly("dan:ABCD1234");
        });
    }

    @Test
    void resetThePassword() {
        run((context, jdbc) -> {
            SignUps signUps = context.getBean(SignUps.class);
            signUps.verify(signUps.start("erin", "erin@example.com", "password1", Map.of()).id(), emails.lastCode());
            PasswordResets resets = context.getBean(PasswordResets.class);

            CodeSent unknown = resets.start("nobody@example.com");
            assertThat(unknown.email()).isEqualTo("n•••@example.com");
            assertThat(emails.sent).hasSize(1);

            CodeSent sent = resets.start("ERIN@example.com");
            assertThat(emails.sent.getLast().kind()).isEqualTo("reset");
            SignedIn signedIn = resets.confirm(sent.id(), emails.lastCode(), "password2");

            assertThat(signedIn.account().username()).isEqualTo("erin");
            // The unknown address keeps its row (it answers like a real one); erin's is gone.
            assertThat(jdbc.sql("SELECT email FROM password_resets").query(String.class).list())
                    .containsExactly("nobody@example.com");
            LoginService login = context.getBean(LoginService.class);
            assertThat(login.login("erin", "password2", "1.2.3.4").account().username()).isEqualTo("erin");
            assertThatThrownBy(() -> login.login("erin", "password1", "1.2.3.4"))
                    .isInstanceOf(InvalidCredentialsException.class);
        });
    }

    @Test
    void aDeletedAccountLosesItsResets() {
        run((context, jdbc) -> {
            SignUps signUps = context.getBean(SignUps.class);
            String id = signUps.verify(signUps.start("finn", "finn@example.com", "password1", Map.of()).id(),
                    emails.lastCode()).account().id();
            context.getBean(PasswordResets.class).start("finn@example.com");
            assertThat(count(jdbc, "password_resets")).isOne();

            context.publishEvent(new AccountDeletedEvent(UUID.fromString(id), Instant.now()));

            assertThat(count(jdbc, "password_resets")).isZero();
        });
    }

    @Test
    void anAppWithItsOwnAccountsGetsNoUsersTable() {
        run(runner.withBean(AuthAccounts.class, TestAccounts::new)
                .withBean(AccountRegistry.class, () -> new AccountRegistry() {
                    @Override
                    public void ensureAvailable(String username, String email) {
                    }

                    @Override
                    public AuthAccount create(NewAccount account) {
                        throw new UnsupportedOperationException();
                    }

                    @Override
                    public java.util.Optional<AuthAccount> findById(String accountId) {
                        return java.util.Optional.empty();
                    }

                    @Override
                    public void changePassword(String accountId, String passwordHash) {
                    }
                }), (context, jdbc) -> {
                    assertThat(context).doesNotHaveBean(JdbcAccounts.class).hasSingleBean(SignUps.class);
                    assertThat(jdbc.sql("SELECT to_regclass('users') IS NULL").query(Boolean.class).single()).isTrue();
                    assertThat(jdbc.sql("SELECT to_regclass('pending_registrations') IS NOT NULL")
                            .query(Boolean.class).single()).isTrue();
                });
    }

    private static int count(JdbcClient jdbc, String table) {
        return jdbc.sql("SELECT count(*) FROM " + table).query(Integer.class).single();
    }
}
