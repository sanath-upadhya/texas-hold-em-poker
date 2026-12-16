package io.github.sanathupadhya.auth.web;

import io.github.sanathupadhya.auth.SignedIn;
import io.github.sanathupadhya.auth.reset.PasswordResets;
import io.github.sanathupadhya.auth.signup.SignUps;
import io.github.sanathupadhya.auth.web.SignUpRequests.ForgotPasswordRequest;
import io.github.sanathupadhya.auth.web.SignUpRequests.RegisterRequest;
import io.github.sanathupadhya.auth.web.SignUpRequests.ResendRequest;
import io.github.sanathupadhya.auth.web.SignUpRequests.ResendResetRequest;
import io.github.sanathupadhya.auth.web.SignUpRequests.ResetPasswordRequest;
import io.github.sanathupadhya.auth.web.SignUpRequests.VerifyRequest;
import jakarta.validation.Valid;
import java.util.Map;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/**
 * Sign-up and forgot password under {@code /api/auth} (add them to your security chain's
 * {@code permitAll}). Off with {@code auth.web=false}, to take your own fields and call
 * {@link SignUps} and {@link PasswordResets} yourself.
 */
@RestController
@RequestMapping("/api/auth")
public class SignUpController {

    private final SignUps signUps;
    private final PasswordResets resets;

    public SignUpController(SignUps signUps, PasswordResets resets) {
        this.signUps = signUps;
        this.resets = resets;
    }

    /** Step 1 of sign-up: emails a 6-digit code. No account exists yet. */
    @PostMapping("/register")
    @ResponseStatus(HttpStatus.ACCEPTED)
    public CodeSentResponse register(@Valid @RequestBody RegisterRequest request) {
        return CodeSentResponse.from(signUps.start(request.username(), request.email(), request.password(), Map.of()));
    }

    /** Step 2: with the right code the account is created and signed in. */
    @PostMapping("/register/verify")
    @ResponseStatus(HttpStatus.CREATED)
    public TokenResponse verify(@Valid @RequestBody VerifyRequest request) {
        return token(signUps.verify(request.registrationId(), request.code()));
    }

    /** A new code with a fresh expiry; the previous one stops working. */
    @PostMapping("/register/resend")
    @ResponseStatus(HttpStatus.ACCEPTED)
    public CodeSentResponse resend(@Valid @RequestBody ResendRequest request) {
        return CodeSentResponse.from(signUps.resend(request.registrationId()));
    }

    /** Forgot password, step 1: the same answer whether or not the address has an account. */
    @PostMapping("/password-reset")
    @ResponseStatus(HttpStatus.ACCEPTED)
    public CodeSentResponse forgotPassword(@Valid @RequestBody ForgotPasswordRequest request) {
        return CodeSentResponse.from(resets.start(request.email()));
    }

    /** Step 2: with the right code the password is replaced and the account signed in. */
    @PostMapping("/password-reset/confirm")
    public TokenResponse resetPassword(@Valid @RequestBody ResetPasswordRequest request) {
        return token(resets.confirm(request.resetId(), request.code(), request.newPassword()));
    }

    @PostMapping("/password-reset/resend")
    @ResponseStatus(HttpStatus.ACCEPTED)
    public CodeSentResponse resendResetCode(@Valid @RequestBody ResendResetRequest request) {
        return CodeSentResponse.from(resets.resend(request.resetId()));
    }

    static TokenResponse token(SignedIn in) {
        return new TokenResponse(in.accessToken(), "Bearer", in.expiresIn(),
                new SignedInUserResponse(in.account().id(), in.account().username()));
    }
}
