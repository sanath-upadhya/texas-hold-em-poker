package io.github.sanathupadhya.auth.web;

/** Returned by login. {@code expiresIn} is in seconds; send the token as {@code Authorization: Bearer}. */
public record TokenResponse(String accessToken, String tokenType, long expiresIn, SignedInUserResponse user) {

    @Override
    public String toString() {
        return "TokenResponse[accessToken=***, tokenType=" + tokenType + ", expiresIn=" + expiresIn
                + ", user=" + user + "]";
    }
}
