package io.github.sanathupadhya.auth;

import com.nimbusds.jose.jwk.source.ImmutableSecret;
import io.github.sanathupadhya.auth.limit.FailureCounter;
import io.github.sanathupadhya.auth.limit.LocalFailureCounter;
import io.github.sanathupadhya.auth.limit.LoginLimiter;
import io.github.sanathupadhya.auth.limit.ValkeyFailureCounter;
import io.github.sanathupadhya.auth.codes.VerificationCodes;
import io.github.sanathupadhya.auth.mail.SmtpVerificationEmailSender;
import io.github.sanathupadhya.auth.mail.VerificationEmailSender;
import io.github.sanathupadhya.auth.reset.PasswordResets;
import io.github.sanathupadhya.auth.signup.SignUps;
import io.github.sanathupadhya.auth.web.LoginController;
import io.github.sanathupadhya.auth.web.SignUpController;
import io.github.sanathupadhya.migrations.ModuleMigration;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import javax.crypto.SecretKey;
import javax.crypto.spec.SecretKeySpec;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.security.crypto.factory.PasswordEncoderFactories;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtValidators;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.security.oauth2.jwt.NimbusJwtEncoder;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.util.ClassUtils;

/**
 * Sign-in, from the app's {@link AuthAccounts} (required for login and the converter) and
 * {@code auth.*} settings: the token encoder and decoder (HS256, {@code auth.jwt-secret}, issuer
 * checked), a delegating {@link PasswordEncoder} (BCrypt), the failed-login limit, {@link LoginService},
 * {@link AccountJwtConverter} for the app's security chain, the problem details, and
 * {@code POST /api/auth/login} unless {@code auth.web=false}. With an {@link AccountRegistry}, a
 * database ({@link JdbcClient}) and a way to send the codes (the starter's SMTP sender over Spring's
 * {@code JavaMailSender}, or the app's {@link VerificationEmailSender}) also sign-up and password
 * reset ({@link SignUps}, {@link PasswordResets}, tables from module migration {@code auth}), served
 * under {@code /api/auth} with the login. Each bean backs off for the app's own.
 */
@AutoConfiguration(
        afterName = {"io.github.sanathupadhya.webbasics.WebBasicsAutoConfiguration",
                "org.springframework.boot.jdbc.autoconfigure.JdbcClientAutoConfiguration",
                "org.springframework.boot.transaction.autoconfigure.TransactionAutoConfiguration",
                "org.springframework.boot.hibernate.autoconfigure.HibernateJpaAutoConfiguration",
                "org.springframework.boot.mail.autoconfigure.MailSenderAutoConfiguration"},
        beforeName = "org.springframework.boot.security.oauth2.server.resource.autoconfigure.OAuth2ResourceServerAutoConfiguration")
@EnableConfigurationProperties(AuthProperties.class)
public class AuthAutoConfiguration {

    /** BCrypt by default; stored hashes are prefixed (e.g. {@code {bcrypt}}) so the algorithm can change later. */
    @Bean
    @ConditionalOnMissingBean
    PasswordEncoder passwordEncoder() {
        return PasswordEncoderFactories.createDelegatingPasswordEncoder();
    }

    @Bean
    @ConditionalOnMissingBean
    JwtEncoder jwtEncoder(AuthProperties props) {
        return new NimbusJwtEncoder(new ImmutableSecret<>(signingKey(props)));
    }

    @Bean
    @ConditionalOnMissingBean
    JwtDecoder jwtDecoder(AuthProperties props) {
        NimbusJwtDecoder decoder = NimbusJwtDecoder.withSecretKey(signingKey(props))
                .macAlgorithm(MacAlgorithm.HS256)
                .build();
        decoder.setJwtValidator(JwtValidators.createDefaultWithIssuer(props.issuer()));
        return decoder;
    }

    @Bean
    @ConditionalOnMissingBean
    AccessTokens accessTokens(JwtEncoder jwtEncoder, AuthProperties props) {
        return new AccessTokens(jwtEncoder, props);
    }

    /** Valkey when {@code auth.login-limit.valkey-url} is set, so all servers share the counts. */
    @Bean(destroyMethod = "close")
    @ConditionalOnMissingBean
    FailureCounter loginFailureCounter(AuthProperties props, Clock clock) {
        String url = props.loginLimit().valkeyUrl();
        if (url.isEmpty()) {
            return new LocalFailureCounter(clock);
        }
        if (!ClassUtils.isPresent("io.lettuce.core.RedisClient", AuthAutoConfiguration.class.getClassLoader())) {
            throw new IllegalStateException("auth.login-limit.valkey-url is set but io.lettuce:lettuce-core "
                    + "isn't on the classpath. Add it, or leave the setting empty.");
        }
        return new ValkeyFailureCounter(url);
    }

    @Bean
    @ConditionalOnMissingBean
    LoginLimiter loginLimiter(FailureCounter loginFailureCounter, AuthProperties props) {
        return new LoginLimiter(loginFailureCounter, props.loginLimit());
    }

    @Bean
    @ConditionalOnMissingBean
    @ConditionalOnBean(AuthAccounts.class)
    LoginService loginService(AuthAccounts accounts, PasswordEncoder passwordEncoder, AccessTokens tokens,
                              LoginLimiter limiter, ApplicationEventPublisher events, AuthProperties props) {
        return new LoginService(accounts, passwordEncoder, tokens, limiter, events, props);
    }

    @Bean
    @ConditionalOnMissingBean
    @ConditionalOnBean(AuthAccounts.class)
    AccountJwtConverter accountJwtConverter(AuthAccounts accounts) {
        return new AccountJwtConverter(accounts);
    }

    @Bean
    @ConditionalOnMissingBean
    @ConditionalOnWebApplication(type = ConditionalOnWebApplication.Type.SERVLET)
    AuthProblemsAdvice authProblemsAdvice() {
        return new AuthProblemsAdvice();
    }

    @Bean
    @ConditionalOnMissingBean
    @ConditionalOnBean(LoginService.class)
    @ConditionalOnWebApplication(type = ConditionalOnWebApplication.Type.SERVLET)
    @ConditionalOnProperty(prefix = "auth", name = "web", havingValue = "true", matchIfMissing = true)
    LoginController loginController(LoginService logins) {
        return new LoginController(logins);
    }

    /** The sign-up and reset tables. */
    @Bean
    ModuleMigration authMigration() {
        return ModuleMigration.of("auth");
    }

    @Bean
    @ConditionalOnMissingBean
    VerificationCodes verificationCodes() {
        return new VerificationCodes();
    }

    /** Code emails over SMTP, unless the app sends them itself. */
    @Configuration(proxyBeanMethods = false)
    @ConditionalOnClass(JavaMailSender.class)
    static class MailConfiguration {

        @Bean
        @ConditionalOnMissingBean(VerificationEmailSender.class)
        @ConditionalOnBean(JavaMailSender.class)
        SmtpVerificationEmailSender smtpVerificationEmailSender(JavaMailSender mailSender, AuthProperties props) {
            return new SmtpVerificationEmailSender(mailSender, props.mail());
        }
    }

    @Bean
    @ConditionalOnMissingBean
    @ConditionalOnBean({AccountRegistry.class, AuthAccounts.class, JdbcClient.class, PlatformTransactionManager.class,
            VerificationEmailSender.class})
    SignUps signUps(JdbcClient jdbc, PlatformTransactionManager transactions, AccountRegistry registry,
                    ObjectProvider<SignUpHook> hooks, PasswordEncoder passwordEncoder, VerificationCodes codes,
                    VerificationEmailSender emailSender, AccessTokens tokens, AuthProperties props, Clock clock) {
        return new SignUps(jdbc, new TransactionTemplate(transactions), registry, hooks.orderedStream().toList(),
                passwordEncoder, codes, emailSender, tokens, props.codes(), clock);
    }

    @Bean
    @ConditionalOnMissingBean
    @ConditionalOnBean(SignUps.class)
    PasswordResets passwordResets(JdbcClient jdbc, PlatformTransactionManager transactions, AuthAccounts accounts,
                                  AccountRegistry registry, PasswordEncoder passwordEncoder, VerificationCodes codes,
                                  VerificationEmailSender emailSender, AccessTokens tokens, AuthProperties props,
                                  Clock clock) {
        return new PasswordResets(jdbc, new TransactionTemplate(transactions), accounts, registry, passwordEncoder,
                codes, emailSender, tokens, props, clock);
    }

    @Bean
    @ConditionalOnMissingBean
    @ConditionalOnBean(PasswordResets.class)
    @ConditionalOnWebApplication(type = ConditionalOnWebApplication.Type.SERVLET)
    @ConditionalOnProperty(prefix = "auth", name = "web", havingValue = "true", matchIfMissing = true)
    SignUpController signUpController(SignUps signUps, PasswordResets resets) {
        return new SignUpController(signUps, resets);
    }

    private static SecretKey signingKey(AuthProperties props) {
        return new SecretKeySpec(props.jwtSecret().getBytes(StandardCharsets.UTF_8), "HmacSHA256");
    }
}
