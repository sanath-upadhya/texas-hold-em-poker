package com.poker.holdem.invites;

import io.github.sanathupadhya.auth.AuthAccount;
import io.github.sanathupadhya.auth.SignUpHook;
import io.github.sanathupadhya.webbasics.InvalidFieldException;
import java.util.Map;
import java.util.UUID;
import org.springframework.stereotype.Component;

/**
 * Invites in auth-starter's sign-up: a typed invite code must exist (step 1), and the new account
 * is recorded as invited (referral, friends with the inviter). The codes and the address hash ride
 * in the sign-up's details under the keys below.
 */
@Component
public class InviteSignUpHook implements SignUpHook {

    public static final String INVITE_CODE = "inviteCode";
    public static final String TABLE_INVITE_CODE = "tableInviteCode";
    public static final String SIGNUP_IP_HASH = "signupIpHash";

    private final Invites invites;

    InviteSignUpHook(Invites invites) {
        this.invites = invites;
    }

    @Override
    public void check(String username, String email, Map<String, String> details) {
        String code = details.get(INVITE_CODE);
        if (code != null && invites.lookup(code).isEmpty()) {
            throw new InvalidFieldException("inviteCode", "No invite with that code. Check it, or leave it empty.");
        }
    }

    @Override
    public void created(AuthAccount account, String email, Map<String, String> details) {
        invites.recordSignUp(UUID.fromString(account.id()), details.get(INVITE_CODE), details.get(TABLE_INVITE_CODE),
                details.get(SIGNUP_IP_HASH));
    }
}
