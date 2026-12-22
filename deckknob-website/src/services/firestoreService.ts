import {
  addDoc,
  collection,
  deleteDoc,
  doc,
  getDoc,
  getDocs,
  increment,
  limit,
  onSnapshot,
  orderBy,
  query,
  serverTimestamp,
  setDoc,
  updateDoc,
  where,
  writeBatch,
  arrayUnion,
  arrayRemove,
} from 'firebase/firestore';
import type {
  ChatConversation,
  ChatMessage,
  CommentItem,
  DeckKnobUser,
  EventItem,
  KlypItem,
  NotificationItem,
  PostItem,
  StoryItem,
  StoryHighlight,
} from '../models/types';
import { extractHashtags, extractMentions } from '../utilities/format';
import { db, isFirebaseConfigured } from './firebase';

function toMillis(ts: unknown): number {
  if (!ts) return Date.now();
  if (typeof ts === 'number') return ts;
  if (ts instanceof Date) return ts.getTime();
  if (typeof ts === 'object' && ts !== null) {
    const maybe = ts as { toMillis?: () => number; toDate?: () => Date };
    if (typeof maybe.toMillis === 'function') return maybe.toMillis();
    if (typeof maybe.toDate === 'function') return maybe.toDate().getTime();
  }
  const parsed = new Date(String(ts)).getTime();
  return Number.isNaN(parsed) ? Date.now() : parsed;
}

export const firestoreService = {
  isReady(): boolean {
    return Boolean(db && isFirebaseConfigured);
  },

  // ── Posts (shared `posts` collection) ────────────────────────────────────────
  subscribePosts(
    onData: (posts: PostItem[]) => void,
    options: { genre?: string; maxItems?: number } = {}
  ): () => void {
    if (!db || !isFirebaseConfigured) {
      onData([]);
      return () => undefined;
    }
    const maxItems = options.maxItems ?? 30;
    const baseRef = collection(db, 'posts');
    const q = query(baseRef, orderBy('createdAt', 'desc'), limit(maxItems));
    return onSnapshot(
      q,
      (snap) => {
        const items: PostItem[] = snap.docs
          .map((d) => {
            const x = d.data();
            const caption = String(x.caption ?? '');
            return {
              id: d.id,
              authorId: String(x.authorId ?? ''),
              authorUsername: String(x.authorUsername ?? 'selector'),
              authorAvatar: String(x.authorAvatar ?? ''),
              authorRole: (x.authorRole as PostItem['authorRole']) ?? 'dj',
              genre: String(x.genre ?? 'all'),
              mediaUrl: String(x.mediaUrl ?? x.media_url ?? ''),
              mediaType: ((x.mediaType ?? x.media_type) === 'video' ? 'video' : 'image') as 'image' | 'video',
              caption,
              likesCount: Number(x.likes_count ?? x.likesCount ?? 0),
              commentsCount: Number(x.comments_count ?? x.commentsCount ?? 0),
              hashtags: Array.isArray(x.hashtags) ? x.hashtags : extractHashtags(caption),
              mentionedUsernames: Array.isArray(x.mentionedUsernames)
                ? x.mentionedUsernames
                : extractMentions(caption),
              createdAtMs: toMillis(x.createdAt),
            };
          })
          .filter((p) => {
            if (!options.genre || options.genre.toLowerCase() === 'all') return true;
            return p.genre.toLowerCase() === options.genre.toLowerCase();
          });
        onData(items);
      },
      () => onData([])
    );
  },

  async createPost(params: {
    user: DeckKnobUser;
    mediaUrl: string;
    mediaType: 'image' | 'video';
    caption: string;
    genre: string;
  }): Promise<string> {
    if (!db || !isFirebaseConfigured) throw new Error('Firebase is not configured.');
    const ref = doc(collection(db, 'posts'));
    const hashtags = extractHashtags(params.caption);
    const mentionedUsernames = extractMentions(params.caption);
    await setDoc(ref, {
      id: ref.id,
      authorId: params.user.uid,
      authorUsername: params.user.username,
      authorAvatar: params.user.avatar,
      authorRole: params.user.role,
      genre: params.genre.toLowerCase(),
      media_url: params.mediaUrl,
      mediaUrl: params.mediaUrl,
      media_type: params.mediaType,
      mediaType: params.mediaType,
      caption: params.caption,
      likes_count: 0,
      comments_count: 0,
      hashtags,
      mentionedUsernames,
      createdAt: serverTimestamp(),
      updatedAt: serverTimestamp(),
    });
    return ref.id;
  },

  async togglePostLike(postId: string, uid: string, liked: boolean): Promise<void> {
    if (!db || !isFirebaseConfigured || !uid) return;
    // Matches frontend/firestore.rules:102-108 (`likes/${targetId}_${userId}`) and Android PostRepository
    const likeRef = doc(db, 'likes', `${postId}_${uid}`);
    const postRef = doc(db, 'posts', postId);
    if (liked) {
      await setDoc(likeRef, {
        targetId: postId,
        targetType: 'post',
        userId: uid,
        createdAt: serverTimestamp(),
      });
      await updateDoc(postRef, { likes_count: increment(1), updatedAt: serverTimestamp() });
    } else {
      await deleteDoc(likeRef);
      await updateDoc(postRef, { likes_count: increment(-1), updatedAt: serverTimestamp() });
    }
  },

  async deletePost(postId: string): Promise<void> {
    if (!db || !isFirebaseConfigured) throw new Error('Firebase is not configured.');
    await deleteDoc(doc(db, 'posts', postId));
  },

  subscribeComments(
    postId: string,
    onData: (items: CommentItem[]) => void,
    targetCollection: 'posts' | 'reels' = 'posts'
  ): () => void {
    if (!db || !isFirebaseConfigured) {
      onData([]);
      return () => undefined;
    }
    const q = query(collection(db, targetCollection, postId, 'comments'), orderBy('createdAt', 'asc'), limit(100));
    return onSnapshot(
      q,
      (snap) => {
        onData(
          snap.docs.map((d) => {
            const x = d.data();
            return {
              id: d.id,
              postId,
              authorId: String(x.authorId ?? ''),
              authorUsername: String(x.authorUsername ?? 'user'),
              authorAvatar: String(x.authorAvatar ?? ''),
              text: String(x.text ?? ''),
              gifUrl: x.gifUrl ? String(x.gifUrl) : undefined,
              parentId: x.parentId ? String(x.parentId) : null,
              likesCount: Number(x.likesCount ?? 0),
              createdAtMs: toMillis(x.createdAt),
            };
          })
        );
      },
      () => onData([])
    );
  },

  async addComment(
    postId: string,
    user: DeckKnobUser,
    text: string,
    gifUrl?: string,
    targetCollection: 'posts' | 'reels' = 'posts'
  ): Promise<void> {
    if (!db || !isFirebaseConfigured) throw new Error('Firebase is not configured.');
    await addDoc(collection(db, targetCollection, postId, 'comments'), {
      authorId: user.uid,
      authorUsername: user.username,
      authorAvatar: user.avatar,
      text: text.trim(),
      gifUrl: gifUrl ?? null,
      likesCount: 0,
      createdAt: serverTimestamp(),
    });
    await updateDoc(doc(db, targetCollection, postId), {
      comments_count: increment(1),
      updatedAt: serverTimestamp(),
    });
  },

  // ── Stories (shared `stories` collection) ────────────────────────────────────
  subscribeStories(currentUid: string, onData: (stories: StoryItem[]) => void): () => void {
    if (!db || !isFirebaseConfigured) {
      onData([]);
      return () => undefined;
    }

    const publicById = new Map<string, StoryItem>();
    const ownById = new Map<string, StoryItem>();
    const mapStory = (d: { id: string; data: () => Record<string, unknown> }): StoryItem => {
      const x = d.data();
      const viewers: string[] = Array.isArray(x.viewers) ? (x.viewers as string[]) : [];
      const likedBy: string[] = Array.isArray(x.likedBy) ? (x.likedBy as string[]) : [];
      return {
        id: d.id,
        authorId: String(x.authorId ?? ''),
        authorUsername: String(x.authorUsername ?? 'selector'),
        authorAvatar: String(x.authorAvatar ?? ''),
        mediaUrl: String(x.mediaUrl ?? x.media_url ?? ''),
        mediaType: ((x.mediaType ?? x.media_type) === 'video' ? 'video' : 'image') as 'image' | 'video',
        caption: x.caption ? String(x.caption) : undefined,
        viewers,
        likedBy,
        isArchived: Boolean(x.isArchived),
        createdAtMs: toMillis(x.createdAt),
        expiresAtMs: toMillis(x.expiresAt),
        seenByMe: currentUid ? viewers.includes(currentUid) : false,
      };
    };

    const emit = () => {
      const now = Date.now();
      const merged = new Map<string, StoryItem>();
      // Merge public projection first, then let authoritative own stories overlay
      for (const [id, item] of publicById.entries()) merged.set(id, item);
      for (const [id, item] of ownById.entries()) merged.set(id, item);

      const items = Array.from(merged.values())
        .filter((s) => !s.isArchived && s.mediaUrl && (s.expiresAtMs === 0 || s.expiresAtMs > now))
        .sort((a, b) => {
          if (currentUid) {
            const aMine = a.authorId === currentUid ? 1 : 0;
            const bMine = b.authorId === currentUid ? 1 : 0;
            if (aMine !== bMine) return bMine - aMine;
          }
          if (a.seenByMe !== b.seenByMe) return a.seenByMe ? 1 : -1;
          return b.createdAtMs - a.createdAtMs;
        });
      onData(items);
    };

    const unsubs: Array<() => void> = [];

    // 1. Narrowly scoped publicStories projection (replace map on every snapshot so removals propagate live)
    const publicProjQuery = query(
      collection(db, 'publicStories'),
      where('audience', '==', 'everyone'),
      where('isArchived', '==', false),
      limit(80)
    );
    unsubs.push(
      onSnapshot(
        publicProjQuery,
        (snap) => {
          publicById.clear();
          for (const d of snap.docs) {
            publicById.set(d.id, mapStory(d));
          }
          emit();
        },
        (err) => {
          console.warn('[DECKKNOB][publicStories]', err.code, err.message);
          emit();
        }
      )
    );

    // 2. Always subscribe to current user's own stories (isolated map so public snapshot clears never drop own stories)
    if (currentUid) {
      const ownQuery = query(
        collection(db, 'stories'),
        where('authorId', '==', currentUid),
        limit(20)
      );
      unsubs.push(
        onSnapshot(
          ownQuery,
          (snap) => {
            ownById.clear();
            for (const d of snap.docs) {
              ownById.set(d.id, mapStory(d));
            }
            emit();
          },
          (err) => {
            console.warn('[DECKKNOB][stories:own]', err.code, err.message);
            emit();
          }
        )
      );
    }

    return () => {
      for (const unsub of unsubs) unsub();
    };
  },

  async markStoryViewed(storyId: string, user: DeckKnobUser, authorId?: string): Promise<void> {
    if (!db || !isFirebaseConfigured || !user.uid || (authorId && authorId === user.uid)) return;
    const storyRef = doc(db, 'stories', storyId);
    await setDoc(
      doc(db, 'stories', storyId, 'views', user.uid),
      {
        uid: user.uid,
        username: user.username,
        displayName: user.displayName || user.username,
        avatar: user.avatar || '',
        viewedAt: serverTimestamp(),
      },
      { merge: true }
    );
    await updateDoc(storyRef, {
      viewers: arrayUnion(user.uid),
      updatedAt: serverTimestamp(),
    });
  },

  async getStoryViewers(
    storyId: string,
    fallbackUids: string[] = []
  ): Promise<Array<{ uid: string; username: string; displayName: string; avatar: string; liked: boolean; reactionEmoji: string; viewedAtMs: number }>> {
    if (!db || !isFirebaseConfigured || !storyId) return [];
    const byUid = new Map<
      string,
      { uid: string; username: string; displayName: string; avatar: string; liked: boolean; reactionEmoji: string; viewedAtMs: number }
    >();
    try {
      const snap = await getDocs(collection(db, 'stories', storyId, 'views'));
      for (const d of snap.docs) {
        const x = d.data();
        const uid = String(x.uid ?? d.id);
        byUid.set(uid, {
          uid,
          username: String(x.username ?? 'dj'),
          displayName: String(x.displayName ?? x.username ?? 'DJ'),
          avatar: String(x.avatar ?? ''),
          liked: Boolean(x.liked),
          reactionEmoji: String(x.reactionEmoji ?? ''),
          viewedAtMs: toMillis(x.viewedAt),
        });
      }
    } catch {
      // Ignore if subcollection read is restricted
    }

    const missing = fallbackUids.filter((u) => u && !byUid.has(u));
    if (missing.length > 0) {
      const users = await this.getUsersByIds(missing);
      for (const uid of missing) {
        const u = users[uid];
        byUid.set(uid, {
          uid,
          username: u?.username ?? uid.slice(0, 8),
          displayName: u?.displayName ?? u?.username ?? 'DJ',
          avatar: u?.avatar ?? '',
          liked: false,
          reactionEmoji: '',
          viewedAtMs: 0,
        });
      }
    }

    return Array.from(byUid.values()).sort((a, b) => b.viewedAtMs - a.viewedAtMs);
  },

  subscribeStoryViewers(
    storyId: string,
    authorId: string,
    fallbackUids: string[],
    onData: (
      viewers: Array<{ uid: string; username: string; displayName: string; avatar: string; liked: boolean; reactionEmoji: string; viewedAtMs: number }>
    ) => void
  ): () => void {
    if (!db || !isFirebaseConfigured || !storyId) {
      onData([]);
      return () => undefined;
    }
    return onSnapshot(
      collection(db, 'stories', storyId, 'views'),
      async (snap) => {
        const byUid = new Map<
          string,
          { uid: string; username: string; displayName: string; avatar: string; liked: boolean; reactionEmoji: string; viewedAtMs: number }
        >();
        for (const d of snap.docs) {
          const x = d.data();
          const uid = String(x.uid ?? d.id);
          if (!uid || uid === authorId) continue;
          byUid.set(uid, {
            uid,
            username: String(x.username ?? 'dj'),
            displayName: String(x.displayName ?? x.username ?? 'DJ'),
            avatar: String(x.avatar ?? ''),
            liked: Boolean(x.liked),
            reactionEmoji: String(x.reactionEmoji ?? ''),
            viewedAtMs: toMillis(x.viewedAt),
          });
        }
        const missing = fallbackUids.filter((u) => u && u !== authorId && !byUid.has(u));
        if (missing.length > 0) {
          const users = await this.getUsersByIds(missing);
          for (const uid of missing) {
            const u = users[uid];
            byUid.set(uid, {
              uid,
              username: u?.username ?? uid.slice(0, 8),
              displayName: u?.displayName ?? u?.username ?? 'DJ',
              avatar: u?.avatar ?? '',
              liked: false,
              reactionEmoji: '',
              viewedAtMs: 0,
            });
          }
        }
        onData(Array.from(byUid.values()).sort((a, b) => b.viewedAtMs - a.viewedAtMs));
      },
      () => onData([])
    );
  },

  async createStory(params: {
    user: DeckKnobUser;
    mediaUrl: string;
    mediaType: 'image' | 'video';
    caption?: string;
    privacy?: 'everyone' | 'followers' | 'close_friends';
    mentions?: string[];
  }): Promise<string> {
    if (!db || !isFirebaseConfigured) throw new Error('Firebase is not configured. Add VITE_FIREBASE_* keys to .env.');
    const ref = doc(collection(db, 'stories'));
    const audience = params.privacy ?? 'everyone';
    const expiresAt = new Date(Date.now() + 24 * 60 * 60 * 1000);
    const storyDocData = {
      id: ref.id,
      authorId: params.user.uid,
      authorUsername: params.user.username,
      authorAvatar: params.user.avatar,
      media_url: params.mediaUrl,
      mediaUrl: params.mediaUrl,
      media_type: params.mediaType,
      mediaType: params.mediaType,
      caption: params.caption ?? '',
      audience,
      privacy: audience,
      mentions: params.mentions ?? [],
      viewers: [],
      isArchived: false,
      isDraft: false,
      createdAt: serverTimestamp(),
      expiresAt,
    };
    // Atomic writeBatch ensures both stories/{id} and eligible publicStories/{id} succeed or fail together.
    // Compatible with the deployed getAfter() cross-check rule on publicStories/{storyId}.
    const batch = writeBatch(db);
    batch.set(ref, storyDocData);
    if (audience === 'everyone' && !params.user.isPrivate) {
      batch.set(doc(db, 'publicStories', ref.id), {
        id: ref.id,
        authorId: params.user.uid,
        authorUsername: params.user.username,
        authorAvatar: params.user.avatar,
        mediaUrl: params.mediaUrl,
        mediaType: params.mediaType,
        caption: params.caption ?? '',
        audience: 'everyone',
        isArchived: false,
        createdAt: serverTimestamp(),
        expiresAt,
      });
    }
    await batch.commit();
    return ref.id;
  },

  async deleteStory(storyId: string): Promise<void> {
    if (!db || !isFirebaseConfigured) throw new Error('Firebase is not configured.');
    const storyRef = doc(db, 'stories', storyId);
    const projRef = doc(db, 'publicStories', storyId);

    // Atomically delete source story and public projection; never silently swallow projection delete errors.
    const batch = writeBatch(db);
    batch.delete(storyRef);
    batch.delete(projRef);
    await batch.commit();
  },

  async toggleStoryLike(
    storyId: string,
    user: DeckKnobUser,
    currentlyLiked: boolean,
    authorId?: string
  ): Promise<boolean> {
    if (!db || !isFirebaseConfigured || !storyId || !user?.uid) return currentlyLiked;
    const nextLiked = !currentlyLiked;
    const storyRef = doc(db, 'stories', storyId);
    await updateDoc(storyRef, {
      likedBy: nextLiked ? arrayUnion(user.uid) : arrayRemove(user.uid),
      updatedAt: serverTimestamp(),
    });
    await setDoc(
      doc(db, 'stories', storyId, 'views', user.uid),
      {
        uid: user.uid,
        username: user.username,
        avatar: user.avatar,
        liked: nextLiked,
        viewedAt: serverTimestamp(),
      },
      { merge: true }
    );
    if (nextLiked && authorId && authorId !== user.uid) {
      await firestoreService.createNotification({
        targetUid: authorId,
        type: 'story_like',
        fromUser: user,
        message: 'liked your story.',
        referenceId: storyId,
        targetRoute: `/profile/${user.uid}`,
      }).catch(() => undefined);
    }
    return nextLiked;
  },

  async sendStoryReply(story: StoryItem, user: DeckKnobUser, replyText: string): Promise<void> {
    if (!db || !isFirebaseConfigured) throw new Error('Firebase is not configured.');
    const trimmed = replyText.trim();
    if (!trimmed) return;
    await addDoc(collection(db, 'storyReplies'), {
      storyId: story.id,
      storyAuthorId: story.authorId,
      authorId: user.uid,
      text: trimmed,
      createdAt: serverTimestamp(),
    });
    if (story.authorId && story.authorId !== user.uid) {
      try {
        const chatId = [user.uid, story.authorId].sort().join('_');
        await setDoc(
          doc(db, 'chats', chatId),
          {
            id: chatId,
            type: 'direct',
            participants: [user.uid, story.authorId].sort(),
            updatedAt: serverTimestamp(),
          },
          { merge: true }
        );
        await firestoreService.sendMessage(chatId, user, `Replied to your story: ${trimmed}`);
      } catch {
        // DM mirror is best-effort if chat rules deny
      }
      await firestoreService.createNotification({
        targetUid: story.authorId,
        type: 'story_reply',
        fromUser: user,
        message: `replied to your story: "${trimmed.slice(0, 80)}"`,
        referenceId: story.id,
        targetRoute: `/messages`,
      }).catch(() => undefined);
    }
  },

  async getArchivedStories(uid: string): Promise<StoryItem[]> {
    if (!db || !isFirebaseConfigured || !uid) return [];
    const snap = await getDocs(
      query(collection(db, 'stories'), where('authorId', '==', uid), limit(80))
    );
    return snap.docs
      .map((d) => {
        const x = d.data();
        const createdAtMs = toMillis(x.createdAt);
        const expiresAtMs = toMillis(x.expiresAt) || createdAtMs + 24 * 60 * 60 * 1000;
        const viewers = Array.isArray(x.viewers) ? x.viewers.map(String) : [];
        const likedBy = Array.isArray(x.likedBy) ? x.likedBy.map(String) : [];
        return {
          id: d.id,
          authorId: String(x.authorId ?? uid),
          authorUsername: String(x.authorUsername ?? ''),
          authorAvatar: String(x.authorAvatar ?? ''),
          mediaUrl: String(x.mediaUrl ?? x.media_url ?? ''),
          mediaType: (x.mediaType ?? x.media_type) === 'video' ? ('video' as const) : ('image' as const),
          caption: String(x.caption ?? ''),
          viewers,
          likedBy,
          isArchived: Boolean(x.isArchived) || expiresAtMs <= Date.now(),
          createdAtMs,
          expiresAtMs,
          seenByMe: true,
        };
      })
      .filter((s) => Boolean(s.mediaUrl))
      .sort((a, b) => b.createdAtMs - a.createdAtMs);
  },

  async getHighlights(ownerUid: string): Promise<StoryHighlight[]> {
    if (!db || !isFirebaseConfigured || !ownerUid) return [];
    try {
      const snap = await getDocs(
        query(collection(db, 'storyHighlights'), where('ownerId', '==', ownerUid), limit(30))
      );
      return snap.docs
        .map((d) => {
          const x = d.data();
          return {
            id: d.id,
            ownerId: String(x.ownerId ?? ownerUid),
            title: String(x.title ?? 'Highlight'),
            coverUrl: String(x.coverUrl ?? ''),
            storyIds: Array.isArray(x.storyIds) ? x.storyIds.map(String) : [],
            orderIndex: Number(x.orderIndex ?? 0),
            createdAtMs: toMillis(x.createdAt),
          };
        })
        .sort((a, b) => a.orderIndex - b.orderIndex || b.createdAtMs - a.createdAtMs);
    } catch {
      return [];
    }
  },

  async createHighlight(params: {
    ownerId: string;
    title: string;
    coverUrl: string;
    storyIds: string[];
  }): Promise<StoryHighlight> {
    if (!db || !isFirebaseConfigured) throw new Error('Firebase is not configured.');
    const cleanTitle = params.title.trim();
    if (!cleanTitle) throw new Error('Highlight title is required.');
    const ref = doc(collection(db, 'storyHighlights'));
    const storyIds = Array.from(new Set(params.storyIds.filter(Boolean)));
    await setDoc(ref, {
      id: ref.id,
      ownerId: params.ownerId,
      title: cleanTitle,
      coverUrl: params.coverUrl,
      storyIds,
      orderIndex: 0,
      createdAt: serverTimestamp(),
      updatedAt: serverTimestamp(),
    });
    return {
      id: ref.id,
      ownerId: params.ownerId,
      title: cleanTitle,
      coverUrl: params.coverUrl,
      storyIds,
      orderIndex: 0,
      createdAtMs: Date.now(),
    };
  },

  async deleteHighlight(highlightId: string): Promise<void> {
    if (!db || !isFirebaseConfigured) throw new Error('Firebase is not configured.');
    await deleteDoc(doc(db, 'storyHighlights', highlightId));
  },

  async getStoriesByIds(storyIds: string[]): Promise<StoryItem[]> {
    if (!db || !isFirebaseConfigured || storyIds.length === 0) return [];
    const results: StoryItem[] = [];
    await Promise.all(
      storyIds.slice(0, 30).map(async (sid) => {
        try {
          const snap = await getDoc(doc(db!, 'stories', sid));
          if (!snap.exists()) return;
          const x = snap.data();
          const createdAtMs = toMillis(x.createdAt);
          const expiresAtMs = toMillis(x.expiresAt) || createdAtMs + 24 * 60 * 60 * 1000;
          results.push({
            id: snap.id,
            authorId: String(x.authorId ?? ''),
            authorUsername: String(x.authorUsername ?? ''),
            authorAvatar: String(x.authorAvatar ?? ''),
            mediaUrl: String(x.mediaUrl ?? x.media_url ?? ''),
            mediaType: (x.mediaType ?? x.media_type) === 'video' ? 'video' : 'image',
            caption: String(x.caption ?? ''),
            viewers: Array.isArray(x.viewers) ? x.viewers.map(String) : [],
            likedBy: Array.isArray(x.likedBy) ? x.likedBy.map(String) : [],
            isArchived: Boolean(x.isArchived),
            createdAtMs,
            expiresAtMs,
            seenByMe: true,
          });
        } catch {
          // ignore inaccessible story
        }
      })
    );
    return results.sort((a, b) => a.createdAtMs - b.createdAtMs);
  },

  async getActiveStoriesByUser(authorUid: string, currentUid = ''): Promise<StoryItem[]> {
    if (!db || !isFirebaseConfigured || !authorUid) return [];
    try {
      const nowDate = new Date();
      const snap = await getDocs(
        query(
          collection(db, 'stories'),
          where('authorId', '==', authorUid),
          where('expiresAt', '>', nowDate),
          limit(20)
        )
      );
      return snap.docs
        .map((d) => {
          const x = d.data();
          const viewers: string[] = Array.isArray(x.viewers) ? (x.viewers as string[]) : [];
          return {
            id: d.id,
            authorId: String(x.authorId ?? ''),
            authorUsername: String(x.authorUsername ?? 'selector'),
            authorAvatar: String(x.authorAvatar ?? ''),
            mediaUrl: String(x.mediaUrl ?? x.media_url ?? ''),
            mediaType: ((x.mediaType ?? x.media_type) === 'video' ? 'video' : 'image') as 'image' | 'video',
            caption: x.caption ? String(x.caption) : undefined,
            viewers,
            createdAtMs: toMillis(x.createdAt),
            expiresAtMs: toMillis(x.expiresAt),
            seenByMe: currentUid ? viewers.includes(currentUid) : false,
          };
        })
        .filter((s) => s.mediaUrl)
        .sort((a, b) => a.createdAtMs - b.createdAtMs);
    } catch {
      return [];
    }
  },

  async createGroupConversation(params: {
    creator: DeckKnobUser;
    name: string;
    memberIds: string[];
    disappearingEnabled?: boolean;
  }): Promise<string> {
    if (!db || !isFirebaseConfigured) throw new Error('Firebase is not configured. Add VITE_FIREBASE_* keys to .env.');
    const participants = Array.from(new Set([params.creator.uid, ...params.memberIds.filter(Boolean)]));
    if (participants.length < 2) {
      throw new Error('Add at least one other member UID to create a group.');
    }
    const ref = doc(collection(db, 'chats'));
    await setDoc(ref, {
      id: ref.id,
      type: 'group',
      isGroup: true,
      name: params.name.trim().slice(0, 100),
      avatar: '',
      ownerId: params.creator.uid,
      participants,
      adminIds: [params.creator.uid],
      disappearingEnabled: Boolean(params.disappearingEnabled),
      lastMessage: `${params.creator.displayName || params.creator.username} created the group`,
      lastMessageAt: serverTimestamp(),
      updatedAt: serverTimestamp(),
      createdAt: serverTimestamp(),
    });
    return ref.id;
  },

  async updateUserProfile(uid: string, patch: Partial<DeckKnobUser>): Promise<void> {
    if (!db || !isFirebaseConfigured) throw new Error('Firebase is not configured. Add VITE_FIREBASE_* keys to .env.');
    await setDoc(
      doc(db, 'users', uid),
      {
        uid,
        ...patch,
        updatedAt: serverTimestamp(),
      },
      { merge: true }
    );
  },

  async markNotificationRead(notificationId: string): Promise<void> {
    if (!db || !isFirebaseConfigured || !notificationId) return;
    await updateDoc(doc(db, 'notifications', notificationId), { read: true, is_read: true });
  },

  async markAllNotificationsRead(uid: string): Promise<void> {
    if (!db || !isFirebaseConfigured || !uid) return;
    const snap = await getDocs(
      query(collection(db, 'notifications'), where('targetUid', '==', uid), limit(60))
    );
    const batch = snap.docs
      .filter((d) => !Boolean(d.data().read ?? d.data().is_read))
      .map((d) => updateDoc(doc(db!, 'notifications', d.id), { read: true, is_read: true }));
    await Promise.all(batch);
  },

  async createNotification(params: {
    targetUid: string;
    type: NotificationItem['type'];
    fromUser: DeckKnobUser;
    message: string;
    referenceId?: string;
    targetRoute?: string;
  }): Promise<void> {
    if (!db || !isFirebaseConfigured || !params.targetUid || params.targetUid === params.fromUser.uid) return;
    await addDoc(collection(db, 'notifications'), {
      targetUid: params.targetUid,
      type: params.type,
      notification_type: params.type,
      fromUid: params.fromUser.uid,
      fromUsername: params.fromUser.username,
      fromName: params.fromUser.displayName || params.fromUser.username,
      senderUsername: params.fromUser.username,
      fromAvatar: params.fromUser.avatar || '',
      message: params.message,
      referenceId: params.referenceId ?? '',
      targetRoute: params.targetRoute ?? `/profile/${params.fromUser.uid}`,
      read: false,
      is_read: false,
      createdAt: serverTimestamp(),
      created_at: serverTimestamp(),
    });
  },

  async acceptFollowRequest(currentUser: DeckKnobUser, requesterUid: string, notificationId: string): Promise<void> {
    if (!db || !isFirebaseConfigured || !currentUser.uid || !requesterUid) return;
    await Promise.all([
      setDoc(doc(db, 'following', requesterUid, 'userFollowing', currentUser.uid), {
        uid: currentUser.uid,
        createdAt: serverTimestamp(),
      }),
      setDoc(doc(db, 'followers', currentUser.uid, 'userFollowers', requesterUid), {
        uid: requesterUid,
        createdAt: serverTimestamp(),
      }),
      updateDoc(doc(db, 'notifications', notificationId), {
        type: 'follow',
        notification_type: 'follow',
        message: 'started following you.',
        read: true,
        is_read: true,
      }),
    ]);
    await firestoreService.createNotification({
      targetUid: requesterUid,
      type: 'follow_accepted',
      fromUser: currentUser,
      message: 'accepted your follow request.',
      targetRoute: `/profile/${currentUser.uid}`,
    }).catch(() => undefined);
  },

  async rejectFollowRequest(notificationId: string): Promise<void> {
    if (!db || !isFirebaseConfigured || !notificationId) return;
    await deleteDoc(doc(db, 'notifications', notificationId));
  },

  subscribeUserPosts(uid: string, onData: (posts: PostItem[]) => void): () => void {
    if (!db || !isFirebaseConfigured || !uid) {
      onData([]);
      return () => undefined;
    }
    const q = query(collection(db, 'posts'), where('authorId', '==', uid), limit(60));
    return onSnapshot(
      q,
      (snap) => {
        onData(
          snap.docs
            .map((d) => {
              const x = d.data();
              const caption = String(x.caption ?? '');
              return {
                id: d.id,
                authorId: String(x.authorId ?? ''),
                authorUsername: String(x.authorUsername ?? 'selector'),
                authorAvatar: String(x.authorAvatar ?? ''),
                authorRole: (x.authorRole as PostItem['authorRole']) ?? 'dj',
                genre: String(x.genre ?? 'all'),
                mediaUrl: String(x.mediaUrl ?? x.media_url ?? ''),
                mediaType: ((x.mediaType ?? x.media_type) === 'video' ? 'video' : 'image') as 'image' | 'video',
                caption,
                likesCount: Number(x.likes_count ?? x.likesCount ?? 0),
                commentsCount: Number(x.comments_count ?? x.commentsCount ?? 0),
                hashtags: Array.isArray(x.hashtags) ? x.hashtags : extractHashtags(caption),
                mentionedUsernames: Array.isArray(x.mentionedUsernames) ? x.mentionedUsernames : extractMentions(caption),
                createdAtMs: toMillis(x.createdAt),
              };
            })
            .sort((a, b) => b.createdAtMs - a.createdAtMs)
        );
      },
      () => onData([])
    );
  },

  subscribeUserKlyps(uid: string, onData: (klyps: KlypItem[]) => void): () => void {
    if (!db || !isFirebaseConfigured || !uid) {
      onData([]);
      return () => undefined;
    }
    const q = query(collection(db, 'reels'), where('authorId', '==', uid), limit(40));
    return onSnapshot(
      q,
      (snap) => {
        onData(
          snap.docs
            .map((d) => {
              const x = d.data();
              return {
                id: d.id,
                authorId: String(x.authorId ?? ''),
                authorUsername: String(x.authorUsername ?? 'dj'),
                authorAvatar: String(x.authorAvatar ?? ''),
                videoUrl: String(x.videoUrl ?? x.mediaUrl ?? ''),
                thumbnailUrl: x.thumbnailUrl ? String(x.thumbnailUrl) : undefined,
                caption: String(x.caption ?? ''),
                genre: String(x.genre ?? 'techno'),
                likesCount: Number(x.likes_count ?? x.likesCount ?? 0),
                commentsCount: Number(x.comments_count ?? x.commentsCount ?? 0),
                sharesCount: Number(x.shares_count ?? x.sharesCount ?? 0),
                createdAtMs: toMillis(x.createdAt),
              };
            })
            .sort((a, b) => b.createdAtMs - a.createdAtMs)
        );
      },
      () => onData([])
    );
  },

  subscribeUserProfile(uid: string, onData: (profile: Partial<DeckKnobUser> | null) => void): () => void {
    if (!db || !isFirebaseConfigured || !uid) {
      onData(null);
      return () => undefined;
    }
    return onSnapshot(
      doc(db, 'users', uid),
      (snap) => {
        if (!snap.exists()) {
          onData(null);
          return;
        }
        const x = snap.data();
        const followersRaw = x.followersCount ?? x.followers_count ?? (Array.isArray(x.followers) ? x.followers.length : undefined);
        const followingRaw = x.followingCount ?? x.following_count ?? (Array.isArray(x.following) ? x.following.length : undefined);
        const postsRaw = x.postsCount ?? x.posts_count;
        onData({
          username: x.username ? String(x.username) : undefined,
          displayName: x.displayName || x.fullName || x.name ? String(x.displayName || x.fullName || x.name) : undefined,
          avatar:
            x.profilePic || x.profile_pic || x.avatar || x.photoURL || x.profileImage
              ? String(x.profilePic || x.profile_pic || x.avatar || x.photoURL || x.profileImage)
              : undefined,
          bio: typeof x.bio === 'string' ? x.bio : undefined,
          city: x.city ? String(x.city) : undefined,
          coverImage: x.coverPhoto || x.coverImage || x.cover_photo ? String(x.coverPhoto || x.coverImage || x.cover_photo) : undefined,
          socialLinks: x.socialLinks && typeof x.socialLinks === 'object' ? (x.socialLinks as Record<string, string>) : undefined,
          role: x.role ? (String(x.role) as DeckKnobUser['role']) : undefined,
          genres: Array.isArray(x.genres) && x.genres.length > 0 ? x.genres : x.genre ? [String(x.genre)] : undefined,
          followersCount: typeof followersRaw === 'number' ? followersRaw : undefined,
          followingCount: typeof followingRaw === 'number' ? followingRaw : undefined,
          postsCount: typeof postsRaw === 'number' ? postsRaw : undefined,
          isPrivate:
            typeof x.isPrivate === 'boolean'
              ? x.isPrivate
              : typeof x.is_private === 'boolean'
              ? x.is_private
              : undefined,
          isVerified: typeof x.isVerified === 'boolean' ? x.isVerified : undefined,
        });
      },
      () => onData(null)
    );
  },

  // ── Klyps / Reels (shared `reels` collection matching Android ReelRepository & firestore.rules) ──
  subscribeKlyps(onData: (items: KlypItem[]) => void): () => void {
    if (!db || !isFirebaseConfigured) {
      onData([]);
      return () => undefined;
    }
    const q = query(collection(db, 'reels'), orderBy('createdAt', 'desc'), limit(25));
    return onSnapshot(
      q,
      (snap) => {
        onData(
          snap.docs.map((d) => {
            const x = d.data();
            return {
              id: d.id,
              authorId: String(x.authorId ?? ''),
              authorUsername: String(x.authorUsername ?? 'dj'),
              authorAvatar: String(x.authorAvatar ?? ''),
              videoUrl: String(x.videoUrl ?? x.mediaUrl ?? ''),
              thumbnailUrl: x.thumbnailUrl ? String(x.thumbnailUrl) : undefined,
              caption: String(x.caption ?? ''),
              genre: String(x.genre ?? 'techno'),
              likesCount: Number(x.likes_count ?? x.likesCount ?? 0),
              commentsCount: Number(x.comments_count ?? x.commentsCount ?? 0),
              sharesCount: Number(x.shares_count ?? x.sharesCount ?? 0),
              createdAtMs: toMillis(x.createdAt),
            };
          })
        );
      },
      () => onData([])
    );
  },

  async toggleReelLike(reelId: string, uid: string, liked: boolean): Promise<void> {
    if (!db || !isFirebaseConfigured || !uid) return;
    const likeRef = doc(db, 'likes', `${reelId}_${uid}`);
    const reelRef = doc(db, 'reels', reelId);
    if (liked) {
      await setDoc(likeRef, {
        targetId: reelId,
        targetType: 'reel',
        userId: uid,
        createdAt: serverTimestamp(),
      });
      await updateDoc(reelRef, { likes_count: increment(1), updatedAt: serverTimestamp() });
    } else {
      await deleteDoc(likeRef);
      await updateDoc(reelRef, { likes_count: increment(-1), updatedAt: serverTimestamp() });
    }
  },

  async togglePostSave(postId: string, uid: string, saved: boolean): Promise<void> {
    if (!db || !isFirebaseConfigured || !uid) return;
    const saveRef = doc(db, 'savedPosts', `${postId}_${uid}`);
    if (saved) {
      await setDoc(saveRef, {
        postId,
        targetType: 'post',
        userId: uid,
        createdAt: serverTimestamp(),
      });
    } else {
      await deleteDoc(saveRef);
    }
  },

  subscribeSavedIds(uid: string, onData: (ids: Set<string>) => void): () => void {
    if (!db || !isFirebaseConfigured || !uid) {
      onData(new Set());
      return () => undefined;
    }
    const q = query(collection(db, 'savedPosts'), where('userId', '==', uid), limit(100));
    return onSnapshot(
      q,
      (snap) => {
        const ids = new Set<string>();
        snap.docs.forEach((d) => {
          const pid = d.data().postId;
          if (pid) ids.add(String(pid));
        });
        onData(ids);
      },
      () => onData(new Set())
    );
  },

  async loadSavedVault(uid: string): Promise<{ posts: PostItem[]; klyps: KlypItem[] }> {
    if (!db || !isFirebaseConfigured || !uid) return { posts: [], klyps: [] };
    const snap = await getDocs(query(collection(db, 'savedPosts'), where('userId', '==', uid), limit(60)));
    const ids = snap.docs
      .map((d) => String(d.data().postId ?? ''))
      .filter(Boolean);
    const posts: PostItem[] = [];
    const klyps: KlypItem[] = [];
    for (const id of ids) {
      try {
        const pSnap = await getDoc(doc(db, 'posts', id));
        if (pSnap.exists()) {
          const x = pSnap.data();
          const caption = String(x.caption ?? '');
          posts.push({
            id: pSnap.id,
            authorId: String(x.authorId ?? ''),
            authorUsername: String(x.authorUsername ?? 'selector'),
            authorAvatar: String(x.authorAvatar ?? ''),
            authorRole: (x.authorRole as PostItem['authorRole']) ?? 'dj',
            genre: String(x.genre ?? 'all'),
            mediaUrl: String(x.mediaUrl ?? x.media_url ?? ''),
            mediaType: ((x.mediaType ?? x.media_type) === 'video' ? 'video' : 'image') as 'image' | 'video',
            caption,
            likesCount: Number(x.likes_count ?? x.likesCount ?? 0),
            commentsCount: Number(x.comments_count ?? x.commentsCount ?? 0),
            hashtags: Array.isArray(x.hashtags) ? x.hashtags : extractHashtags(caption),
            mentionedUsernames: Array.isArray(x.mentionedUsernames) ? x.mentionedUsernames : extractMentions(caption),
            savedByMe: true,
            createdAtMs: toMillis(x.createdAt),
          });
          continue;
        }
        const rSnap = await getDoc(doc(db, 'reels', id));
        if (rSnap.exists()) {
          const x = rSnap.data();
          klyps.push({
            id: rSnap.id,
            authorId: String(x.authorId ?? ''),
            authorUsername: String(x.authorUsername ?? 'dj'),
            authorAvatar: String(x.authorAvatar ?? ''),
            videoUrl: String(x.videoUrl ?? x.mediaUrl ?? ''),
            thumbnailUrl: x.thumbnailUrl ? String(x.thumbnailUrl) : undefined,
            caption: String(x.caption ?? ''),
            genre: String(x.genre ?? 'techno'),
            likesCount: Number(x.likes_count ?? x.likesCount ?? 0),
            commentsCount: Number(x.comments_count ?? x.commentsCount ?? 0),
            sharesCount: Number(x.shares_count ?? x.sharesCount ?? 0),
            createdAtMs: toMillis(x.createdAt),
          });
        }
      } catch {
        // skip deleted or inaccessible items
      }
    }
    return { posts, klyps };
  },

  async toggleReelSave(reelId: string, uid: string, saved: boolean): Promise<void> {
    if (!db || !isFirebaseConfigured || !uid) return;
    const saveRef = doc(db, 'savedPosts', `${reelId}_${uid}`);
    if (saved) {
      await setDoc(saveRef, {
        postId: reelId,
        targetType: 'reel',
        userId: uid,
        createdAt: serverTimestamp(),
      });
    } else {
      await deleteDoc(saveRef);
    }
  },

  async deleteReel(reelId: string): Promise<void> {
    if (!db || !isFirebaseConfigured) throw new Error('Firebase is not configured.');
    await deleteDoc(doc(db, 'reels', reelId));
  },

  async createReel(params: {
    user: DeckKnobUser;
    videoUrl: string;
    caption: string;
    genre: string;
  }): Promise<string> {
    if (!db || !isFirebaseConfigured) throw new Error('Firebase is not configured.');
    const ref = doc(collection(db, 'reels'));
    await setDoc(ref, {
      id: ref.id,
      authorId: params.user.uid,
      authorUsername: params.user.username,
      authorAvatar: params.user.avatar,
      videoUrl: params.videoUrl,
      mediaUrl: params.videoUrl,
      caption: params.caption.trim(),
      genre: params.genre.toLowerCase(),
      likes_count: 0,
      comments_count: 0,
      shares_count: 0,
      viewsCount: 0,
      createdAt: serverTimestamp(),
      updatedAt: serverTimestamp(),
    });
    return ref.id;
  },

  // ── Events (shared `events` collection matching Android EventRepository & firestore.rules) ──
  subscribeEvents(onData: (items: EventItem[]) => void): () => void {
    if (!db || !isFirebaseConfigured) {
      onData([]);
      return () => undefined;
    }
    const q = query(collection(db, 'events'), orderBy('createdAt', 'desc'), limit(50));
    return onSnapshot(
      q,
      (snap) => {
        onData(
          snap.docs
            .filter((d) => String(d.data().status ?? '') !== 'trashed')
            .map((d) => {
              const x = d.data();
              const attendees: string[] = Array.isArray(x.attendees) ? x.attendees : [];
              return {
                id: d.id,
                title: String(x.title ?? 'Event'),
                venue: String(x.venue ?? ''),
                city: String(x.city ?? ''),
                genre: String(x.genre ?? 'Techno'),
                description: String(x.description ?? ''),
                coverUrl: String(x.bannerImage ?? x.coverUrl ?? x.imageUrl ?? ''),
                startsAtMs: toMillis(x.startsAt ?? x.date ?? x.createdAt),
                endsAtMs: x.endsAt ? toMillis(x.endsAt) : undefined,
                attendeesCount: attendees.length > 0 ? attendees.length : Number(x.attendeesCount ?? 0),
                createdBy: String(x.authorId ?? x.createdBy ?? ''),
                lineup: Array.isArray(x.lineup) ? x.lineup : undefined,
              };
            })
        );
      },
      () => onData([])
    );
  },

  async createEvent(params: {
    user: DeckKnobUser;
    title: string;
    venue: string;
    city: string;
    genre: string;
    description: string;
    startsAt: Date;
    ticketUrl?: string;
  }): Promise<string> {
    if (!db || !isFirebaseConfigured) throw new Error('Firebase is not configured.');
    const ref = doc(collection(db, 'events'));
    await setDoc(ref, {
      id: ref.id,
      authorId: params.user.uid,
      authorUsername: params.user.username,
      title: params.title.trim(),
      venue: params.venue.trim(),
      city: params.city.trim(),
      genre: params.genre.trim(),
      description: params.description.trim(),
      ticketUrl: params.ticketUrl?.trim() ?? '',
      date: params.startsAt.toLocaleDateString('en-US', { month: 'short', day: 'numeric', year: 'numeric' }).toUpperCase(),
      startsAt: params.startsAt,
      attendees: [],
      status: 'active',
      createdAt: serverTimestamp(),
      updatedAt: serverTimestamp(),
    });
    return ref.id;
  },

  async updateEvent(eventId: string, patch: { title: string; venue: string; city: string; genre: string; description: string }): Promise<void> {
    if (!db || !isFirebaseConfigured) throw new Error('Firebase is not configured.');
    await updateDoc(doc(db, 'events', eventId), {
      ...patch,
      updatedAt: serverTimestamp(),
    });
  },

  async deleteEvent(eventId: string): Promise<void> {
    if (!db || !isFirebaseConfigured) throw new Error('Firebase is not configured.');
    await deleteDoc(doc(db, 'events', eventId));
  },

  async toggleEventRsvp(eventId: string, uid: string, attending: boolean): Promise<void> {
    if (!db || !isFirebaseConfigured) return;
    // Matches firestore.rules: non-owner RSVP updates only touch `attendees` and `updatedAt`
    await updateDoc(doc(db, 'events', eventId), {
      attendees: attending ? arrayUnion(uid) : arrayRemove(uid),
      updatedAt: serverTimestamp(),
    });
  },

  // ── Chats & Messages (shared `chats` collection matching Android & firestore.rules) ──
  subscribeConversations(uid: string, onData: (items: ChatConversation[]) => void): () => void {
    if (!db || !isFirebaseConfigured || !uid) {
      onData([]);
      return () => undefined;
    }
    const q = query(collection(db, 'chats'), where('participants', 'array-contains', uid), limit(40));
    return onSnapshot(
      q,
      (snap) => {
        onData(
          snap.docs
            .map((d) => {
              const x = d.data();
              const isGroup = x.type === 'group' || Boolean(x.isGroup);
              return {
                id: d.id,
                isGroup,
                name: String(x.name ?? x.title ?? (isGroup ? 'Group' : 'Direct Chat')),
                avatar: String(x.avatar ?? x.imageUrl ?? ''),
                participantIds: Array.isArray(x.participants) ? x.participants : [],
                lastMessage: String(x.lastMessage ?? ''),
                lastMessageAtMs: toMillis(x.lastMessageAt ?? x.updatedAt),
                unreadCount: Number(x.unreadCounts?.[uid] ?? 0),
                disappearingEnabled: Boolean(x.disappearingEnabled),
              };
            })
            .sort((a, b) => b.lastMessageAtMs - a.lastMessageAtMs)
        );
      },
      () => onData([])
    );
  },

  subscribeMessages(conversationId: string, onData: (items: ChatMessage[]) => void): () => void {
    if (!db || !isFirebaseConfigured) {
      onData([]);
      return () => undefined;
    }
    const q = query(
      collection(db, 'chats', conversationId, 'messages'),
      orderBy('createdAt', 'asc'),
      limit(100)
    );
    return onSnapshot(
      q,
      (snap) => {
        onData(
          snap.docs.map((d) => {
            const x = d.data();
            return {
              id: d.id,
              conversationId,
              senderId: String(x.senderId ?? ''),
              senderName: String(x.senderName ?? 'User'),
              senderAvatar: String(x.senderAvatar ?? x.senderProfilePic ?? x.sender_avatar ?? ''),
              text: String(x.text ?? ''),
              mediaUrl: x.mediaUrl ? String(x.mediaUrl) : undefined,
              mediaType: x.mediaType ?? x.messageType,
              createdAtMs: toMillis(x.createdAt),
              readBy: Array.isArray(x.readBy) ? x.readBy : [],
            };
          })
        );
      },
      () => onData([])
    );
  },

  async sendMessage(conversationId: string, user: DeckKnobUser, text: string): Promise<void> {
    if (!db || !isFirebaseConfigured) throw new Error('Firebase is not configured.');
    await addDoc(collection(db, 'chats', conversationId, 'messages'), {
      senderId: user.uid,
      senderName: user.displayName || user.username,
      senderAvatar: user.avatar,
      text: text.trim(),
      messageType: 'text',
      readBy: [user.uid],
      createdAt: serverTimestamp(),
    });
    await updateDoc(doc(db, 'chats', conversationId), {
      lastMessage: text.trim(),
      lastMessageAt: serverTimestamp(),
      updatedAt: serverTimestamp(),
    });
  },

  async sendGifMessage(conversationId: string, user: DeckKnobUser, gifUrl: string): Promise<void> {
    if (!db || !isFirebaseConfigured) throw new Error('Firebase is not configured.');
    const cleanUrl = gifUrl.trim();
    if (!cleanUrl.startsWith('https://')) throw new Error('Only HTTPS GIF URLs are supported.');
    await addDoc(collection(db, 'chats', conversationId, 'messages'), {
      senderId: user.uid,
      senderName: user.displayName || user.username,
      senderAvatar: user.avatar,
      text: '',
      messageType: 'gif',
      mediaType: 'gif',
      mediaUrl: cleanUrl,
      thumbnailUrl: cleanUrl,
      mimeType: 'image/gif',
      readBy: [user.uid],
      createdAt: serverTimestamp(),
    });
    await updateDoc(doc(db, 'chats', conversationId), {
      lastMessage: 'GIF',
      lastMessageAt: serverTimestamp(),
      updatedAt: serverTimestamp(),
    });
  },

  // ── Notifications (matches Android & firestore.rules: targetUid / recipientId) ──
  subscribeNotifications(uid: string, onData: (items: NotificationItem[]) => void): () => void {
    if (!db || !isFirebaseConfigured || !uid) {
      onData([]);
      return () => undefined;
    }
    const q = query(collection(db, 'notifications'), where('targetUid', '==', uid), limit(60));
    return onSnapshot(
      q,
      (snap) => {
        onData(
          snap.docs
            .map((d) => {
              const x = d.data();
              const rawType = String(x.type ?? x.notification_type ?? 'system').toLowerCase();
              const type: NotificationItem['type'] =
                rawType === 'story_like' ||
                rawType === 'story_reply' ||
                rawType === 'follow_request' ||
                rawType === 'follow_accepted' ||
                rawType === 'like' ||
                rawType === 'comment' ||
                rawType === 'follow' ||
                rawType === 'mention' ||
                rawType === 'message' ||
                rawType === 'event'
                  ? rawType
                  : 'system';
              const fromUid = String(x.fromUid ?? '');
              return {
                id: d.id,
                type,
                fromUid: fromUid || undefined,
                actorName: String(x.fromName ?? x.fromUsername ?? x.senderUsername ?? x.actorName ?? 'DECKKNOB'),
                actorAvatar: String(x.fromAvatar ?? ''),
                message: String(x.message ?? x.body ?? ''),
                referenceId: String(x.referenceId ?? '') || undefined,
                targetRoute: String(x.targetRoute ?? (fromUid ? `/profile/${fromUid}` : '/')),
                read: Boolean(x.read ?? x.is_read ?? false),
                createdAtMs: toMillis(x.createdAt ?? x.created_at),
              };
            })
            .sort((a, b) => b.createdAtMs - a.createdAtMs)
        );
      },
      () => onData([])
    );
  },

  async getUsersByIds(uids: string[]): Promise<Record<string, { uid: string; username: string; displayName: string; avatar: string; isPrivate: boolean }>> {
    const out: Record<string, { uid: string; username: string; displayName: string; avatar: string; isPrivate: boolean }> = {};
    if (!db || !isFirebaseConfigured) return out;
    const unique = Array.from(new Set(uids.filter(Boolean)));
    await Promise.all(
      unique.map(async (uid) => {
        try {
          const snap = await getDoc(doc(db!, 'users', uid));
          if (!snap.exists()) return;
          const x = snap.data();
          out[uid] = {
            uid,
            username: String(x.username ?? 'user'),
            displayName: String(x.displayName ?? x.fullName ?? x.name ?? x.username ?? 'User'),
            avatar: String(x.profilePic ?? x.profile_pic ?? x.avatar ?? x.photoURL ?? x.profileImage ?? ''),
            isPrivate: Boolean(x.isPrivate ?? x.is_private ?? false),
          };
        } catch {
          // ignore inaccessible profile
        }
      })
    );
    return out;
  },

  async searchUsers(term: string, maxUsers = 50): Promise<DeckKnobUser[]> {
    if (!db || !isFirebaseConfigured) return [];
    const snap = await getDocs(query(collection(db, 'users'), limit(maxUsers)));
    const lower = term.trim().replace(/^@+/, '').toLowerCase();
    const mapped = snap.docs.map((d) => {
      const x = d.data();
      return {
        uid: d.id,
        email: null,
        username: String(x.username ?? 'user'),
        displayName: String(x.displayName ?? x.fullName ?? x.name ?? x.username ?? 'User'),
        avatar: String(x.profilePic ?? x.profile_pic ?? x.avatar ?? x.photoURL ?? x.profileImage ?? ''),
        bio: String(x.bio ?? ''),
        city: x.city ? String(x.city) : undefined,
        role: (x.role as DeckKnobUser['role']) ?? 'dj',
        genres: Array.isArray(x.genres) && x.genres.length > 0 ? x.genres : x.genre ? [String(x.genre)] : [],
        followersCount: Number(x.followersCount ?? 0),
        followingCount: Number(x.followingCount ?? 0),
        postsCount: Number(x.postsCount ?? 0),
        socialLinks: (x.socialLinks as Record<string, string>) ?? {},
        isPrivate: Boolean(x.isPrivate ?? x.is_private ?? false),
      };
    });
    if (!lower) return mapped;
    return mapped.filter(
      (u) =>
        u.username.toLowerCase().includes(lower) ||
        u.displayName.toLowerCase().includes(lower) ||
        (u.city ?? '').toLowerCase().includes(lower) ||
        u.genres.some((g) => g.toLowerCase().includes(lower))
    );
  },
};
