import { ChevronLeft, ChevronRight, Eye, Heart, Loader2, Send, Trash2, X } from 'lucide-react';
import { useEffect, useRef, useState } from 'react';
import { useNavigate } from 'react-router-dom';
import type { DeckKnobUser, StoryItem } from '../models/types';
import { firestoreService } from '../services/firestoreService';
import { formatRelativeTime } from '../utilities/format';

interface StoryViewerModalProps {
  stories: StoryItem[];
  initialIndex: number;
  currentUser?: DeckKnobUser | null;
  onClose: () => void;
  onViewed: (story: StoryItem) => void;
  onDeleted?: (storyId: string) => void;
}

interface ViewerEntry {
  uid: string;
  username: string;
  displayName: string;
  avatar: string;
  liked: boolean;
  reactionEmoji: string;
  viewedAtMs: number;
}

export function StoryViewerModal({
  stories,
  initialIndex,
  currentUser,
  onClose,
  onViewed,
  onDeleted,
}: StoryViewerModalProps) {
  const [index, setIndex] = useState(initialIndex);
  const [progress, setProgress] = useState(0);
  const [paused, setPaused] = useState(false);
  const [showViewers, setShowViewers] = useState(false);
  const [viewers, setViewers] = useState<ViewerEntry[]>([]);
  const [loadingViewers, setLoadingViewers] = useState(false);
  const [deleting, setDeleting] = useState(false);
  const [liked, setLiked] = useState(false);
  const [replyText, setReplyText] = useState('');
  const [sendingReply, setSendingReply] = useState(false);
  const [replySent, setReplySent] = useState(false);
  const [replyFocused, setReplyFocused] = useState(false);
  const touchStartX = useRef<number | null>(null);
  const navigate = useNavigate();
  const story = stories[index];
  const isOwner = Boolean(currentUser?.uid && story?.authorId === currentUser.uid);

  useEffect(() => {
    if (!story) {
      onClose();
      return;
    }
    onViewed(story);
    setProgress(0);
    setShowViewers(false);
    setViewers([]);
    setLiked(Boolean(currentUser?.uid && story.likedBy?.includes(currentUser.uid)));
    setReplyText('');
    setReplySent(false);
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [story?.id]);

  // Real-time viewers subscription for story owner
  useEffect(() => {
    if (!story || !isOwner) return;
    setLoadingViewers(true);
    const unsub = firestoreService.subscribeStoryViewers(
      story.id,
      story.authorId,
      story.viewers,
      (list) => {
        setViewers(list);
        setLoadingViewers(false);
      }
    );
    return () => unsub();
  }, [story?.id, story?.authorId, isOwner, story?.viewers]);

  useEffect(() => {
    if (!story || paused || showViewers || replyFocused) return;
    const timer = window.setInterval(() => {
      setProgress((prev) => {
        if (prev >= 100) {
          if (index < stories.length - 1) setIndex((i) => i + 1);
          else onClose();
          return 0;
        }
        return prev + 2;
      });
    }, 100);
    return () => window.clearInterval(timer);
  }, [index, paused, showViewers, replyFocused, stories.length, story, onClose]);

  useEffect(() => {
    const onKey = (e: KeyboardEvent) => {
      if (e.key === 'Escape') {
        if (showViewers) setShowViewers(false);
        else onClose();
      }
      if (!showViewers && e.key === 'ArrowRight' && index < stories.length - 1) setIndex((i) => i + 1);
      if (!showViewers && e.key === 'ArrowLeft' && index > 0) setIndex((i) => i - 1);
    };
    window.addEventListener('keydown', onKey);
    return () => window.removeEventListener('keydown', onKey);
  }, [index, showViewers, stories.length, onClose]);

  if (!story) return null;

  const handleDelete = async () => {
    if (!isOwner || deleting) return;
    setDeleting(true);
    try {
      await firestoreService.deleteStory(story.id);
      onDeleted?.(story.id);
      onClose();
    } finally {
      setDeleting(false);
    }
  };

  const viewCount = Math.max(
    viewers.length,
    story.viewers.filter((uid) => uid !== story.authorId).length
  );

  return (
    <div
      role="dialog"
      aria-modal="true"
      aria-label="Story viewer"
      className="fixed inset-0 z-50 flex items-center justify-center bg-[#08090D]/95 pt-safe pb-safe"
      style={{
        backgroundImage:
          'radial-gradient(50% 45% at 15% 20%, rgba(139,16,37,0.22) 0%, transparent 70%),' +
          'radial-gradient(50% 45% at 85% 80%, rgba(8,118,83,0.22) 0%, transparent 70%)',
      }}
      onClick={(e) => {
        if (e.target === e.currentTarget) {
          if (showViewers) setShowViewers(false);
          else onClose();
        }
      }}
      onTouchStart={(e) => {
        if (showViewers) return;
        touchStartX.current = e.touches[0].clientX;
        setPaused(true);
      }}
      onTouchEnd={(e) => {
        if (showViewers) return;
        setPaused(false);
        if (touchStartX.current === null) return;
        const delta = e.changedTouches[0].clientX - touchStartX.current;
        if (delta < -50 && index < stories.length - 1) setIndex((i) => i + 1);
        if (delta > 50 && index > 0) setIndex((i) => i - 1);
        touchStartX.current = null;
      }}
    >
      <div
        className="relative h-full w-full max-w-md overflow-hidden bg-[#08090D] shadow-[0_24px_64px_rgba(0,0,0,0.85)] sm:h-[88dvh] sm:rounded-3xl sm:border sm:border-[#D8B46A]/35"
        onClick={(e) => e.stopPropagation()}
      >
        {/* Progress Bars */}
        <div className="absolute inset-x-3 top-3 z-20 flex gap-1">
          {stories.map((s, i) => (
            <div key={s.id} className="h-1 flex-1 overflow-hidden rounded-full bg-white/25">
              <div
                className="h-full bg-[#DFE104] transition-[width] duration-100"
                style={{ width: i < index ? '100%' : i === index ? `${progress}%` : '0%' }}
              />
            </div>
          ))}
        </div>

        {/* Header */}
        <div className="absolute inset-x-3 top-7 z-20 flex items-center justify-between">
          <button
            type="button"
            onClick={() => {
              onClose();
              navigate(`/profile/${story.authorId}`);
            }}
            className="flex items-center gap-2.5 text-left"
          >
            <div className="h-9 w-9 overflow-hidden rounded-full border border-[#DFE104] bg-[#1E1E26]">
              {story.authorAvatar ? (
                <img src={story.authorAvatar} alt={story.authorUsername} className="h-full w-full object-cover" />
              ) : (
                <div className="flex h-full w-full items-center justify-center text-xs font-bold text-[#DFE104]">
                  {story.authorUsername.slice(0, 2).toUpperCase()}
                </div>
              )}
            </div>
            <div>
              <p className="text-sm font-bold text-white drop-shadow">{story.authorUsername}</p>
              <p className="text-xs text-white/75">{formatRelativeTime(story.createdAtMs)}</p>
            </div>
          </button>
          <button
            type="button"
            onClick={onClose}
            aria-label="Close story"
            className="touch-target flex items-center justify-center rounded-full bg-black/50 text-white"
          >
            <X className="h-5 w-5" />
          </button>
        </div>

        {/* Media */}
        {story.mediaType === 'video' ? (
          <video
            src={story.mediaUrl}
            autoPlay
            playsInline
            muted
            className="h-full w-full object-cover"
          />
        ) : (
          <img src={story.mediaUrl} alt={story.caption || 'Story'} className="h-full w-full object-cover" />
        )}

        {/* Caption */}
        {story.caption && (
          <div
            className={`absolute inset-x-4 z-20 rounded-2xl bg-black/60 px-4 py-2.5 text-sm text-white backdrop-blur-md ${
              isOwner ? 'bottom-20' : 'bottom-8'
            }`}
          >
            {story.caption}
          </div>
        )}

        {/* Owner Bottom Bar: Overlapping Viewer Avatars + Count + Delete */}
        {isOwner && (
          <div className="absolute inset-x-4 bottom-4 z-20 flex items-center justify-between gap-2">
            <button
              type="button"
              onClick={() => setShowViewers(true)}
              className="inline-flex items-center gap-2 rounded-full border border-white/20 bg-black/75 px-3.5 py-2 text-xs font-bold text-white backdrop-blur-md hover:border-[#DFE104] hover:text-[#DFE104]"
            >
              {viewers.length > 0 ? (
                <div className="flex -space-x-2">
                  {viewers.slice(0, 3).map((v) =>
                    v.avatar ? (
                      <img
                        key={v.uid}
                        src={v.avatar}
                        alt={v.username}
                        className="h-5 w-5 rounded-full border border-[#0A0A0C] object-cover"
                      />
                    ) : (
                      <div
                        key={v.uid}
                        className="flex h-5 w-5 items-center justify-center rounded-full border border-[#0A0A0C] bg-[#1E1E26] text-[9px] font-bold text-[#DFE104]"
                      >
                        {(v.displayName || v.username).slice(0, 1).toUpperCase()}
                      </div>
                    )
                  )}
                </div>
              ) : (
                <Eye className="h-4 w-4 text-[#DFE104]" />
              )}
              <span>
                {viewCount} {viewCount === 1 ? 'View' : 'Views'}
              </span>
            </button>

            <button
              type="button"
              onClick={() => void handleDelete()}
              disabled={deleting}
              aria-label="Delete story"
              className="inline-flex items-center gap-1.5 rounded-full border border-red-500/40 bg-black/75 px-3.5 py-2 text-xs font-bold text-red-400 backdrop-blur-md hover:bg-red-500/20 disabled:opacity-50"
            >
              <Trash2 className="h-3.5 w-3.5" />
              Delete
            </button>
          </div>
        )}

        {/* Viewer Reply + Like Bar (non-owner) */}
        {!isOwner && currentUser && (
          <form
            onSubmit={async (e) => {
              e.preventDefault();
              if (!replyText.trim() || sendingReply) return;
              setSendingReply(true);
              try {
                await firestoreService.sendStoryReply(story, currentUser, replyText);
                setReplyText('');
                setReplySent(true);
                window.setTimeout(() => setReplySent(false), 1800);
              } catch {
                // ignore transient send error
              } finally {
                setSendingReply(false);
              }
            }}
            onClick={(e) => e.stopPropagation()}
            className="absolute inset-x-3 bottom-4 z-20 flex items-center gap-2"
          >
            <input
              type="text"
              value={replyText}
              onChange={(e) => setReplyText(e.target.value)}
              onFocus={() => setReplyFocused(true)}
              onBlur={() => setReplyFocused(false)}
              placeholder={replySent ? 'Reply sent!' : `Reply to @${story.authorUsername}...`}
              className="min-w-0 flex-1 rounded-full border border-white/25 bg-black/65 px-4 py-2.5 text-sm text-white placeholder-white/60 backdrop-blur-md focus:border-[#DFE104] focus:outline-none"
            />
            <button
              type="button"
              aria-label={liked ? 'Unlike story' : 'Like story'}
              onClick={async () => {
                const prev = liked;
                setLiked(!prev);
                try {
                  await firestoreService.toggleStoryLike(story.id, currentUser, prev, story.authorId);
                } catch {
                  setLiked(prev);
                }
              }}
              className="flex h-10 w-10 shrink-0 items-center justify-center rounded-full border border-white/25 bg-black/65 backdrop-blur-md"
            >
              <Heart className={`h-5 w-5 transition ${liked ? 'fill-rose-500 text-rose-500 scale-110' : 'text-white'}`} />
            </button>
            <button
              type="submit"
              disabled={!replyText.trim() || sendingReply}
              aria-label="Send reply"
              className="flex h-10 w-10 shrink-0 items-center justify-center rounded-full bg-[#DFE104] text-[#0A0A0C] disabled:opacity-40"
            >
              {sendingReply ? <Loader2 className="h-4 w-4 animate-spin" /> : <Send className="h-4 w-4" />}
            </button>
          </form>
        )}

        {/* Tap zones */}
        <button
          type="button"
          aria-label="Previous story"
          onClick={() => index > 0 && setIndex((i) => i - 1)}
          className="absolute inset-y-20 left-0 z-10 flex w-1/3 items-center justify-start px-2 text-white/0 hover:text-white/80"
        >
          <ChevronLeft className="h-7 w-7" />
        </button>
        <button
          type="button"
          aria-label="Next story"
          onClick={() => (index < stories.length - 1 ? setIndex((i) => i + 1) : onClose())}
          className="absolute inset-y-20 right-0 z-10 flex w-1/3 items-center justify-end px-2 text-white/0 hover:text-white/80"
        >
          <ChevronRight className="h-7 w-7" />
        </button>

        {/* Story Viewers Bottom Sheet */}
        {showViewers && (
          <div
            className="absolute inset-0 z-30 flex items-end bg-black/70"
            onClick={() => setShowViewers(false)}
          >
            <div
              onClick={(e) => e.stopPropagation()}
              className="flex max-h-[65%] w-full flex-col rounded-t-3xl border-t border-[#24242D] bg-[#141418] p-4"
            >
              <div className="mb-3 flex items-center justify-between">
                <div className="flex items-center gap-2">
                  <Eye className="h-4 w-4 text-[#DFE104]" />
                  <h3 className="text-sm font-extrabold text-[#F0F0F5]">
                    Seen by {viewCount}
                  </h3>
                </div>
                <button
                  type="button"
                  onClick={() => setShowViewers(false)}
                  aria-label="Close viewers"
                  className="rounded-full p-1 text-[#8E8E9F] hover:text-white"
                >
                  <X className="h-5 w-5" />
                </button>
              </div>

              <div className="flex-1 space-y-1.5 overflow-y-auto">
                {loadingViewers ? (
                  <div className="flex justify-center py-8">
                    <Loader2 className="h-5 w-5 animate-spin text-[#DFE104]" />
                  </div>
                ) : viewers.length === 0 ? (
                  <p className="py-8 text-center text-xs text-[#8E8E9F]">No views yet.</p>
                ) : (
                  viewers.map((v) => (
                    <button
                      key={v.uid}
                      type="button"
                      onClick={() => {
                        setShowViewers(false);
                        onClose();
                        navigate(`/profile/${v.uid}`);
                      }}
                      className="flex w-full items-center justify-between rounded-xl px-2.5 py-2 text-left hover:bg-[#1E1E26]"
                    >
                      <div className="flex min-w-0 items-center gap-2.5">
                        {v.avatar ? (
                          <img src={v.avatar} alt={v.username} className="h-9 w-9 shrink-0 rounded-full object-cover" />
                        ) : (
                          <div className="flex h-9 w-9 shrink-0 items-center justify-center rounded-full bg-[#1E1E26] text-xs font-bold text-[#DFE104]">
                            {(v.displayName || v.username).slice(0, 2).toUpperCase()}
                          </div>
                        )}
                        <div className="min-w-0">
                          <p className="truncate text-sm font-bold text-[#F0F0F5]">{v.displayName}</p>
                          <p className="truncate text-xs text-[#8E8E9F]">
                            @{v.username}
                            {v.viewedAtMs > 0 ? ` · ${formatRelativeTime(v.viewedAtMs)}` : ''}
                          </p>
                        </div>
                      </div>
                      <div className="flex shrink-0 items-center gap-2">
                        {v.reactionEmoji && <span className="text-base">{v.reactionEmoji}</span>}
                        {v.liked && <Heart className="h-4 w-4 fill-red-500 text-red-500" />}
                      </div>
                    </button>
                  ))
                )}
              </div>
            </div>
          </div>
        )}
      </div>
    </div>
  );
}
