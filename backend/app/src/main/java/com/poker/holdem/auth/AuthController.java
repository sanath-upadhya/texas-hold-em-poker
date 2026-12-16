package com.poker.holdem.auth;

import com.poker.holdem.auth.dto.AuthResponse;
import com.poker.holdem.auth.dto.LoginRequest;
import com.poker.holdem.auth.dto.PendingRegistrationResponse;
import com.poker.holdem.auth.dto.RegisterRequest;
import com.poker.holdem.auth.dto.ResendCodeRequest;
import com.poker.holdem.auth.dto.VerifyRegistrationRequest;
import com.poker.holdem.auth.dto.ForgotPasswordRequest;
import com.poker.holdem.auth.dto.PasswordResetResponse;
import com.poker.holdem.auth.dto.ResendResetCodeRequest;
import com.poker.holdem.auth.dto.ResetPasswordRequest;
import com.poker.holdem.auth.registration.RegistrationService;
import com.poker.holdem.auth.reset.PasswordResetService;
import com.poker.holdem.invites.InviteBonuses;
import com.poker.holdem.invites.IpHasher;
import io.github.sanathupadhya.auth.LoginService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/auth")
public class AuthController {

    private final AuthService authService;
    private final RegistrationService registrationService;
    private final PasswordResetService passwordResetService;
    private final LoginService loginService;
    private final InviteBonuses inviteBonuses;
    private final IpHasher ipHasher;

    public AuthController(AuthService authService, RegistrationService registrationService,
                          PasswordResetService passwordResetService, LoginService loginService,
                          InviteBonuses inviteBonuses, IpHasher ipHasher) {
        this.authService = authService;
        this.loginService = loginService;
        this.registrationService = registrationService;
        this.passwordResetService = passwordResetService;
        this.inviteBonuses = inviteBonuses;
        this.ipHasher = ipHasher;
    }

    /** Step 1 of registration: emails a 6-digit code. No account exists yet. */
    @PostMapping("/register")
    @ResponseStatus(HttpStatus.ACCEPTED)
    public PendingRegistrationResponse register(@Valid @RequestBody RegisterRequest request,
                                                HttpServletRequest http) {
        // The address (as a keyed hash) is only kept for sign-ups through an invite.
        return registrationService.start(request, ipHasher.hash(http.getRemoteAddr()));
    }

    /** Step 2: with the right code (within 10 minutes) the account is created and logged in. */
    @PostMapping("/register/verify")
    @ResponseStatus(HttpStatus.CREATED)
    public AuthResponse verify(@Valid @RequestBody VerifyRegistrationRequest request) {
        return registrationService.verify(request.registrationId(), request.code());
    }

    /** Emails a new code with a fresh 10 minutes; the previous code stops working. */
    @PostMapping("/register/resend")
    @ResponseStatus(HttpStatus.ACCEPTED)
    public PendingRegistrationResponse resend(@Valid @RequestBody ResendCodeRequest request) {
        return registrationService.resend(request.registrationId());
    }

    /**
     * Forgot password, step 1: emails a 6-digit code if an account has this address. Answers the
     * same either way, so it doesn't reveal which addresses have accounts.
     */
    @PostMapping("/password-reset")
    @ResponseStatus(HttpStatus.ACCEPTED)
    public PasswordResetResponse forgotPassword(@Valid @RequestBody ForgotPasswordRequest request) {
        return passwordResetService.start(request.email());
    }

    /** Step 2: with the right code (within 10 minutes) the password is replaced and the user logged in. */
    @PostMapping("/password-reset/confirm")
    public AuthResponse resetPassword(@Valid @RequestBody ResetPasswordRequest request) {
        return passwordResetService.confirm(request.resetId(), request.code(), request.newPassword());
    }

    /** Emails a new reset code with a fresh 10 minutes; the previous code stops working. */
    @PostMapping("/password-reset/resend")
    @ResponseStatus(HttpStatus.ACCEPTED)
    public PasswordResetResponse resendResetCode(@Valid @RequestBody ResendResetCodeRequest request) {
        return passwordResetService.resend(request.resetId());
    }

    /**
     * 429 with {@code retryAfterSeconds} after too many failed logins for the account or from this
     * address ({@code auth.login-limit}). The checks are auth-starter's {@link LoginService}; the
     * answer carries the game's {@code UserResponse} (so the starter's own login endpoint is off).
     */
    @PostMapping("/login")
    public AuthResponse login(@Valid @RequestBody LoginRequest request, HttpServletRequest http) {
        AuthResponse response = authService.signedIn(
                loginService.login(request.login(), request.password(), http.getRemoteAddr()));
        // For the invite bonus: a later sign-up from the same address as its inviter is held.
        inviteBonuses.rememberLogin(response.user().id(), ipHasher.hash(http.getRemoteAddr()));
        return response;
    }
}
