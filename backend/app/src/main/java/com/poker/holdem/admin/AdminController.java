package com.poker.holdem.admin;

import jakarta.validation.Valid;
import java.util.List;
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
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** Admin-only API (SecurityConfig: {@code /api/admin/**} needs the Admin role). */
@RestController
@RequestMapping("/api/admin")
public class AdminController {

    private final AdminRoleService roles;
    private final AdminUsers adminUsers;
    private final AdminLog adminLog;

    public AdminController(AdminRoleService roles, AdminUsers adminUsers, AdminLog adminLog) {
        this.roles = roles;
        this.adminUsers = adminUsers;
        this.adminLog = adminLog;
    }

    /**
     * Live accounts whose username or email contains {@code q} (any case; everyone when blank),
     * most recently seen first, {@value AdminUsers#PAGE_SIZE} a page from page 0. {@code filter}
     * {@code staff} keeps accounts above Player, {@code locked} locked ones. Emails are masked.
     */
    @GetMapping("/users")
    public AdminUserPageResponse users(@RequestParam(defaultValue = "") String q,
                                       @RequestParam(defaultValue = "all") String filter,
                                       @RequestParam(defaultValue = "0") int page) {
        return adminUsers.search(q, parseFilter(filter), page);
    }

    /** One player's page: details, chips, latest chip changes and admin actions. 404 if no live account. */
    @GetMapping("/users/{username}")
    public AdminUserResponse user(@AuthenticationPrincipal Jwt jwt, @PathVariable String username) {
        return adminUsers.get(adminId(jwt), username);
    }

    /**
     * Adds (positive {@code amount}) or removes (negative) chips from the player's balance, with a
     * required reason. Returns the updated player page. 400 on {@code amount} for zero or over
     * {@code app.admin.max-chip-adjustment}; 409 if it would leave the balance below zero or it's
     * your own account.
     */
    @PostMapping("/users/{username}/chips")
    public AdminUserResponse adjustChips(@AuthenticationPrincipal Jwt jwt, @PathVariable String username,
                                         @Valid @RequestBody AdjustChipsRequest request) {
        return adminUsers.adjustChips(adminId(jwt), username, request.amount(), request.reason());
    }

    /** Locks the account (see {@link AdminUsers#lock}). Returns the updated player page. */
    @PostMapping("/users/{username}/lock")
    public AdminUserResponse lock(@AuthenticationPrincipal Jwt jwt, @PathVariable String username,
                                  @Valid @RequestBody AdminReasonRequest request) {
        return adminUsers.lock(adminId(jwt), username, request.reason());
    }

    /** Unlocks the account. Returns the updated player page. 409 if it isn't locked. */
    @PostMapping("/users/{username}/unlock")
    public AdminUserResponse unlock(@AuthenticationPrincipal Jwt jwt, @PathVariable String username,
                                    @Valid @RequestBody UnlockRequest request) {
        return adminUsers.unlock(adminId(jwt), username, request.reason());
    }

    /** Deletes the account for good (see {@link AdminUsers#delete}). 204. */
    @PostMapping("/users/{username}/delete")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@AuthenticationPrincipal Jwt jwt, @PathVariable String username,
                       @Valid @RequestBody AdminDeleteRequest request) {
        adminUsers.delete(adminId(jwt), username, request.reason(), request.confirmUsername());
    }

    /** The activity log, newest first: {@code size} (1 to 100) actions older than {@code before}. */
    @GetMapping("/actions")
    public AdminActionPageResponse actions(@RequestParam(required = false) Long before,
                                           @RequestParam(defaultValue = "50") int size) {
        int n = Math.clamp(size, 1, 100);
        List<AdminActionResponse> rows = adminLog.page(before == null ? Long.MAX_VALUE : before, n + 1);
        boolean more = rows.size() > n;
        List<AdminActionResponse> page = more ? rows.subList(0, n) : rows;
        return new AdminActionPageResponse(page, more ? page.getLast().id() : null);
    }

    /** Accounts with a role above Player. */
    @GetMapping("/staff")
    public List<StaffMemberResponse> staff() {
        return roles.staff();
    }

    /**
     * Gives an account a role: {@code PLAYER}, {@code ANALYTICS} or {@code ADMIN}. {@code login} is
     * the username or email; {@code reason} is optional and kept in the activity log. Applies on
     * that person's next request. 404 if there's no such live
     * account, 409 for your own account, 400 for an unknown role.
     */
    @PutMapping("/users/{login}/role")
    public RoleChangeResponse changeRole(@AuthenticationPrincipal Jwt jwt, @PathVariable String login,
                                         @Valid @RequestBody ChangeRoleRequest request) {
        return roles.changeRole(adminId(jwt), login, request.role(), request.reason());
    }

    private static UUID adminId(Jwt jwt) {
        return UUID.fromString(jwt.getSubject());
    }

    private static AdminUsers.Filter parseFilter(String filter) {
        try {
            return AdminUsers.Filter.valueOf(filter.toUpperCase(java.util.Locale.ROOT));
        } catch (IllegalArgumentException e) {
            throw new io.github.sanathupadhya.webbasics.InvalidFieldException("filter", "Unknown filter");
        }
    }
}
