package com.poker.holdem.admin;

import com.poker.holdem.persistence.entity.Role;
import com.poker.holdem.persistence.entity.UserEntity;
import com.poker.holdem.persistence.repository.UserRepository;
import io.github.sanathupadhya.webbasics.ConflictException;
import io.github.sanathupadhya.webbasics.InvalidFieldException;
import java.time.Clock;
import java.util.Comparator;
import java.util.List;
import java.util.NoSuchElementException;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Admins give and take away roles (the only way besides scripts/set-role.sh). */
@Service
public class AdminRoleService {

    private static final Logger log = LoggerFactory.getLogger(AdminRoleService.class);

    private final UserRepository users;
    private final AdminLog adminLog;
    private final Clock clock;

    public AdminRoleService(UserRepository users, AdminLog adminLog, Clock clock) {
        this.users = users;
        this.adminLog = adminLog;
        this.clock = clock;
    }

    /** Every live account above Player: admins first, then by username. */
    @Transactional(readOnly = true)
    public List<StaffMemberResponse> staff() {
        return users.findByRoleNotAndDeletedAtIsNull(Role.PLAYER).stream()
                .sorted(Comparator.comparing(UserEntity::getRole).reversed()
                        .thenComparing(UserEntity::getUsername, String.CASE_INSENSITIVE_ORDER))
                .map(u -> new StaffMemberResponse(u.getUsername(), u.getRole()))
                .toList();
    }

    /**
     * Gives the account named by {@code login} (username or email, any case) a role. Admins can't
     * change their own role, so the site never loses its last admin by accident. 404 for no such
     * live account. A change goes in the activity log with the reason, if one was given; giving
     * the role they already have changes nothing and isn't logged.
     */
    @Transactional
    public RoleChangeResponse changeRole(UUID adminId, String login, String roleName, String reason) {
        Role role = parse(roleName);
        UserEntity user = users.findByUsernameIgnoreCase(login)
                .or(() -> users.findByEmailIgnoreCase(login))
                .filter(u -> u.getDeletedAt() == null)
                .orElseThrow(() -> new NoSuchElementException("No account with that username or email"));
        if (user.getId().equals(adminId)) {
            throw new ConflictException("role", "You can't change your own role");
        }
        Role previous = user.getRole();
        if (previous == role) {
            return new RoleChangeResponse(user.getUsername(), role, previous);
        }
        if (previous == Role.ADMIN && user.getLockedAt() == null && users.countOtherActiveAdmins(user.getId()) == 0) {
            throw new ConflictException("role", "You can't demote the last active admin");
        }
        user.setRole(role);
        users.saveAndFlush(user);
        String why = reason == null || reason.isBlank() ? null : reason.strip();
        adminLog.roleChanged(adminId, user.getId(), previous, role, why, clock.instant());
        String admin = users.findById(adminId).map(UserEntity::getUsername).orElse("?");
        log.info("Role changed: user={} from={} to={} by={}", user.getUsername(), previous, role, admin);
        return new RoleChangeResponse(user.getUsername(), role, previous);
    }

    private static Role parse(String name) {
        try {
            return Role.valueOf(name);
        } catch (IllegalArgumentException e) {
            throw new InvalidFieldException("role", "Unknown role");
        }
    }
}
