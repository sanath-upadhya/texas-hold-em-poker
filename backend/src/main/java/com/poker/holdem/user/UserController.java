package com.poker.holdem.user;

import com.poker.holdem.auth.dto.UserResponse;
import com.poker.holdem.user.dto.ChangePasswordRequest;
import com.poker.holdem.user.dto.DeleteAccountRequest;
import com.poker.holdem.user.dto.UpdateAvatarRequest;
import jakarta.validation.Valid;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/users")
public class UserController {

    private final UserService userService;

    public UserController(UserService userService) {
        this.userService = userService;
    }

    /** The logged-in user, read fresh from the database (so the chip balance is current). */
    @GetMapping("/me")
    public UserResponse me(@AuthenticationPrincipal Jwt jwt) {
        return userService.get(userId(jwt));
    }

    /** Switches the logged-in user's avatar to another preset. */
    @PutMapping("/me/avatar")
    public UserResponse updateAvatar(@AuthenticationPrincipal Jwt jwt,
                                     @Valid @RequestBody UpdateAvatarRequest request) {
        return userService.changeAvatar(userId(jwt), request.avatar());
    }

    /**
     * Changes the logged-in user's password. The current password must be given; a wrong one is a
     * field error on {@code currentPassword} (400, not 401, so the app doesn't sign the user out).
     */
    @PutMapping("/me/password")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void changePassword(@AuthenticationPrincipal Jwt jwt,
                               @Valid @RequestBody ChangePasswordRequest request) {
        userService.changePassword(userId(jwt), request.currentPassword(), request.newPassword());
    }

    /**
     * Deletes the logged-in user's account (password required). 400 on {@code password} if it's
     * wrong; 409 while seated at a table. Afterwards the user's tokens are refused.
     */
    @PostMapping("/me/delete")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void deleteAccount(@AuthenticationPrincipal Jwt jwt,
                              @Valid @RequestBody DeleteAccountRequest request) {
        userService.deleteAccount(userId(jwt), request.password());
    }

    private static UUID userId(Jwt jwt) {
        return UUID.fromString(jwt.getSubject());
    }
}
