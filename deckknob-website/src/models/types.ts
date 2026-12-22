export type UserRole = 'dj' | 'member' | 'admin';

export interface DeckKnobUser {
  uid: string;
  email: string | null;
  username: string;
  displayName: string;
  avatar: string;
  coverImage?: string;
  bio: string;
  city?: string;
  role: UserRole;
  genres: string[];
  followersCount: number;
  followingCount: number;
  postsCount: number;
  socialLinks: Record<string, string>;
  isPrivate?: boolean;
  isVerified?: boolean;
  isOnline?: boolean;
}

export interface PostItem {
  id: string;
  authorId: string;
  authorUsername: string;
  authorAvatar: string;
  authorRole: UserRole;
  genre: string;
  mediaUrl: string;
  mediaType: 'image' | 'video';
  caption: string;
  likesCount: number;
  commentsCount: number;
  hashtags: string[];
  mentionedUsernames: string[];
  likedByMe?: boolean;
  savedByMe?: boolean;
  createdAtMs: number;
}

export interface CommentItem {
  id: string;
  postId: string;
  authorId: string;
  authorUsername: string;
  authorAvatar: string;
  text: string;
  gifUrl?: string;
  parentId?: string | null;
  likesCount: number;
  createdAtMs: number;
}

export interface StoryItem {
  id: string;
  authorId: string;
  authorUsername: string;
  authorAvatar: string;
  mediaUrl: string;
  mediaType: 'image' | 'video';
  caption?: string;
  viewers: string[];
  likedBy?: string[];
  isArchived?: boolean;
  createdAtMs: number;
  expiresAtMs: number;
  seenByMe?: boolean;
}

export interface StoryHighlight {
  id: string;
  ownerId: string;
  title: string;
  coverUrl: string;
  storyIds: string[];
  orderIndex: number;
  createdAtMs: number;
}

export interface KlypItem {
  id: string;
  authorId: string;
  authorUsername: string;
  authorAvatar: string;
  videoUrl: string;
  thumbnailUrl?: string;
  caption: string;
  genre: string;
  likesCount: number;
  commentsCount: number;
  sharesCount: number;
  likedByMe?: boolean;
  createdAtMs: number;
}

export interface ChatConversation {
  id: string;
  isGroup: boolean;
  name: string;
  avatar: string;
  participantIds: string[];
  lastMessage: string;
  lastMessageAtMs: number;
  unreadCount: number;
  disappearingEnabled?: boolean;
}

export interface ChatMessage {
  id: string;
  conversationId: string;
  senderId: string;
  senderName: string;
  senderAvatar: string;
  text: string;
  mediaUrl?: string;
  mediaType?: 'image' | 'video' | 'gif' | 'audio';
  createdAtMs: number;
  readBy: string[];
}

export interface EventItem {
  id: string;
  title: string;
  venue: string;
  city: string;
  genre: string;
  description: string;
  coverUrl: string;
  startsAtMs: number;
  endsAtMs?: number;
  attendeesCount: number;
  createdBy: string;
  isAttending?: boolean;
  lineup?: string[];
}

export interface NotificationItem {
  id: string;
  type:
    | 'like'
    | 'comment'
    | 'story_like'
    | 'story_reply'
    | 'follow'
    | 'follow_request'
    | 'follow_accepted'
    | 'mention'
    | 'message'
    | 'event'
    | 'system';
  fromUid?: string;
  actorName: string;
  actorAvatar: string;
  message: string;
  referenceId?: string;
  targetRoute: string;
  read: boolean;
  createdAtMs: number;
}

export interface DJTrackDto {
  id: string;
  owner: string;
  title: string;
  genre: string;
  bpm: number | null;
  duration_seconds: number | null;
  allow_download: boolean;
  is_public: boolean;
  artwork_url?: string | null;
  created_at?: string;
}

export interface MusicStudioJobDto {
  id: string;
  original_filename: string;
  status: 'queued' | 'processing' | 'completed' | 'failed' | 'cancelled';
  progress: number;
  detected_key?: string | null;
  detected_scale?: string | null;
  detected_bpm?: number | null;
  confidence?: number | null;
  duration_seconds?: number | null;
  vocals_ready: boolean;
  instrumental_ready: boolean;
  error_message?: string | null;
  created_at?: string;
}

export const DECKKNOB_GENRES = [
  'All',
  'Afro House',
  'Techno',
  'House',
  'Tech House',
  'Melodic Techno',
  'Drum & Bass',
  'Ambient',
  'Trance',
  'Hip-Hop',
] as const;
