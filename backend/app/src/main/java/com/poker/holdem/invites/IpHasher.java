package com.poker.holdem.invites;

import io.github.sanathupadhya.auth.AuthProperties;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.util.HexFormat;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import org.springframework.stereotype.Component;

/**
 * Turns an IP address into a keyed hash, so two sign-ups from one address can be compared without
 * storing the address. The key is derived from the JWT secret (no extra secret to manage); a new
 * JWT secret only means old hashes no longer match.
 */
@Component
public class IpHasher {

    private final SecretKeySpec key;

    public IpHasher(AuthProperties auth) {
        try {
            byte[] derived = MessageDigest.getInstance("SHA-256")
                    .digest(("invite-ip-hash|" + auth.jwtSecret()).getBytes(StandardCharsets.UTF_8));
            this.key = new SecretKeySpec(derived, "HmacSHA256");
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException(e);
        }
    }

    /** The hash of the address, or null if there is none. */
    public String hash(String ip) {
        if (ip == null || ip.isBlank()) {
            return null;
        }
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(key);
            return HexFormat.of().formatHex(mac.doFinal(ip.strip().getBytes(StandardCharsets.UTF_8)));
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException(e);
        }
    }
}
