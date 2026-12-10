package com.poker.holdem.admin;

import com.poker.holdem.admin.DeployResponses.DeployOverviewResponse;
import jakarta.validation.Valid;
import java.util.UUID;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** The admin console's Deploy tab (SecurityConfig: {@code /api/admin/**} needs the Admin role). */
@RestController
@RequestMapping("/api/admin/deploy")
public class AdminDeployController {

    private final AdminDeploys deploys;

    public AdminDeployController(AdminDeploys deploys) {
        this.deploys = deploys;
    }

    /** What's live, the newest release and the changes between them, and the latest deploys. */
    @GetMapping
    public DeployOverviewResponse overview() {
        return deploys.overview();
    }

    /**
     * Asks the server's deploy helper to deploy the newest release. 409 if the helper isn't checking
     * in, the site already runs it, or a deploy is waiting or running. Returns the updated overview.
     */
    @PostMapping
    public DeployOverviewResponse deploy(@AuthenticationPrincipal Jwt jwt,
                                         @Valid @RequestBody(required = false) DeployRequest request) {
        return deploys.request(adminId(jwt), request == null ? null : request.note());
    }

    /** Cancels the waiting deploy. 409 if none is waiting (it may have started). */
    @PostMapping("/cancel")
    public DeployOverviewResponse cancel(@AuthenticationPrincipal Jwt jwt) {
        return deploys.cancel(adminId(jwt));
    }

    private static UUID adminId(Jwt jwt) {
        return UUID.fromString(jwt.getSubject());
    }
}
