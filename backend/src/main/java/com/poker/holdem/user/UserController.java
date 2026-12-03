package com.poker.holdem.user;

import com.poker.holdem.auth.InvalidCredentialsException;
import com.poker.holdem.auth.dto.UserResponse;
import com.poker.holdem.persistence.repository.UserRepository;
import java.util.UUID;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/users")
public class UserController {

    private final UserRepository users;

    public UserController(UserRepository users) {
        this.users = users;
    }

    /** The logged-in user, read fresh from the database (so the chip balance is current). */
    @GetMapping("/me")
    public UserResponse me(@AuthenticationPrincipal Jwt jwt) {
        return users.findById(UUID.fromString(jwt.getSubject()))
                .map(UserResponse::from)
                // Valid token but the account no longer exists.
                .orElseThrow(InvalidCredentialsException::new);
    }
}
