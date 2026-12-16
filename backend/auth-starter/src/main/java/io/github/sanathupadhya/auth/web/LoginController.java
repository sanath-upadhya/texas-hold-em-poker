package io.github.sanathupadhya.auth.web;

import io.github.sanathupadhya.auth.LoginService;
import io.github.sanathupadhya.auth.SignedIn;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * {@code POST /api/auth/login} (add it to your security chain's {@code permitAll}). Turn it off with
 * {@code auth.web=false} to answer with your own user details from {@link LoginService}.
 */
@RestController
@RequestMapping("/api/auth")
public class LoginController {

    private final LoginService logins;

    public LoginController(LoginService logins) {
        this.logins = logins;
    }

    /** 429 with {@code retryAfterSeconds} after too many failed logins for the account or from this address. */
    @PostMapping("/login")
    public TokenResponse login(@Valid @RequestBody LoginRequest request, HttpServletRequest http) {
        SignedIn in = logins.login(request.login(), request.password(), http.getRemoteAddr());
        return new TokenResponse(in.accessToken(), "Bearer", in.expiresIn(),
                new SignedInUserResponse(in.account().id(), in.account().username()));
    }
}
