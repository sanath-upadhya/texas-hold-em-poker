package com.poker.holdem.config;

import com.nimbusds.jose.jwk.source.ImmutableSecret;
import com.poker.holdem.friends.Presence;
import com.poker.holdem.persistence.repository.UserRepository;
import io.github.sanathupadhya.webbasics.RequestLoggingFilter;
import io.github.sanathupadhya.webbasics.RequestUserResolver;
import java.nio.charset.StandardCharsets;
import java.util.List;
import javax.crypto.SecretKey;
import javax.crypto.spec.SecretKeySpec;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.Customizer;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.crypto.factory.PasswordEncoderFactories;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtValidators;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.security.oauth2.jwt.NimbusJwtEncoder;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.security.oauth2.server.resource.web.authentication.BearerTokenAuthenticationFilter;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.context.SecurityContextHolderFilter;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.CorsConfigurationSource;
import org.springframework.web.cors.UrlBasedCorsConfigurationSource;

/**
 * Stateless API security: every request outside {@code /api/auth/**} must carry a valid
 * {@code Authorization: Bearer <jwt>} header. No server-side sessions are created. Staff paths
 * also need a role ({@code /api/analytics/**}: Analytics or Admin, {@code /api/admin/**}: Admin).
 */
@Configuration(proxyBeanMethods = false)
@EnableConfigurationProperties({AuthProperties.class, CorsProperties.class})
public class SecurityConfig {

    /** Value of the {@code iss} claim; tokens from anywhere else are rejected. */
    public static final String TOKEN_ISSUER = "holdem";

    @Bean
    SecurityFilterChain apiSecurity(HttpSecurity http, UserRepository users, Presence presence,
            RequestLoggingFilter requestLog) throws Exception {
        http
                // CSRF attacks rely on cookies being sent automatically; bearer tokens aren't.
                .csrf(csrf -> csrf.disable())
                .cors(Customizer.withDefaults())
                .sessionManagement(s -> s.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .authorizeHttpRequests(auth -> auth
                        .requestMatchers(HttpMethod.POST, "/api/auth/register", "/api/auth/register/verify",
                                "/api/auth/register/resend", "/api/auth/login",
                                "/api/auth/password-reset", "/api/auth/password-reset/confirm",
                                "/api/auth/password-reset/resend").permitAll()
                        // Who an invite is from, shown on the sign-up page.
                        .requestMatchers(HttpMethod.GET, "/api/invite-codes/*").permitAll()
                        .requestMatchers(HttpMethod.GET, "/actuator/health", "/actuator/health/**").permitAll()
                        // Metrics for Alloy: only reachable inside the Compose network (nginx doesn't forward /actuator).
                        .requestMatchers(HttpMethod.GET, "/actuator/prometheus").permitAll()
                        // API description (OpenAPI) and its browsable UI; the frontend generates types from it.
                        .requestMatchers(HttpMethod.GET, "/v3/api-docs", "/v3/api-docs/**",
                                "/swagger-ui.html", "/swagger-ui/**").permitAll()
                        // The table WebSocket checks its own one-time ticket during the handshake.
                        .requestMatchers(HttpMethod.GET, "/ws").permitAll()
                        .requestMatchers("/error").permitAll()
                        // Staff pages: the role is read from the database on every request
                        // (AccountAuthenticationConverter). Others get 403.
                        .requestMatchers("/api/analytics/**").hasRole("ANALYTICS")
                        .requestMatchers("/api/admin/**").hasRole("ADMIN")
                        .anyRequest().authenticated())
                .oauth2ResourceServer(oauth -> oauth.jwt(jwt -> jwt
                        .jwtAuthenticationConverter(new AccountAuthenticationConverter(users))))
                // One log line per request; inside the chain so it sees the user and 401/403s.
                .addFilterAfter(requestLog, SecurityContextHolderFilter.class)
                // Friends see a player online while they use the app.
                .addFilterAfter(new LastSeenFilter(presence), BearerTokenAuthenticationFilter.class);
        return http.build();
    }

    /** The request log's {@code user=}: the username claim of the signed-in player's token. */
    @Bean
    RequestUserResolver requestUserResolver() {
        return request -> {
            Authentication auth = SecurityContextHolder.getContext().getAuthentication();
            if (auth instanceof JwtAuthenticationToken jwt) {
                String username = jwt.getToken().getClaimAsString("username");
                return username != null ? username : jwt.getName();
            }
            return null;
        };
    }

    /** BCrypt by default; stored hashes are prefixed (e.g. {@code {bcrypt}}) so the algorithm can change later. */
    @Bean
    PasswordEncoder passwordEncoder() {
        return PasswordEncoderFactories.createDelegatingPasswordEncoder();
    }

    @Bean
    JwtEncoder jwtEncoder(AuthProperties props) {
        return new NimbusJwtEncoder(new ImmutableSecret<>(signingKey(props)));
    }

    @Bean
    JwtDecoder jwtDecoder(AuthProperties props) {
        NimbusJwtDecoder decoder = NimbusJwtDecoder.withSecretKey(signingKey(props))
                .macAlgorithm(MacAlgorithm.HS256)
                .build();
        decoder.setJwtValidator(JwtValidators.createDefaultWithIssuer(TOKEN_ISSUER));
        return decoder;
    }

    @Bean
    CorsConfigurationSource corsConfigurationSource(CorsProperties props) {
        CorsConfiguration config = new CorsConfiguration();
        config.setAllowedOrigins(props.allowedOrigins());
        config.setAllowedMethods(List.of("GET", "POST", "PUT", "PATCH", "DELETE", "OPTIONS"));
        config.setAllowedHeaders(List.of("Authorization", "Content-Type"));
        UrlBasedCorsConfigurationSource source = new UrlBasedCorsConfigurationSource();
        source.registerCorsConfiguration("/api/**", config);
        return source;
    }

    private static SecretKey signingKey(AuthProperties props) {
        return new SecretKeySpec(props.jwtSecret().getBytes(StandardCharsets.UTF_8), "HmacSHA256");
    }
}
