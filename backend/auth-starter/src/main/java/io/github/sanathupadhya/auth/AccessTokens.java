package io.github.sanathupadhya.auth;

import java.time.Instant;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;

/**
 * Issues signed access tokens (HS256 JWTs): subject = the account id, plus a {@code username}
 * claim. The time comes from the system clock because Spring Security checks expiry against it.
 */
public class AccessTokens {

    private final JwtEncoder encoder;
    private final AuthProperties props;

    public AccessTokens(JwtEncoder encoder, AuthProperties props) {
        this.encoder = encoder;
        this.props = props;
    }

    public String issue(String accountId, String username) {
        Instant now = Instant.now();
        JwtClaimsSet claims = JwtClaimsSet.builder()
                .issuer(props.issuer())
                .subject(accountId)
                .claim("username", username)
                .issuedAt(now)
                .expiresAt(now.plus(props.tokenTtl()))
                .build();
        JwsHeader header = JwsHeader.with(MacAlgorithm.HS256).build();
        return encoder.encode(JwtEncoderParameters.from(header, claims)).getTokenValue();
    }

    /** How long a token works, in seconds. */
    public long ttlSeconds() {
        return props.tokenTtl().toSeconds();
    }
}
