package io.github.sanathupadhya.friends.web;

import io.github.sanathupadhya.friends.Friends;
import jakarta.validation.Valid;
import java.security.Principal;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/**
 * Friends: find players by username, send, accept, decline and cancel friend requests, and remove
 * friends. The other player is never told about a decline or a removal. Changes answer with the
 * whole friends list, as {@code GET /api/friends} would.
 *
 * <p>Needs a signed-in user whose principal name is their user id (a UUID), as with a JWT whose
 * {@code sub} is the id; the app's security decides who may call it.
 */
@RestController
@RequestMapping("/api/friends")
public class FriendController {

    private final Friends friends;

    public FriendController(Friends friends) {
        this.friends = friends;
    }

    /** Your friends, the requests for you and the ones you sent, and how often to check again. */
    @GetMapping
    public FriendsResponse list(Principal principal) {
        return overview(userId(principal));
    }

    /** Players whose username starts with {@code q} (2+ letters), each with how they stand with you. */
    @GetMapping("/search")
    public List<FoundPlayerResponse> search(Principal principal, @RequestParam String q) {
        return friends.search(userId(principal), q).stream()
                .map(f -> new FoundPlayerResponse(f.username(), f.avatar(), f.relation()))
                .toList();
    }

    /**
     * Sends a friend request by username; if they had already asked you, you become friends. 400
     * for an unknown player or yourself, 409 if you're friends already or a limit is reached.
     */
    @PostMapping("/requests")
    public FriendsResponse request(Principal principal, @Valid @RequestBody FriendRequestRequest body) {
        UUID me = userId(principal);
        friends.request(me, body.username());
        return overview(me);
    }

    /** Accepts a request sent to you (404 if it was cancelled or already answered). */
    @PostMapping("/requests/{requestId}/accept")
    public FriendsResponse accept(Principal principal, @PathVariable long requestId) {
        UUID me = userId(principal);
        friends.accept(me, requestId);
        return overview(me);
    }

    /** Declines a request sent to you; the sender isn't told and can ask again. */
    @PostMapping("/requests/{requestId}/decline")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void decline(Principal principal, @PathVariable long requestId) {
        friends.decline(userId(principal), requestId);
    }

    /** Takes back a request you sent. */
    @DeleteMapping("/requests/{requestId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void cancel(Principal principal, @PathVariable long requestId) {
        friends.cancel(userId(principal), requestId);
    }

    /** Removes a friend (404 if you aren't friends); they aren't told. */
    @DeleteMapping("/{username}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void remove(Principal principal, @PathVariable String username) {
        friends.remove(userId(principal), username);
    }

    private FriendsResponse overview(UUID me) {
        Friends.Overview o = friends.overview(me);
        return new FriendsResponse(friends.properties().pollInterval().toSeconds(),
                o.friends().stream().map(FriendController::friend).toList(),
                o.received().stream().map(FriendController::request).toList(),
                o.sent().stream().map(FriendController::request).toList());
    }

    private static FriendResponse friend(Friends.Friend f) {
        return new FriendResponse(f.username(), f.avatar(), f.since(), f.status().online(),
                f.status().lastSeenAt(), ActivityResponse.of(f.status().activity()));
    }

    private static FriendRequestResponse request(Friends.Request r) {
        return new FriendRequestResponse(r.id(), r.username(), r.avatar(), r.sentAt());
    }

    private static UUID userId(Principal principal) {
        return UUID.fromString(principal.getName());
    }
}
