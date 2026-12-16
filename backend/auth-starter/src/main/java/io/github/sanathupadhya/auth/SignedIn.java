package io.github.sanathupadhya.auth;

/** A successful login: the account and its new access token ({@code expiresIn} in seconds). */
public record SignedIn(AuthAccount account, String accessToken, long expiresIn) {

    @Override
    public String toString() {
        return "SignedIn[account=" + account + ", accessToken=***, expiresIn=" + expiresIn + "]";
    }
}
