import type { ApiClient } from './client';
import type {
  ActionRequest,
  AdminActionPageResponse,
  AdminInvitesResponse,
  AdminPlayerInvitesResponse,
  AllowInviteResponse,
  AdminUserFilter,
  AdminUserPageResponse,
  AdminUserResponse,
  AnalyticsSummaryResponse,
  AuthResponse,
  Avatar,
  BotBrain,
  BotDifficulty,
  BotHistoryResponse,
  BotsOverviewResponse,
  DeployOverviewResponse,
  ChangePasswordRequest,
  CreatePrivateTableRequest,
  FoundPlayerResponse,
  FriendsResponse,
  HandDetailResponse,
  CoachPeriod,
  CoachReportResponse,
  CoachSource,
  HandListResponse,
  HandSource,
  HandStatsResponse,
  InvitablePlayerResponse,
  InviteNoticesResponse,
  InviterResponse,
  InvitesResponse,
  LeaderboardPeriod,
  LeaderboardResponse,
  LoginRequest,
  MuteSearchResultResponse,
  MutedPlayerResponse,
  PasswordResetResponse,
  Role,
  PendingRegistrationResponse,
  PlayResponse,
  PracticeOptionsResponse,
  PracticeRequest,
  PracticeCoachResponse,
  PracticeTableResponse,
  PrivateTableInviteResponse,
  PrivateTableOptionsResponse,
  PrivateTableResponse,
  ReceivedInvitesResponse,
  RegisterRequest,
  ResetPasswordRequest,
  SitDownRequest,
  SentInviteResponse,
  SocketTicketResponse,
  StakeLevelResponse,
  TableSpeedResponse,
  TableStateResponse,
  TableSummaryResponse,
  TopUpStatusResponse,
  UserResponse,
  VerifyRegistrationRequest,
} from './types';

/** Typed calls for each backend endpoint. */
export function createEndpoints(api: ApiClient) {
  return {
    /** Step 1: emails a 6-digit code. No account exists until it is verified. */
    register: (body: RegisterRequest) =>
      api<PendingRegistrationResponse>('/api/auth/register', { method: 'POST', json: body }),
    /** Step 2: the right code within 10 minutes creates the account and logs in. */
    verifyRegistration: (body: VerifyRegistrationRequest) =>
      api<AuthResponse>('/api/auth/register/verify', { method: 'POST', json: body }),
    /** A new code with a fresh 10 minutes; the old one stops working. */
    resendCode: (registrationId: string) =>
      api<PendingRegistrationResponse>('/api/auth/register/resend', {
        method: 'POST',
        json: { registrationId },
      }),
    login: (body: LoginRequest) =>
      api<AuthResponse>('/api/auth/login', { method: 'POST', json: body }),
    /**
     * Forgot password: emails a 6-digit code if an account uses this address. The answer is the
     * same either way, so it doesn't reveal which addresses have accounts.
     */
    forgotPassword: (email: string) =>
      api<PasswordResetResponse>('/api/auth/password-reset', { method: 'POST', json: { email } }),
    /** The right code within 10 minutes sets the new password and logs in. */
    resetPassword: (body: ResetPasswordRequest) =>
      api<AuthResponse>('/api/auth/password-reset/confirm', { method: 'POST', json: body }),
    /** A new reset code with a fresh 10 minutes; the old one stops working. */
    resendResetCode: (resetId: string) =>
      api<PasswordResetResponse>('/api/auth/password-reset/resend', {
        method: 'POST',
        json: { resetId },
      }),
    me: () => api<UserResponse>('/api/users/me'),
    /** Switches to another preset avatar; returns the updated user. */
    updateAvatar: (avatar: Avatar) =>
      api<UserResponse>('/api/users/me/avatar', { method: 'PUT', json: { avatar } }),
    /** Turns "Appear offline" on or off (friends see you as offline); returns the updated user. */
    setAppearOffline: (appearOffline: boolean) =>
      api<UserResponse>('/api/users/me/appear-offline', {
        method: 'PUT',
        json: { appearOffline },
      }),
    /**
     * Remembers that the user finished or closed a guided tour, so it doesn't start by itself
     * again on any device; returns the updated user.
     */
    markTourSeen: (tour: string) =>
      api<UserResponse>(`/api/users/me/tours/${encodeURIComponent(tour)}`, { method: 'PUT' }),
    /** Agrees to the current Terms and Privacy policy; returns the user with `termsAccepted`. */
    acceptTerms: () => api<UserResponse>('/api/users/me/terms', { method: 'PUT' }),
    /** Needs the current password; a wrong one is a 400 field error on `currentPassword`. */
    changePassword: (body: ChangePasswordRequest) =>
      api<void>('/api/users/me/password', { method: 'PUT', json: body }),
    /**
     * Deletes the account (password required). 400 on `password` if wrong; 409 while seated at a
     * table. The token stops working afterwards.
     */
    deleteAccount: (password: string) =>
      api<void>('/api/users/me/delete', { method: 'POST', json: { password } }),

    /**
     * The free chip top-up for players who run low: available now?, how many chips, and when the
     * next one can be claimed (once a day, from the last top-up).
     */
    topUpStatus: () => api<TopUpStatusResponse>('/api/users/me/top-up'),
    /** Claims the free top-up; returns the updated user. 409 if not low on chips or already used today. */
    topUp: () => api<UserResponse>('/api/users/me/top-up', { method: 'POST' }),

    tables: () => api<TableSummaryResponse[]>('/api/tables'),
    /** The clock speeds (Normal, Turbo…), the default first. */
    speeds: () => api<TableSpeedResponse[]>('/api/tables/speeds'),
    /** The public stake levels, each with its open tables at every speed. */
    levels: () => api<StakeLevelResponse[]>('/api/tables/levels'),
    /**
     * Deals you in at the stake level and clock speed: your table, else a free seat at the busiest
     * table with room, else at a new one, buying in with the level's maximum (or your balance).
     */
    play: (levelId: string, speed?: string) =>
      api<PlayResponse>(
        `/api/tables/levels/${encodeURIComponent(levelId)}/play` +
          (speed ? `?speed=${encodeURIComponent(speed)}` : ''),
        { method: 'POST' },
      ),
    table: (tableId: number) => api<TableStateResponse>(`/api/tables/${tableId}`),
    /** Moves `buyIn` chips from the balance to the table. */
    sitDown: (tableId: number, body: SitDownRequest) =>
      api<TableStateResponse>(`/api/tables/${tableId}/seats`, { method: 'POST', json: body }),
    /** Leaves the seat (folding a running hand); the stack goes back to the balance. */
    standUp: (tableId: number) =>
      api<TableStateResponse>(`/api/tables/${tableId}/seats/me`, { method: 'DELETE' }),
    sitOut: (tableId: number) =>
      api<TableStateResponse>(`/api/tables/${tableId}/sit-out`, { method: 'POST' }),
    sitIn: (tableId: number) =>
      api<TableStateResponse>(`/api/tables/${tableId}/sit-in`, { method: 'POST' }),
    /** BET and RAISE take the total to raise to; the others ignore `amount`. */
    act: (tableId: number, body: ActionRequest) =>
      api<TableStateResponse>(`/api/tables/${tableId}/actions`, { method: 'POST', json: body }),
    /** After a hand: turns face up the cards you kept hidden (won without a showdown, or mucked). */
    showCards: (tableId: number) =>
      api<TableStateResponse>(`/api/tables/${tableId}/show-cards`, { method: 'POST' }),
    /**
     * Your hands, newest first; pass the last id as `before` for older ones. `real` = public and
     * private tables, `practice` = your own practice hands of the last 90 days (negative ids).
     */
    hands: (before?: number, size = 20, source: HandSource = 'real') =>
      api<HandListResponse>(
        `/api/hands?size=${size}${before === undefined ? '' : `&before=${before}`}${
          source === 'practice' ? '&source=practice' : ''
        }`,
      ),
    /** The Coach: how you play and what to work on, from the chosen hands and period. */
    coach: (source: CoachSource, period: CoachPeriod) =>
      api<CoachReportResponse>(`/api/coach?source=${source}&period=${period}`),
    /** Hands played, hands won and net chips over all your hands. */
    handStats: () => api<HandStatsResponse>('/api/hands/stats'),
    /** The top 50 by chips won in the period, plus your own line (null if you played no hands). */
    leaderboard: (period: LeaderboardPeriod) =>
      api<LeaderboardResponse>(`/api/leaderboard?period=${period.toLowerCase()}`),
    /** Staff only (403 otherwise): sign-ups, active players and hands for the last `days` days. */
    analyticsSummary: (days: number, timeZone: string) =>
      api<AnalyticsSummaryResponse>(
        `/api/analytics/summary?days=${days}&tz=${encodeURIComponent(timeZone)}`,
      ),
    /** Admins only: live accounts whose username or email contains `q`, most recently seen first. */
    adminUsers: (q: string, filter: AdminUserFilter, page: number) =>
      api<AdminUserPageResponse>(
        `/api/admin/users?q=${encodeURIComponent(q)}&filter=${filter}&page=${page}`,
      ),
    /** Admins only: one player's page. 404 if there's no live account with that username. */
    adminUser: (username: string) =>
      api<AdminUserResponse>(`/api/admin/users/${encodeURIComponent(username)}`),
    /** Admins only: gives a player a role; the reason is optional. */
    adminChangeRole: (username: string, role: Role, reason: string) =>
      api<unknown>(`/api/admin/users/${encodeURIComponent(username)}/role`, {
        method: 'PUT',
        json: { role, reason: reason.trim() || undefined },
      }),
    /** Admins only: adds (positive) or removes (negative) chips from the balance. */
    adminAdjustChips: (username: string, amount: number, reason: string) =>
      api<AdminUserResponse>(`/api/admin/users/${encodeURIComponent(username)}/chips`, {
        method: 'POST',
        json: { amount, reason },
      }),
    adminLock: (username: string, reason: string) =>
      api<AdminUserResponse>(`/api/admin/users/${encodeURIComponent(username)}/lock`, {
        method: 'POST',
        json: { reason },
      }),
    adminUnlock: (username: string, reason: string) =>
      api<AdminUserResponse>(`/api/admin/users/${encodeURIComponent(username)}/unlock`, {
        method: 'POST',
        json: { reason: reason.trim() || undefined },
      }),
    /** Admins only: deletes the account for good. */
    adminDelete: (username: string, reason: string, confirmUsername: string) =>
      api<void>(`/api/admin/users/${encodeURIComponent(username)}/delete`, {
        method: 'POST',
        json: { reason, confirmUsername },
      }),
    /** Admins only: the activity log, newest first; pass `nextBefore` for older entries. */
    adminActions: (before?: number) =>
      api<AdminActionPageResponse>(
        before === undefined ? '/api/admin/actions' : `/api/admin/actions?before=${before}`,
      ),
    /** Admins only: each difficulty's bot brain and week against people, and the nightly tuning. */
    adminBots: () => api<BotsOverviewResponse>('/api/admin/bots'),
    /** Admins only: switches the difficulties to a brain (from each table's next hand). */
    adminSetBotBrain: (difficulties: BotDifficulty[], brain: BotBrain, reason: string) =>
      api<BotsOverviewResponse>('/api/admin/bots/brains', {
        method: 'PUT',
        json: { difficulties, brain, reason: reason.trim() || undefined },
      }),
    /** Admins only: pauses or resumes the nightly tuning. */
    adminSetBotTuningPaused: (paused: boolean) =>
      api<BotsOverviewResponse>('/api/admin/bots/tuning', { method: 'PUT', json: { paused } }),
    /** Admins only: starts a tuning run now, in the background (409 if paused or one is going). */
    adminRunBotTuning: () =>
      api<BotsOverviewResponse>('/api/admin/bots/tuning/run', { method: 'POST' }),
    /** Admins only: a difficulty's tuning history, newest first, ending with v0. */
    adminBotHistory: (difficulty: BotDifficulty) =>
      api<BotHistoryResponse>(`/api/admin/bots/${difficulty}/history`),
    /** Admins only: goes back to an older version's numbers, as a new version. */
    adminBotRollback: (difficulty: BotDifficulty, version: number, reason: string) =>
      api<BotHistoryResponse>(`/api/admin/bots/${difficulty}/rollback`, {
        method: 'POST',
        json: { version, reason: reason.trim() || undefined },
      }),
    /** Admins only: what's live, the newest release, and the latest deploys. */
    adminDeploy: () => api<DeployOverviewResponse>('/api/admin/deploy'),
    /** Admins only: asks the server to deploy the newest release (409 if it can't now). */
    adminRequestDeploy: (note: string) =>
      api<DeployOverviewResponse>('/api/admin/deploy', {
        method: 'POST',
        json: { note: note.trim() || undefined },
      }),
    /** Admins only: cancels the deploy that's waiting for the server. */
    adminCancelDeploy: () =>
      api<DeployOverviewResponse>('/api/admin/deploy/cancel', { method: 'POST' }),
    /** Admins only: held invite bonuses, this month's top inviters and paused invite codes. */
    adminInvites: () => api<AdminInvitesResponse>('/api/admin/invites'),
    /** Admins only: lets a held bonus through (409 if it isn't held any more or it's your own). */
    adminAllowInvite: (id: string, reason: string) =>
      api<AllowInviteResponse>(`/api/admin/invites/${encodeURIComponent(id)}/allow`, {
        method: 'POST',
        json: { reason: reason.trim() || undefined },
      }),
    /** Admins only: refuses a held bonus, with a reason. */
    adminDenyInvite: (id: string, reason: string) =>
      api<AdminInvitesResponse>(`/api/admin/invites/${encodeURIComponent(id)}/deny`, {
        method: 'POST',
        json: { reason: reason.trim() },
      }),
    /** Admins only: one player's invite code, who invited them and who they invited. */
    adminPlayerInvites: (username: string) =>
      api<AdminPlayerInvitesResponse>(`/api/admin/users/${encodeURIComponent(username)}/invites`),
    /** Admins only: gives the player a new invite code; the old link stops working. */
    adminResetInviteCode: (username: string, reason: string) =>
      api<AdminPlayerInvitesResponse>(
        `/api/admin/users/${encodeURIComponent(username)}/invite-code/reset`,
        { method: 'POST', json: { reason: reason.trim() || undefined } },
      ),
    /** Admins only: lets a paused invite code work again. */
    adminUnpauseInviteCode: (username: string, reason: string) =>
      api<AdminPlayerInvitesResponse>(
        `/api/admin/users/${encodeURIComponent(username)}/invite-code/unpause`,
        { method: 'POST', json: { reason: reason.trim() || undefined } },
      ),
    /** One of your hands, street by street. 404 if you didn't play in it. */
    hand: (id: number) => api<HandDetailResponse>(`/api/hands/${id}`),
    /** What a practice table can be set up with: bots, difficulties, blinds and clock speeds. */
    practiceOptions: () => api<PracticeOptionsResponse>('/api/practice/options'),
    /** Your practice table; 404 if you have none (or it has ended). */
    practiceTable: () => api<PracticeTableResponse>('/api/practice'),
    /** Opens a practice table against bots with free practice chips, ending your old one. */
    startPractice: (body: PracticeRequest) =>
      api<PracticeTableResponse>('/api/practice', { method: 'POST', json: body }),
    /** Ends your practice table. */
    endPractice: () => api<void>('/api/practice', { method: 'DELETE' }),
    /** Between hands, refills your practice stack for free. 409 if it's already full. */
    practiceRebuy: () => api<TableStateResponse>('/api/practice/rebuy', { method: 'POST' }),
    /** Turns the practice coach on or off: saved for you, and at your practice table at once. */
    setPracticeCoach: (on: boolean) =>
      api<PracticeCoachResponse>('/api/practice/coach', { method: 'PUT', json: { on } }),
    /** What a private table can be set up with: blinds, clock speeds and the seat range. */
    privateTableOptions: () => api<PrivateTableOptionsResponse>('/api/private-tables/options'),
    /** The open private tables you host or joined, the one you host first. */
    privateTables: () => api<PrivateTableResponse[]>('/api/private-tables'),
    /** Opens a private table you host. 409 if you already have one open. */
    createPrivateTable: (body: CreatePrivateTableRequest) =>
      api<PrivateTableResponse>('/api/private-tables', { method: 'POST', json: body }),
    /** One of your private tables; 404 if you aren't a member or it has closed. */
    privateTable: (tableId: number) => api<PrivateTableResponse>(`/api/private-tables/${tableId}`),
    /** Host only: a new invite code; the old link stops working. */
    newInviteCode: (tableId: number) =>
      api<PrivateTableResponse>(`/api/private-tables/${tableId}/invite-code`, { method: 'POST' }),
    /** Host only: closes the table now if empty, else after the running hand. */
    closePrivateTable: (tableId: number) =>
      api<void>(`/api/private-tables/${tableId}/close`, { method: 'POST' }),
    /** What an invite link shows; 404 if the code no longer works. */
    invite: (code: string) =>
      api<PrivateTableInviteResponse>(`/api/private-tables/invites/${encodeURIComponent(code)}`),
    /** Joins the table behind an invite code (joining twice is fine). */
    joinInvite: (code: string) =>
      api<PrivateTableResponse>(`/api/private-tables/invites/${encodeURIComponent(code)}/join`, {
        method: 'POST',
      }),
    /** Host only: players whose username starts with `q` (2+ letters), up to 8. */
    searchPlayers: (tableId: number, q: string) =>
      api<InvitablePlayerResponse[]>(
        `/api/private-tables/${tableId}/players?q=${encodeURIComponent(q)}`,
      ),
    /** Host only: your friends, each with whether they're at the table or invited already. */
    tableFriends: (tableId: number) =>
      api<InvitablePlayerResponse[]>(`/api/private-tables/${tableId}/friends`),
    /** Host only: everyone invited by username, newest first. */
    sentInvites: (tableId: number) =>
      api<SentInviteResponse[]>(`/api/private-tables/${tableId}/invites`),
    /** Host only: invites a player by username; they see it in the lobby. */
    invitePlayer: (tableId: number, username: string) =>
      api<SentInviteResponse>(`/api/private-tables/${tableId}/invites`, {
        method: 'POST',
        json: { username },
      }),
    /** Host only: takes back an invite. */
    cancelInvite: (tableId: number, inviteId: number) =>
      api<void>(`/api/private-tables/${tableId}/invites/${inviteId}`, { method: 'DELETE' }),
    /** Invites waiting for your answer, and how often to check again. */
    invitations: () => api<ReceivedInvitesResponse>('/api/private-tables/invitations'),
    /** Joins the table you were invited to. */
    acceptInvite: (inviteId: number) =>
      api<PrivateTableResponse>(`/api/private-tables/invitations/${inviteId}/accept`, {
        method: 'POST',
      }),
    /** Declines an invite. */
    declineInvite: (inviteId: number) =>
      api<void>(`/api/private-tables/invitations/${inviteId}/decline`, { method: 'POST' }),
    /** Your friends, requests for you and requests you sent, and how often to check again. */
    friends: () => api<FriendsResponse>('/api/friends'),
    /** Players whose username starts with `q` (2+ letters), up to 8, each with how they stand with you. */
    searchFriends: (q: string) =>
      api<FoundPlayerResponse[]>(`/api/friends/search?q=${encodeURIComponent(q)}`),
    /** Sends a friend request (if they had asked you, you become friends). */
    requestFriend: (username: string) =>
      api<FriendsResponse>('/api/friends/requests', { method: 'POST', json: { username } }),
    acceptFriend: (requestId: number) =>
      api<FriendsResponse>(`/api/friends/requests/${requestId}/accept`, { method: 'POST' }),
    declineFriend: (requestId: number) =>
      api<void>(`/api/friends/requests/${requestId}/decline`, { method: 'POST' }),
    /** Takes back a request you sent. */
    cancelFriendRequest: (requestId: number) =>
      api<void>(`/api/friends/requests/${requestId}`, { method: 'DELETE' }),
    removeFriend: (username: string) =>
      api<void>(`/api/friends/${encodeURIComponent(username)}`, { method: 'DELETE' }),

    /** Who an invite code (a player's own or a private table's) is from. No login needed; 404 if it doesn't work. */
    inviter: (code: string) =>
      api<InviterResponse>(`/api/invite-codes/${encodeURIComponent(code)}`),
    /** Your invite code (the link is /invite/{code}) and who signed up through your invites. */
    invites: () => api<InvitesResponse>('/api/invites'),
    /** A new invite code; links with the old one stop working. */
    newPersonalInviteCode: () => api<InvitesResponse>('/api/invites/code', { method: 'POST' }),
    /** Lobby notices: who joined through your invites, and bonuses paid. */
    inviteNotices: () => api<InviteNoticesResponse>('/api/invites/notices'),
    dismissInviteNotices: () => api<void>('/api/invites/notices/dismiss', { method: 'POST' }),
    /** Shows or hides table chat (and speech bubbles) at every table. */
    setShowTableChat: (showTableChat: boolean) =>
      api<UserResponse>('/api/users/me/table-chat', { method: 'PUT', json: { showTableChat } }),
    /** The players you muted in table chat, most recent first. */
    chatMutes: () => api<MutedPlayerResponse[]>('/api/chat/mutes'),
    /** Players whose username starts with `q` (2+ letters), with whether you muted them. */
    searchChatPlayers: (q: string) =>
      api<MuteSearchResultResponse[]>(`/api/chat/mutes/search?q=${encodeURIComponent(q)}`),
    /** Mutes a player's chat for you, at every table; answers with the muted list. */
    mutePlayer: (username: string) =>
      api<MutedPlayerResponse[]>(`/api/chat/mutes/${encodeURIComponent(username)}`, {
        method: 'PUT',
      }),
    unmutePlayer: (username: string) =>
      api<MutedPlayerResponse[]>(`/api/chat/mutes/${encodeURIComponent(username)}`, {
        method: 'DELETE',
      }),
    /** A one-time ticket for opening the table WebSocket (valid for 30 s). */
    socketTicket: () => api<SocketTicketResponse>('/api/tables/socket-ticket', { method: 'POST' }),
  };
}

export type Endpoints = ReturnType<typeof createEndpoints>;
