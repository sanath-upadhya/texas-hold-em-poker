package com.poker.holdem.invites;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * The invite bonus, under {@code app.invites}.
 *
 * @param bonusEnabled off = invites still make friends, but pay nothing
 * @param bonusChips chips the inviter gets per new player
 * @param handsNeeded hands the new player plays at public or private tables (not with the inviter) first
 * @param waitFor how long after sign-up those hands may take; after that the invite expires
 * @param monthlyCap most bonuses one inviter gets per calendar month (UTC)
 * @param ipBurst this many invite sign-ups from one address within {@code ipBurstWindow} are held
 * @param ipBurstWindow see {@code ipBurst}
 * @param ipRetention address hashes are cleared after this long
 */
@ConfigurationProperties("app.invites")
public record InviteProperties(Boolean bonusEnabled, Long bonusChips, Integer handsNeeded, Duration waitFor,
                               Integer monthlyCap, Integer ipBurst, Duration ipBurstWindow,
                               Duration ipRetention) {

    public InviteProperties {
        bonusEnabled = bonusEnabled == null || bonusEnabled;
        bonusChips = bonusChips == null ? 2_000L : bonusChips;
        handsNeeded = handsNeeded == null ? 5 : handsNeeded;
        waitFor = waitFor == null ? Duration.ofDays(30) : waitFor;
        monthlyCap = monthlyCap == null ? 10 : monthlyCap;
        ipBurst = ipBurst == null ? 3 : ipBurst;
        ipBurstWindow = ipBurstWindow == null ? Duration.ofHours(24) : ipBurstWindow;
        ipRetention = ipRetention == null ? Duration.ofDays(90) : ipRetention;
        if (bonusChips < 1 || handsNeeded < 0 || monthlyCap < 0 || ipBurst < 2) {
            throw new IllegalArgumentException("app.invites: bonus-chips must be positive, hands-needed and "
                    + "monthly-cap not negative, ip-burst at least 2");
        }
    }
}
