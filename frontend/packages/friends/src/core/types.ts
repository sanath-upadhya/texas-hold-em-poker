/** What a friend is doing, in the app's words (friends-starter's `FriendActivity`). */
export interface FriendActivity {
  /** A kind the app names (the poker site: PUBLIC, PRIVATE, PRACTICE). */
  kind: string;
  /** The place's id and name, when friends may follow them there. */
  placeId: number | null;
  placeName: string | null;
}

/** A friend with their online status. `avatar` is the app's avatar key. */
export interface Friend {
  username: string;
  avatar: string | null;
  since: string;
  online: boolean;
  lastSeenAt: string | null;
  /** Null when they aren't doing anything the app reports. */
  activity: FriendActivity | null;
}

/** A friend request waiting for an answer: from `username` (received) or to them (sent). */
export interface FriendRequest {
  id: number;
  username: string;
  avatar: string | null;
  sentAt: string;
}

export type FriendRelation = 'NONE' | 'FRIEND' | 'REQUEST_SENT' | 'REQUEST_RECEIVED';

/** A player a search found and how they stand with you. */
export interface FoundPlayer {
  username: string;
  avatar: string | null;
  relation: FriendRelation;
}

/** `GET /api/friends`: friends A to Z, requests newest first, how often to check again. */
export interface FriendsList {
  pollSeconds: number;
  friends: Friend[];
  received: FriendRequest[];
  sent: FriendRequest[];
}

/** What the online helpers need from a friend. */
export type Presence = Pick<Friend, 'online' | 'lastSeenAt' | 'activity'>;
