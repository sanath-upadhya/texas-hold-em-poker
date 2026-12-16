import type { components } from './schema';

// Friendly names for the generated API types (regenerate with `npm run gen:api`).
export type AuthResponse = components['schemas']['AuthResponse'];
export type UserResponse = components['schemas']['UserResponse'];
/** PLAYER, ANALYTICS or ADMIN; each has what the ones before it have. */
export type Role = UserResponse['role'];
export type RegisterRequest = components['schemas']['RegisterRequest'];
export type LoginRequest = components['schemas']['LoginRequest'];
export type PendingRegistrationResponse = components['schemas']['PendingRegistrationResponse'];
export type VerifyRegistrationRequest = components['schemas']['VerifyRegistrationRequest'];
export type ForgotPasswordRequest = components['schemas']['ForgotPasswordRequest'];
export type PasswordResetResponse = components['schemas']['PasswordResetResponse'];
export type ResetPasswordRequest = components['schemas']['ResetPasswordRequest'];
export type Avatar = components['schemas']['Avatar'];
export type UpdateAvatarRequest = components['schemas']['UpdateAvatarRequest'];
export type DeleteAccountRequest = components['schemas']['DeleteAccountRequest'];
export type ChangePasswordRequest = components['schemas']['ChangePasswordRequest'];
export type AppearOfflineRequest = components['schemas']['AppearOfflineRequest'];
export type TableSummaryResponse = components['schemas']['TableSummaryResponse'];
export type StakeLevelResponse = components['schemas']['StakeLevelResponse'];
export type PlayResponse = components['schemas']['PlayResponse'];
export type TopUpStatusResponse = components['schemas']['TopUpStatusResponse'];
export type TableSpeedResponse = components['schemas']['TableSpeedResponse'];
export type CoachHintResponse = components['schemas']['CoachHintResponse'];
export type CoachNoteResponse = components['schemas']['CoachNoteResponse'];
/** The practice coach at the viewer's practice table. */
export type CoachResponse = Omit<components['schemas']['CoachResponse'], 'hint' | 'note'> & {
  /** Null when it isn't the viewer's turn or the coach is off. */
  hint: CoachHintResponse | null;
  /** Null once the next turn's hint is out, or before any move. */
  note: CoachNoteResponse | null;
};
export type TableStateResponse = Omit<components['schemas']['TableStateResponse'], 'coach'> & {
  /** Null except for the player at their own practice table. */
  coach: CoachResponse | null;
};
export type PracticeCoachResponse = Omit<
  components['schemas']['PracticeCoachResponse'],
  'table'
> & {
  /** Null when the player has no practice table. */
  table: TableStateResponse | null;
};
export type SeatResponse = components['schemas']['SeatResponse'];
export type LegalActionsResponse = components['schemas']['LegalActionsResponse'];
export type SitDownRequest = components['schemas']['SitDownRequest'];
export type ActionRequest = components['schemas']['ActionRequest'];
export type SocketTicketResponse = components['schemas']['SocketTicketResponse'];
export type ActionClockResponse = components['schemas']['ActionClockResponse'];
export type BotDifficulty = components['schemas']['BotDifficulty'];
export type PracticeBotRequest = components['schemas']['PracticeBotRequest'];
export type PracticeRequest = components['schemas']['PracticeRequest'];
export type PracticeTableResponse = components['schemas']['PracticeTableResponse'];
export type PracticeOptionsResponse = components['schemas']['PracticeOptionsResponse'];
export type PracticeDifficultyResponse = components['schemas']['PracticeDifficultyResponse'];
export type PracticeBlindsResponse = components['schemas']['PracticeBlindsResponse'];
export type CreatePrivateTableRequest = components['schemas']['CreatePrivateTableRequest'];
export type PrivateTableOptionsResponse = components['schemas']['PrivateTableOptionsResponse'];
export type PrivateTableBlindsResponse = components['schemas']['PrivateTableBlindsResponse'];
/** A private table. `hostAvatar` is null for a deleted host (the schema can't say so). */
export type PrivateTableResponse = Omit<
  components['schemas']['PrivateTableResponse'],
  'hostAvatar'
> & {
  hostAvatar: Avatar | null;
};
/** What an invite link shows. `hostAvatar` is null for a deleted host. */
export type PrivateTableInviteResponse = Omit<
  components['schemas']['PrivateTableInviteResponse'],
  'hostAvatar'
> & { hostAvatar: Avatar | null };
export type InvitePlayerRequest = components['schemas']['InvitePlayerRequest'];
/** A player the host's search found. `avatar` is null if they never picked one. */
export type InvitablePlayerResponse = Omit<
  components['schemas']['InvitablePlayerResponse'],
  'avatar'
> & { avatar: Avatar | null };
/** An invite the host sent. */
export type SentInviteResponse = Omit<components['schemas']['SentInviteResponse'], 'avatar'> & {
  avatar: Avatar | null;
};
export type SentInviteStatus = SentInviteResponse['status'];
/** An invite waiting for your answer. `invitedByAvatar` is null for a deleted host. */
export type ReceivedInviteResponse = Omit<
  components['schemas']['ReceivedInviteResponse'],
  'invitedByAvatar'
> & { invitedByAvatar: Avatar | null };
export type ReceivedInvitesResponse = Omit<
  components['schemas']['ReceivedInvitesResponse'],
  'invites'
> & { invites: ReceivedInviteResponse[] };
export type HandListResponse = components['schemas']['HandListResponse'];
/** Which hands the history lists: public and private tables, or your own practice hands. */
export type HandSource = 'real' | 'practice';
/** The Coach report (`GET /api/coach`). */
export type CoachReportResponse = components['schemas']['CoachReportResponse'];
export type CoachNumberResponse = components['schemas']['CoachNumberResponse'];
export type CoachLeakResponse = components['schemas']['CoachLeakResponse'];
export type CoachExampleResponse = components['schemas']['CoachExampleResponse'];
export type CoachWeekResponse = components['schemas']['CoachWeekResponse'];
export type CoachSideResponse = components['schemas']['CoachSideResponse'];
export type CoachSource = 'real' | 'practice' | 'both';
export type CoachPeriod = '30' | '90' | 'all';
export type HandSummaryResponse = components['schemas']['HandSummaryResponse'];
export type HandStatsResponse = components['schemas']['HandStatsResponse'];
export type LeaderboardResponse = components['schemas']['LeaderboardResponse'];
export type LeaderboardEntryResponse = components['schemas']['LeaderboardEntryResponse'];
export type LeaderboardPeriod = LeaderboardResponse['period'];
export type AnalyticsSummaryResponse = components['schemas']['AnalyticsSummaryResponse'];
export type AnalyticsDayResponse = components['schemas']['AnalyticsDayResponse'];
export type HandActionResponse = components['schemas']['HandActionResponse'];
export type HandPotResponse = components['schemas']['HandPotResponse'];
/** A player in a past hand. `avatar` is null for a deleted account (the schema can't say so). */
export type HandPlayerResponse = Omit<components['schemas']['HandPlayerResponse'], 'avatar'> & {
  avatar: Avatar | null;
};
export type HandDetailResponse = Omit<components['schemas']['HandDetailResponse'], 'players'> & {
  players: HandPlayerResponse[];
};
/**
 * What a friend is doing (friends-starter's activity): at a public table (`placeId`/`placeName` =
 * the table, so you can join), a private table (never named) or practicing.
 */
export type ActivityResponse = Omit<components['schemas']['ActivityResponse'], 'kind'> & {
  kind: 'PUBLIC' | 'PRIVATE' | 'PRACTICE';
};
export type FriendResponse = Omit<
  components['schemas']['FriendResponse'],
  'activity' | 'avatar'
> & {
  avatar: Avatar | null;
  /** Null when they aren't playing. */
  activity: ActivityResponse | null;
};
export type FriendsResponse = Omit<
  components['schemas']['FriendsResponse'],
  'friends' | 'received' | 'sent'
> & {
  friends: FriendResponse[];
  received: FriendRequestResponse[];
  sent: FriendRequestResponse[];
};
export type FriendRequestResponse = Omit<
  components['schemas']['FriendRequestResponse'],
  'avatar'
> & {
  avatar: Avatar | null;
};
export type InviterResponse = components['schemas']['InviterResponse'];
export type InvitesResponse = components['schemas']['InvitesResponse'];
/** A held invite bonus in Admin › Invites; `reason` SAME_IP or MANY_FROM_IP. */
export type HeldInviteResponse = Omit<components['schemas']['HeldInviteResponse'], 'reason'> & {
  reason: string | null;
};
export type AdminInvitesResponse = Omit<components['schemas']['AdminInvitesResponse'], 'held'> & {
  held: HeldInviteResponse[];
};
/** Someone a player invited, on their admin page (`state`/`reason` as in `referrals`). */
export type AdminInviteeResponse = Omit<
  components['schemas']['AdminInviteeResponse'],
  'reason' | 'bonusChips' | 'decidedBy'
> & { reason: string | null; bonusChips: number | null; decidedBy: string | null };
export type InvitedByResponse = Omit<components['schemas']['InvitedByResponse'], 'reason'> & {
  reason: string | null;
};
/** A player's invites on their admin page. */
export type AdminPlayerInvitesResponse = Omit<
  components['schemas']['AdminPlayerInvitesResponse'],
  'code' | 'pausedAt' | 'invitedBy' | 'invites'
> & {
  code: string | null;
  pausedAt: string | null;
  invitedBy: InvitedByResponse | null;
  invites: AdminInviteeResponse[];
};
export type AllowInviteResponse = Omit<components['schemas']['AllowInviteResponse'], 'invites'> & {
  invites: AdminInvitesResponse;
};
export type JoinedPlayerResponse = components['schemas']['JoinedPlayerResponse'];
export type InviteNoticeResponse = components['schemas']['InviteNoticeResponse'];
export type InviteNoticesResponse = components['schemas']['InviteNoticesResponse'];
export type FoundPlayerResponse = Omit<components['schemas']['FoundPlayerResponse'], 'avatar'> & {
  avatar: Avatar | null;
};
export type FriendRelation = FoundPlayerResponse['relation'];
export type TableChatSettingRequest = components['schemas']['TableChatSettingRequest'];
/** A player you muted in table chat. */
export type MutedPlayerResponse = components['schemas']['MutedPlayerResponse'];
/** A player found by username, with whether you muted them. */
export type MuteSearchResultResponse = components['schemas']['MuteSearchResultResponse'];
/**
 * A change an admin made. Fields the action doesn't use are null; `admin` is null for
 * scripts/set-role.sh; bot changes have no `target` and say what changed in `detail`.
 */
export type AdminActionResponse = Omit<
  components['schemas']['AdminActionResponse'],
  'admin' | 'target' | 'fromRole' | 'toRole' | 'amount' | 'reason' | 'detail'
> & {
  admin: string | null;
  target: string | null;
  fromRole: Role | null;
  toRole: Role | null;
  amount: number | null;
  reason: string | null;
  detail: string | null;
};
export type AdminActionType = AdminActionResponse['action'];
/** One difficulty in the admin Bots tab; `peopleBbPer100` is null with no hands this week. */
export type BotDifficultyResponse = Omit<
  components['schemas']['BotDifficultyResponse'],
  'peopleBbPer100' | 'tunedAt'
> & { peopleBbPer100: number | null; tunedAt: string | null };
export type BotBrain = BotDifficultyResponse['brain'];
export type BotTuningRunResponse = Omit<
  components['schemas']['BotTuningRunResponse'],
  'version'
> & {
  version: number | null;
};
export type BotTuningResponse = Omit<
  components['schemas']['BotTuningResponse'],
  'lastRunAt' | 'lastRun' | 'runningSince'
> & { lastRunAt: string | null; lastRun: BotTuningRunResponse[]; runningSince: string | null };
/** The newest trained model a running server has loaded; report numbers are null if unknown. */
export type BotModelResponse = Omit<
  components['schemas']['BotModelResponse'],
  'selfPlayHands' | 'headsUpBbPer100' | 'sixHandedBbPer100' | 'testHands'
> & {
  selfPlayHands: number | null;
  headsUpBbPer100: number | null;
  sixHandedBbPer100: number | null;
  testHands: number | null;
};
/** A running server: the model it has loaded (null if none) and its last model problem. */
export type BotModelServerResponse = Omit<
  components['schemas']['BotModelServerResponse'],
  'modelVersion' | 'loadedAt' | 'error' | 'errorAt'
> & {
  modelVersion: number | null;
  loadedAt: string | null;
  error: string | null;
  errorAt: string | null;
};
export type BotsOverviewResponse = Omit<
  components['schemas']['BotsOverviewResponse'],
  'difficulties' | 'tuning' | 'model' | 'modelServers'
> & {
  difficulties: BotDifficultyResponse[];
  tuning: BotTuningResponse;
  model: BotModelResponse | null;
  modelServers: BotModelServerResponse[];
};
export type BotChangeResponse = components['schemas']['BotChangeResponse'];
/** One tuned version; v0 (`source` RULES) is the shipped numbers and has no `createdAt`. */
export type BotVersionResponse = Omit<
  components['schemas']['BotVersionResponse'],
  'createdAt' | 'testResult' | 'rolledBackTo' | 'createdBy' | 'note'
> & {
  createdAt: string | null;
  testResult: string | null;
  rolledBackTo: number | null;
  createdBy: string | null;
  note: string | null;
};
export type BotHistoryResponse = Omit<components['schemas']['BotHistoryResponse'], 'versions'> & {
  versions: BotVersionResponse[];
};
/** One deploy; `requestedBy` null = run from the command line on the server. */
export type DeployResponse = Omit<
  components['schemas']['DeployResponse'],
  'requestedBy' | 'note' | 'startedAt' | 'finishedAt' | 'step' | 'error'
> & {
  requestedBy: string | null;
  note: string | null;
  startedAt: string | null;
  finishedAt: string | null;
  /** The step it's on or stopped at, from 1 (see `DeployOverviewResponse.steps`). */
  step: number | null;
  error: string | null;
};
export type DeployStatus = DeployResponse['status'];
export type DeployChangeResponse = Omit<components['schemas']['DeployChangeResponse'], 'pr'> & {
  pr: number | null;
};
export type DeployLiveResponse = Omit<
  components['schemas']['DeployLiveResponse'],
  'pr' | 'deployedAt'
> & { pr: number | null; deployedAt: string | null };
export type DeployReleaseResponse = Omit<
  components['schemas']['DeployReleaseResponse'],
  'pr' | 'changes'
> & { pr: number | null; changes: DeployChangeResponse[] };
/** Admin › Deploy: what's live, the newest release, and the latest deploys. */
export type DeployOverviewResponse = Omit<
  components['schemas']['DeployOverviewResponse'],
  'helper' | 'live' | 'newest' | 'current' | 'recent'
> & {
  helper: { lastSeenAt: string | null; online: boolean };
  live: DeployLiveResponse | null;
  newest: DeployReleaseResponse | null;
  current: DeployResponse | null;
  recent: DeployResponse[];
};
export type AdminActionPageResponse = Omit<
  components['schemas']['AdminActionPageResponse'],
  'actions' | 'nextBefore'
> & { actions: AdminActionResponse[]; nextBefore: number | null };
/** One player in the admin search; `lastSeenAt` is null if never seen. */
export type AdminUserSummaryResponse = Omit<
  components['schemas']['AdminUserSummaryResponse'],
  'lastSeenAt' | 'avatar'
> & { lastSeenAt: string | null; avatar: Avatar | null };
export type AdminUserPageResponse = Omit<
  components['schemas']['AdminUserPageResponse'],
  'users'
> & {
  users: AdminUserSummaryResponse[];
};
export type AccountStatus = AdminUserSummaryResponse['status'];
export type AdminSeatResponse = components['schemas']['AdminSeatResponse'];
export type AdminChipChangeResponse = Omit<
  components['schemas']['AdminChipChangeResponse'],
  'tableName' | 'note'
> & { tableName: string | null; note: string | null };
/** A player's page in the admin console. */
export type AdminUserResponse = Omit<
  components['schemas']['AdminUserResponse'],
  'lockedAt' | 'lastSeenAt' | 'avatar' | 'chipHistory' | 'actions'
> & {
  lockedAt: string | null;
  lastSeenAt: string | null;
  avatar: Avatar | null;
  chipHistory: AdminChipChangeResponse[];
  actions: AdminActionResponse[];
};
export type AdminUserFilter = 'all' | 'staff' | 'locked';
