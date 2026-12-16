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
import com.poker.holdem.invites.InviteBonuses;
import com.poker.holdem.invites.InviteSignUpHook;
import com.poker.holdem.invites.Invites;
import com.poker.holdem.invites.IpHasher;
import com.poker.holdem.legal.LegalTerms;
import io.github.sanathupadhya.auth.CodeSent;
import io.github.sanathupadhya.auth.LoginService;
import io.github.sanathupadhya.auth.reset.PasswordResets;
import io.github.sanathupadhya.auth.signup.SignUps;
import java.time.Clock;
import java.util.HashMap;
import java.util.Map;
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
    private final SignUps signUps;
    private final PasswordResets passwordResets;
    private final LoginService loginService;
    private final InviteBonuses inviteBonuses;
    private final IpHasher ipHasher;
    private final Clock clock;

    public AuthController(AuthService authService, SignUps signUps, PasswordResets passwordResets,
                          LoginService loginService, InviteBonuses inviteBonuses, IpHasher ipHasher, Clock clock) {
        this.authService = authService;
        this.signUps = signUps;
        this.passwordResets = passwordResets;
        this.loginService = loginService;
        this.inviteBonuses = inviteBonuses;
        this.ipHasher = ipHasher;
        this.clock = clock;
    }

    /**
     * Step 1 of registration: emails a 6-digit code. No account exists yet. The sign-up itself is
     * auth-starter's {@link SignUps}; the game adds the Terms tick and invite codes as its details
     * ({@link InviteSignUpHook} checks and records the invite).
     */
    @PostMapping("/register")
    @ResponseStatus(HttpStatus.ACCEPTED)
    public PendingRegistrationResponse register(@Valid @RequestBody RegisterRequest request,
                                                HttpServletRequest http) {
        Map<String, String> details = new HashMap<>();
        details.put(AuthService.TERMS_VERSION, LegalTerms.VERSION);
        details.put(AuthService.TERMS_ACCEPTED_AT, clock.instant().toString());
        String inviteCode = blankToNull(request.inviteCode());
        String tableInviteCode = blankToNull(request.tableInviteCode());
        if (inviteCode != null) {
            details.put(InviteSignUpHook.INVITE_CODE, Invites.normalize(inviteCode));
        }
        if (tableInviteCode != null) {
            details.put(InviteSignUpHook.TABLE_INVITE_CODE, Invites.normalize(tableInviteCode));
        }
        // The address (as a keyed hash) is only kept for sign-ups through an invite.
        String ipHash = inviteCode != null || tableInviteCode != null ? ipHasher.hash(http.getRemoteAddr()) : null;
        if (ipHash != null) {
            details.put(InviteSignUpHook.SIGNUP_IP_HASH, ipHash);
        }
        CodeSent sent = signUps.start(request.username(), request.email(), request.password(), details);
        return new PendingRegistrationResponse(sent.id(), sent.email(), sent.expiresInSeconds(), sent.resendInSeconds());
    }

    /** Step 2: with the right code (within 10 minutes) the account is created and logged in. */
    @PostMapping("/register/verify")
    @ResponseStatus(HttpStatus.CREATED)
    public AuthResponse verify(@Valid @RequestBody VerifyRegistrationRequest request) {
        return authService.signedIn(signUps.verify(request.registrationId(), request.code()));
    }

    /** Emails a new code with a fresh 10 minutes; the previous code stops working. */
    @PostMapping("/register/resend")
    @ResponseStatus(HttpStatus.ACCEPTED)
    public PendingRegistrationResponse resend(@Valid @RequestBody ResendCodeRequest request) {
        CodeSent sent = signUps.resend(request.registrationId());
        return new PendingRegistrationResponse(sent.id(), sent.email(), sent.expiresInSeconds(), sent.resendInSeconds());
    }

    /**
     * Forgot password, step 1: emails a 6-digit code if an account has this address. Answers the
     * same either way, so it doesn't reveal which addresses have accounts.
     */
    @PostMapping("/password-reset")
    @ResponseStatus(HttpStatus.ACCEPTED)
    public PasswordResetResponse forgotPassword(@Valid @RequestBody ForgotPasswordRequest request) {
        return resetResponse(passwordResets.start(request.email()));
    }

    /** Step 2: with the right code (within 10 minutes) the password is replaced and the user logged in. */
    @PostMapping("/password-reset/confirm")
    public AuthResponse resetPassword(@Valid @RequestBody ResetPasswordRequest request) {
        return authService.signedIn(passwordResets.confirm(request.resetId(), request.code(), request.newPassword()));
    }

    /** Emails a new reset code with a fresh 10 minutes; the previous code stops working. */
    @PostMapping("/password-reset/resend")
    @ResponseStatus(HttpStatus.ACCEPTED)
    public PasswordResetResponse resendResetCode(@Valid @RequestBody ResendResetCodeRequest request) {
        return resetResponse(passwordResets.resend(request.resetId()));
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

    private static PasswordResetResponse resetResponse(CodeSent sent) {
        return new PasswordResetResponse(sent.id(), sent.email(), sent.expiresInSeconds(), sent.resendInSeconds());
    }

    private static String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value;
    }
}
