package com.poker.holdem.auth;

import com.poker.holdem.auth.dto.AuthResponse;
import com.poker.holdem.auth.dto.LoginRequest;
import com.poker.holdem.auth.dto.PendingRegistrationResponse;
import com.poker.holdem.auth.dto.RegisterRequest;
import com.poker.holdem.auth.dto.ResendCodeRequest;
import com.poker.holdem.auth.dto.VerifyRegistrationRequest;
import com.poker.holdem.auth.registration.RegistrationService;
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

    public AuthController(AuthService authService, RegistrationService registrationService) {
        this.authService = authService;
        this.registrationService = registrationService;
    }

    /** Step 1 of registration: emails a 6-digit code. No account exists yet. */
    @PostMapping("/register")
    @ResponseStatus(HttpStatus.ACCEPTED)
    public PendingRegistrationResponse register(@Valid @RequestBody RegisterRequest request) {
        return registrationService.start(request);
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

    @PostMapping("/login")
    public AuthResponse login(@Valid @RequestBody LoginRequest request) {
        return authService.login(request);
    }
}
