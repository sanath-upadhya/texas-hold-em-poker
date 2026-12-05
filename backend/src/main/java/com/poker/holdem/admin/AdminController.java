package com.poker.holdem.admin;

import jakarta.validation.Valid;
import java.util.List;
import java.util.UUID;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Admin-only API (SecurityConfig: {@code /api/admin/**} needs the Admin role). */
@RestController
@RequestMapping("/api/admin")
public class AdminController {

    private final AdminRoleService roles;

    public AdminController(AdminRoleService roles) {
        this.roles = roles;
    }

    /** Accounts with a role above Player. */
    @GetMapping("/staff")
    public List<StaffMemberResponse> staff() {
        return roles.staff();
    }

    /**
     * Gives an account a role: {@code PLAYER}, {@code ANALYTICS} or {@code ADMIN}. {@code login} is
     * the username or email. Applies on that person's next request. 404 if there's no such live
     * account, 409 for your own account, 400 for an unknown role.
     */
    @PutMapping("/users/{login}/role")
    public RoleChangeResponse changeRole(@AuthenticationPrincipal Jwt jwt, @PathVariable String login,
                                         @Valid @RequestBody ChangeRoleRequest request) {
        return roles.changeRole(UUID.fromString(jwt.getSubject()), login, request.role());
    }
}
