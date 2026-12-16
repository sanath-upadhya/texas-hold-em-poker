package com.poker.holdem.config;

import com.poker.holdem.friends.Presence;
import io.github.sanathupadhya.auth.AccountJwtConverter;
import io.github.sanathupadhya.webbasics.RequestLoggingFilter;
import io.github.sanathupadhya.webbasics.RequestUserResolver;
import java.util.List;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.Customizer;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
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
 * Tokens, their decoder, the password encoder and the account check per request come from
 * auth-starter ({@code auth.*}, accounts from {@code user/UserAuthAccounts}).
 */
@Configuration(proxyBeanMethods = false)
@EnableConfigurationProperties({SignupProperties.class, CorsProperties.class})
public class SecurityConfig {

    @Bean
    SecurityFilterChain apiSecurity(HttpSecurity http, AccountJwtConverter accounts, Presence presence,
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
                        // (AccountJwtConverter, UserAuthAccounts). Others get 403.
                        .requestMatchers("/api/analytics/**").hasRole("ANALYTICS")
                        .requestMatchers("/api/admin/**").hasRole("ADMIN")
                        .anyRequest().authenticated())
                .oauth2ResourceServer(oauth -> oauth.jwt(jwt -> jwt
                        .jwtAuthenticationConverter(accounts)))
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
}
