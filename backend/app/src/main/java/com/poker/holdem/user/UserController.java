package com.poker.holdem.user;

import com.poker.holdem.auth.dto.UserResponse;
import com.poker.holdem.user.dto.AppearOfflineRequest;
import com.poker.holdem.user.dto.TableChatSettingRequest;
import com.poker.holdem.user.dto.ChangePasswordRequest;
import com.poker.holdem.user.dto.DeleteAccountRequest;
import com.poker.holdem.user.dto.UpdateAvatarRequest;
import com.poker.holdem.user.topup.TopUpService;
import com.poker.holdem.user.topup.TopUpStatusResponse;
import jakarta.validation.Valid;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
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
    private final TopUpService topUps;

    public UserController(UserService userService, TopUpService topUps) {
        this.userService = userService;
        this.topUps = topUps;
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
     * Turns "Appear offline" on or off: while on, friends see the user as offline (no table, and
     * "Last seen" no later than when it was turned on). The user still sees their friends.
     */
    @PutMapping("/me/appear-offline")
    public UserResponse appearOffline(@AuthenticationPrincipal Jwt jwt,
                                      @Valid @RequestBody AppearOfflineRequest request) {
        return userService.setAppearOffline(userId(jwt), request.appearOffline());
    }

    /** Shows or hides table chat (and the speech bubbles over seats) at every table, for this user. */
    @PutMapping("/me/table-chat")
    public UserResponse tableChat(@AuthenticationPrincipal Jwt jwt,
                                  @Valid @RequestBody TableChatSettingRequest request) {
        return userService.setShowTableChat(userId(jwt), request.showTableChat());
    }

    /**
     * Remembers that the user finished or closed a guided tour ({@code lobby}, {@code table},
     * {@code practice}, {@code profile}, {@code history}, {@code leaderboard}), so the app doesn't
     * start it by itself again on any device. 404 for another id.
     */
    @PutMapping("/me/tours/{tour}")
    public UserResponse tourSeen(@AuthenticationPrincipal Jwt jwt, @PathVariable String tour) {
        return userService.markTourSeen(userId(jwt), tour);
    }

    /**
     * The user agrees to the current Terms and Privacy policy ({@code termsAccepted} turns true).
     * Sign-up records it already; this is for accounts asked to accept a newer version.
     */
    @PutMapping("/me/terms")
    public UserResponse acceptTerms(@AuthenticationPrincipal Jwt jwt) {
        return userService.acceptTerms(userId(jwt));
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

    /** Whether a free chip top-up is available now, how many chips it gives, and when the next one is. */
    @GetMapping("/me/top-up")
    public TopUpStatusResponse topUpStatus(@AuthenticationPrincipal Jwt jwt) {
        return topUps.status(userId(jwt));
    }

    /**
     * Claims the free top-up: brings the user's chips back up to the top-up amount. 409 if they
     * aren't low on chips or already topped up within the cooldown (a day).
     */
    @PostMapping("/me/top-up")
    public UserResponse topUp(@AuthenticationPrincipal Jwt jwt) {
        return topUps.claim(userId(jwt));
    }

    private static UUID userId(Jwt jwt) {
        return UUID.fromString(jwt.getSubject());
    }
}
