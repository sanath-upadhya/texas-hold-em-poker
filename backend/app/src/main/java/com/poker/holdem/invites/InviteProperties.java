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
 * @param codePauseSignUps a personal code that brings this many sign-ups within {@code codePauseWindow}
 *                         is paused until an admin unpauses it
 * @param codePauseWindow see {@code codePauseSignUps}
 */
@ConfigurationProperties("app.invites")
public record InviteProperties(Boolean bonusEnabled, Long bonusChips, Integer handsNeeded, Duration waitFor,
                               Integer monthlyCap, Integer ipBurst, Duration ipBurstWindow,
                               Duration ipRetention, Integer codePauseSignUps, Duration codePauseWindow) {

    public InviteProperties {
        bonusEnabled = bonusEnabled == null || bonusEnabled;
        bonusChips = bonusChips == null ? 2_000L : bonusChips;
        handsNeeded = handsNeeded == null ? 5 : handsNeeded;
        waitFor = waitFor == null ? Duration.ofDays(30) : waitFor;
        monthlyCap = monthlyCap == null ? 10 : monthlyCap;
        ipBurst = ipBurst == null ? 3 : ipBurst;
        ipBurstWindow = ipBurstWindow == null ? Duration.ofHours(24) : ipBurstWindow;
        ipRetention = ipRetention == null ? Duration.ofDays(90) : ipRetention;
        codePauseSignUps = codePauseSignUps == null ? 20 : codePauseSignUps;
        codePauseWindow = codePauseWindow == null ? Duration.ofHours(24) : codePauseWindow;
        if (bonusChips < 1 || handsNeeded < 0 || monthlyCap < 0 || ipBurst < 2 || codePauseSignUps < 1) {
            throw new IllegalArgumentException("app.invites: bonus-chips must be positive, hands-needed and "
                    + "monthly-cap not negative, ip-burst at least 2, code-pause-sign-ups positive");
        }
    }
}
