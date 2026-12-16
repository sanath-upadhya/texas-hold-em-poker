package io.github.sanathupadhya.auth;

import io.github.sanathupadhya.webbasics.InvalidFieldException;
import java.util.Map;

/** Optional beans the app adds to sign-up, for its own fields (an invite code, ...). */
public interface SignUpHook {

    /**
     * Step 1, once the username and address are known to be free and before the code is emailed:
     * refuse the sign-up by throwing (usually {@link InvalidFieldException}).
     */
    default void check(String username, String email, Map<String, String> details) {
    }

    /** Right after the account is created, in the same transaction. */
    default void created(AuthAccount account, String email, Map<String, String> details) {
    }
}
