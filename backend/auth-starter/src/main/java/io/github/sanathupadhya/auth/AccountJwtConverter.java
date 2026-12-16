package io.github.sanathupadhya.auth;

import java.util.Collection;
import org.springframework.core.convert.converter.Converter;
import org.springframework.security.authentication.AbstractAuthenticationToken;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.InvalidBearerTokenException;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;

/**
 * Turns a valid token into the signed-in account, asking {@link AuthAccounts} on every request:
 * tokens of deleted, locked or missing accounts get a 401 straight away instead of working until
 * they expire, and the authorities (roles) come from the app, not the token, so changes apply at
 * once. Plug it in with {@code oauth2ResourceServer(o -> o.jwt(j -> j.jwtAuthenticationConverter(it)))}.
 */
public class AccountJwtConverter implements Converter<Jwt, AbstractAuthenticationToken> {

    private final AuthAccounts accounts;

    public AccountJwtConverter(AuthAccounts accounts) {
        this.accounts = accounts;
    }

    @Override
    public AbstractAuthenticationToken convert(Jwt jwt) {
        String subject = jwt.getSubject();
        Collection<? extends GrantedAuthority> authorities = (subject == null || subject.isBlank()
                ? java.util.Optional.<Collection<? extends GrantedAuthority>>empty()
                : accounts.authoritiesIfActive(subject))
                .orElseThrow(() -> new InvalidBearerTokenException("This account was deleted or locked"));
        return new JwtAuthenticationToken(jwt, authorities);
    }
}
