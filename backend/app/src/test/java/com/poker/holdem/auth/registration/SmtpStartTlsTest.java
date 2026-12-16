package com.poker.holdem.auth.registration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import io.github.sanathupadhya.auth.AuthProperties;
import io.github.sanathupadhya.auth.EmailDeliveryException;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.ImportAutoConfiguration;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.mail.autoconfigure.MailSenderAutoConfiguration;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;
import org.springframework.mail.javamail.JavaMailSenderImpl;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

/**
 * The production mail settings (STARTTLS required, SMTP login) against Mailpit with a self-signed
 * certificate and a login, as Brevo's relay wants; and against a server that offers no STARTTLS,
 * which the app must refuse rather than send the login and the codes in plain text.
 */
@SpringBootTest(classes = SmtpStartTlsTest.Config.class, properties = {
        "VAULT_CREDENTIALS_DIR=${java.io.tmpdir}/holdem-smtp-test",
        "MAIL_STARTTLS=true",
        "spring.mail.username=holdem@smtp.test",
        "app.auth.jwt-secret=test-only-secret-that-is-at-least-32-bytes",
        // The test server's certificate is self-signed; the real relay's is checked.
        "spring.mail.properties.mail.smtp.ssl.trust=*"})
@Testcontainers(disabledWithoutDocker = true)
class SmtpStartTlsTest {

    @Container
    static final GenericContainer<?> MAILPIT = new GenericContainer<>("axllent/mailpit:v1.34.1")
            .withExposedPorts(1025, 8025)
            .withEnv("MP_SMTP_TLS_CERT", "sans:localhost")
            .withEnv("MP_SMTP_TLS_KEY", "sans:localhost")
            .withEnv("MP_SMTP_REQUIRE_STARTTLS", "true")
            .withEnv("MP_SMTP_AUTH", "holdem@smtp.test:smtp-key");

    @Container
    static final GenericContainer<?> NO_TLS = new GenericContainer<>("axllent/mailpit:v1.34.1")
            .withExposedPorts(1025)
            .withEnv("MP_SMTP_AUTH_ACCEPT_ANY", "true")
            .withEnv("MP_SMTP_AUTH_ALLOW_INSECURE", "true");

    // The key as production hands it over: a file named after the property, in the folder the
    // backends import one property per file from (infra/openbao/init.sh, VAULT_CREDENTIALS_DIR).
    static {
        try {
            Path dir = Files.createDirectories(Path.of(System.getProperty("java.io.tmpdir"), "holdem-smtp-test"));
            Files.writeString(dir.resolve("spring.mail.password"), "smtp-key");
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    @DynamicPropertySource
    static void mail(DynamicPropertyRegistry registry) {
        registry.add("spring.mail.host", MAILPIT::getHost);
        registry.add("spring.mail.port", () -> MAILPIT.getMappedPort(1025));
    }

    @Configuration(proxyBeanMethods = false)
    @ImportAutoConfiguration(MailSenderAutoConfiguration.class)
    @EnableConfigurationProperties(AuthProperties.class)
    @Import(SmtpVerificationEmailSender.class)
    static class Config {
    }

    @Autowired
    SmtpVerificationEmailSender sender;

    @Autowired
    JavaMailSenderImpl mailSender;

    @Test
    void sendsOverStartTlsWithLogin() throws Exception {
        sender.sendCode("player@example.com", "player", "123456", Duration.ofMinutes(10));

        String messages = HttpClient.newHttpClient().send(
                HttpRequest.newBuilder(URI.create("http://" + MAILPIT.getHost() + ":"
                        + MAILPIT.getMappedPort(8025) + "/api/v1/messages")).build(),
                HttpResponse.BodyHandlers.ofString()).body();
        assertThat(messages).contains("player@example.com").contains("123456");
    }

    @Test
    void wrongKeyIsRefused() {
        JavaMailSenderImpl wrong = copy(mailSender);
        wrong.setPassword("not-the-key");

        assertThatThrownBy(() -> send(wrong)).isInstanceOf(EmailDeliveryException.class);
    }

    @Test
    void serverWithoutStartTlsIsRefused() {
        JavaMailSenderImpl noTls = copy(mailSender);
        noTls.setHost(NO_TLS.getHost());
        noTls.setPort(NO_TLS.getMappedPort(1025));

        assertThatThrownBy(() -> send(noTls)).isInstanceOf(EmailDeliveryException.class)
                .rootCause().hasMessageContaining("STARTTLS");
    }

    private static JavaMailSenderImpl copy(JavaMailSenderImpl from) {
        JavaMailSenderImpl to = new JavaMailSenderImpl();
        to.setHost(from.getHost());
        to.setPort(from.getPort());
        to.setUsername(from.getUsername());
        to.setPassword(from.getPassword());
        to.setJavaMailProperties(from.getJavaMailProperties());
        return to;
    }

    private static void send(JavaMailSenderImpl mailSender) {
        new SmtpVerificationEmailSender(mailSender,
                new AuthProperties("x".repeat(32), null, null, null, null, null, null,
                        new AuthProperties.Mail("a@b.c", null)))
                .sendCode("player@example.com", "player", "654321", Duration.ofMinutes(10));
    }
}
