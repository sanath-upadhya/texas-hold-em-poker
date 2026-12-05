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
export type TableStateResponse = components['schemas']['TableStateResponse'];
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
/** Where a friend is playing; a public table's id and name only (private tables are never named). */
export type PlayingResponse = components['schemas']['PlayingResponse'];
export type FriendResponse = Omit<components['schemas']['FriendResponse'], 'playing'> & {
  /** Null when they aren't at a table. */
  playing: PlayingResponse | null;
};
export type FriendsResponse = Omit<components['schemas']['FriendsResponse'], 'friends'> & {
  friends: FriendResponse[];
};
export type FriendRequestResponse = components['schemas']['FriendRequestResponse'];
export type FoundPlayerResponse = components['schemas']['FoundPlayerResponse'];
export type FriendRelation = FoundPlayerResponse['relation'];
export type TableChatSettingRequest = components['schemas']['TableChatSettingRequest'];
/** A player you muted in table chat. */
export type MutedPlayerResponse = components['schemas']['MutedPlayerResponse'];
/** A player found by username, with whether you muted them. */
export type MuteSearchResultResponse = components['schemas']['MuteSearchResultResponse'];
