-- Admin › Invites: held bonuses are allowed or denied by an admin, and a personal invite code that
-- brings app.invites.code-pause-sign-ups sign-ups within code-pause-window is paused (its link stops
-- working, a new code too) until an admin unpauses it. Sign-ups counted for the next pause start
-- again at invite_code_unpaused_at.
ALTER TABLE users ADD COLUMN invite_code_paused_at TIMESTAMPTZ;
ALTER TABLE users ADD COLUMN invite_code_unpaused_at TIMESTAMPTZ;
CREATE INDEX users_invite_code_paused_idx ON users (invite_code_paused_at) WHERE invite_code_paused_at IS NOT NULL;

-- Who decided a held bonus (NULL = decided by the app). DENIED = an admin refused it.
ALTER TABLE referrals ADD COLUMN decided_by UUID REFERENCES users (id) ON DELETE SET NULL;
ALTER TABLE referrals DROP CONSTRAINT referrals_reason_check;
ALTER TABLE referrals ADD CONSTRAINT referrals_reason_check
    CHECK (reason IN ('SELF', 'SAME_IP', 'MANY_FROM_IP', 'CAP', 'INVITER_GONE', 'PLAYER_GONE', 'BONUS_OFF',
                      'DENIED'));
CREATE INDEX referrals_held_idx ON referrals (created_at) WHERE state = 'HELD';

ALTER TABLE admin_actions DROP CONSTRAINT admin_actions_action_check;
ALTER TABLE admin_actions ADD CONSTRAINT admin_actions_action_check
    CHECK (action IN ('ROLE_CHANGE', 'CHIP_ADJUSTMENT', 'LOCK', 'UNLOCK', 'DELETE',
                      'BOT_BRAIN', 'BOT_ROLLBACK', 'BOT_TUNING_PAUSE', 'BOT_TUNING_RESUME', 'BOT_TUNING_RUN',
                      'DEPLOY', 'DEPLOY_CANCEL',
                      'INVITE_ALLOW', 'INVITE_DENY', 'INVITE_CODE_RESET', 'INVITE_CODE_UNPAUSE'));
