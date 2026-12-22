import {
  Bookmark,
  ChevronDown,
  ChevronUp,
  Loader2,
  MessageCircle,
  MoreVertical,
  Pause,
  Play,
  Plus,
  Share2,
  Trash2,
  User,
  Volume2,
  VolumeX,
} from 'lucide-react';
import { useEffect, useRef, useState, type TouchEvent } from 'react';
import { Link } from 'react-router-dom';
import { CommentDrawer } from '../components/CommentDrawer';
import { CreateKlypModal } from '../components/CreateKlypModal';
import { FlameLikeButton } from '../components/FlameLikeButton';
import { useToast } from '../contexts/ToastContext';
import type { KlypItem } from '../models/types';
import { firestoreService } from '../services/firestoreService';
import { useAuthStore } from '../stores/authStore';

function renderCaptionWithHashtags(caption: string) {
  const parts = caption.split(/(#[a-zA-Z0-9_]+)/g);
  return parts.map((part, idx) =>
    part.startsWith('#') ? (
      <span key={`${part}-${idx}`} className="font-semibold text-[#DFE104]">
        {part}
      </span>
    ) : (
      <span key={idx}>{part}</span>
    )
  );
}

export function KlypsPage() {
  const user = useAuthStore((s) => s.user);
  const { showToast } = useToast();
  const [klyps, setKlyps] = useState<KlypItem[]>([]);
  const [loading, setLoading] = useState(true);
  const [activeIndex, setActiveIndex] = useState(0);
  const [muted, setMuted] = useState(true);
  const [paused, setPaused] = useState(false);
  const [videoError, setVideoError] = useState(false);
  const [likedIds, setLikedIds] = useState<Set<string>>(new Set());
  const [savedIds, setSavedIds] = useState<Set<string>>(new Set());
  const [commentKlypId, setCommentKlypId] = useState<string | null>(null);
  const [createKlypOpen, setCreateKlypOpen] = useState(false);
  const [failedAvatars, setFailedAvatars] = useState<Set<string>>(new Set());
  const [deletingId, setDeletingId] = useState<string | null>(null);
  const [menuOpen, setMenuOpen] = useState(false);

  const videoRef = useRef<HTMLVideoElement | null>(null);
  const touchStartY = useRef<number | null>(null);

  useEffect(() => {
    setLoading(true);
    const unsub = firestoreService.subscribeKlyps((items) => {
      setKlyps(items);
      setLoading(false);
      setActiveIndex((prev) => (items.length === 0 ? 0 : Math.min(prev, items.length - 1)));
    });
    const unsubSaved = user?.uid
      ? firestoreService.subscribeSavedIds(user.uid, setSavedIds)
      : () => undefined;
    return () => {
      unsub();
      unsubSaved();
    };
  }, [user?.uid]);

  useEffect(() => {
    setPaused(false);
    setVideoError(false);
  }, [activeIndex]);

  useEffect(() => {
    const onKey = (e: KeyboardEvent) => {
      if (commentKlypId) return;
      if (e.key === 'ArrowDown' && activeIndex < klyps.length - 1) setActiveIndex((i) => i + 1);
      if (e.key === 'ArrowUp' && activeIndex > 0) setActiveIndex((i) => i - 1);
      if (e.key.toLowerCase() === 'm') setMuted((m) => !m);
      if (e.key === ' ') {
        e.preventDefault();
        togglePlayPause();
      }
    };
    window.addEventListener('keydown', onKey);
    return () => window.removeEventListener('keydown', onKey);
  });

  const togglePlayPause = () => {
    const el = videoRef.current;
    if (!el) return;
    if (el.paused) {
      void el.play();
      setPaused(false);
    } else {
      el.pause();
      setPaused(true);
    }
  };

  const handleTouchStart = (e: TouchEvent<HTMLDivElement>) => {
    touchStartY.current = e.touches[0]?.clientY ?? null;
  };

  const handleTouchEnd = (e: TouchEvent<HTMLDivElement>) => {
    if (touchStartY.current === null) return;
    const endY = e.changedTouches[0]?.clientY ?? touchStartY.current;
    const delta = touchStartY.current - endY;
    touchStartY.current = null;
    if (Math.abs(delta) < 55) return;
    if (delta > 0 && activeIndex < klyps.length - 1) setActiveIndex((i) => i + 1);
    if (delta < 0 && activeIndex > 0) setActiveIndex((i) => i - 1);
  };

  const handleToggleLike = async (klyp: KlypItem) => {
    if (!user) {
      showToast('Sign in to like Klyps.', 'error');
      return;
    }
    const nextLiked = !likedIds.has(klyp.id);
    setLikedIds((prev) => {
      const copy = new Set(prev);
      if (nextLiked) copy.add(klyp.id);
      else copy.delete(klyp.id);
      return copy;
    });
    try {
      await firestoreService.toggleReelLike(klyp.id, user.uid, nextLiked);
    } catch {
      setLikedIds((prev) => {
        const copy = new Set(prev);
        if (nextLiked) copy.delete(klyp.id);
        else copy.add(klyp.id);
        return copy;
      });
      showToast('Could not update like. Please try again.', 'error');
    }
  };

  const handleToggleSave = async (klyp: KlypItem) => {
    if (!user) {
      showToast('Sign in to save Klyps.', 'error');
      return;
    }
    const nextSaved = !savedIds.has(klyp.id);
    setSavedIds((prev) => {
      const copy = new Set(prev);
      if (nextSaved) copy.add(klyp.id);
      else copy.delete(klyp.id);
      return copy;
    });
    try {
      await firestoreService.toggleReelSave(klyp.id, user.uid, nextSaved);
      showToast(nextSaved ? 'Saved to your collection.' : 'Removed from saved.', 'success');
    } catch {
      setSavedIds((prev) => {
        const copy = new Set(prev);
        if (nextSaved) copy.delete(klyp.id);
        else copy.add(klyp.id);
        return copy;
      });
      showToast('Could not update saved state.', 'error');
    }
  };

  const handleShare = async (klyp: KlypItem) => {
    const shareUrl = `${window.location.origin}/klyps?id=${encodeURIComponent(klyp.id)}`;
    if (navigator.share) {
      try {
        await navigator.share({
          title: `@${klyp.authorUsername} on DECKKNOB Klyps`,
          text: klyp.caption || 'Watch this Klyp on DECKKNOB',
          url: shareUrl,
        });
        return;
      } catch {
        // user cancelled or unsupported fallback
      }
    }
    try {
      await navigator.clipboard.writeText(shareUrl);
      showToast('Klyp link copied.', 'success');
    } catch {
      showToast('Unable to copy link.', 'error');
    }
  };

  const handleDelete = async (klyp: KlypItem) => {
    if (!user || klyp.authorId !== user.uid || deletingId) return;
    if (!window.confirm('Delete this Klyp permanently?')) return;
    setDeletingId(klyp.id);
    try {
      await firestoreService.deleteReel(klyp.id);
      showToast('Klyp deleted.', 'success');
    } catch {
      showToast('Could not delete Klyp.', 'error');
    } finally {
      setDeletingId(null);
    }
  };

  if (loading) {
    return (
      <div className="flex min-h-[70dvh] items-center justify-center p-6">
        <div className="flex items-center gap-2.5 text-sm text-[#8E8E9F]">
          <Loader2 className="h-5 w-5 animate-spin text-[#DFE104]" />
          Loading Klyps...
        </div>
      </div>
    );
  }

  const current = klyps[activeIndex];

  if (!current) {
    return (
      <div className="flex min-h-[70dvh] items-center justify-center p-6 text-center">
        <div className="max-w-sm rounded-2xl border border-[#24242D] bg-[#141418] p-6">
          <h2 className="text-lg font-bold text-[#DFE104]">Klyps</h2>
          <p className="mt-2 text-sm text-[#8E8E9F]">
            No Klyps yet. Short vertical videos from Android &amp; Web will stream here with inline playback.
          </p>
        </div>
      </div>
    );
  }

  const liked = likedIds.has(current.id);
  const saved = savedIds.has(current.id);
  const isOwner = Boolean(user && current.authorId === user.uid);
  const showAvatarImg = Boolean(current.authorAvatar) && !failedAvatars.has(current.id);

  return (
    <div className="mx-auto flex h-[calc(100dvh-132px)] max-w-md flex-col items-center justify-center p-2 md:h-[calc(100dvh-48px)] md:p-4">
      <div
        onTouchStart={handleTouchStart}
        onTouchEnd={handleTouchEnd}
        className="relative h-full w-full overflow-hidden rounded-3xl border border-[#24242D] bg-black shadow-2xl"
      >
        {!videoError ? (
          <video
            ref={videoRef}
            key={current.id}
            src={current.videoUrl}
            poster={current.thumbnailUrl}
            autoPlay
            loop
            muted={muted}
            playsInline
            preload="auto"
            onClick={togglePlayPause}
            onError={() => setVideoError(true)}
            className="h-full w-full cursor-pointer object-cover"
          />
        ) : (
          <div className="flex h-full w-full flex-col items-center justify-center gap-2 bg-[#141418] p-6 text-center">
            <p className="text-sm font-bold text-[#F0F0F5]">Video unavailable</p>
            <p className="text-xs text-[#8E8E9F]">This Klyp could not be loaded on this device.</p>
          </div>
        )}

        {/* Top Left Genre & Index */}
        <div className="pointer-events-none absolute left-3 top-4 z-10 flex items-center gap-2">
          <span className="rounded-full bg-black/55 px-2.5 py-1 text-[11px] font-bold uppercase tracking-wide text-[#DFE104] backdrop-blur">
            {current.genre || 'TECHNO'}
          </span>
          <span className="rounded-full bg-black/55 px-2.5 py-1 text-[11px] font-semibold text-white/85 backdrop-blur">
            {activeIndex + 1} / {klyps.length}
          </span>
        </div>

        {/* Center Pause Indicator */}
        {paused && !videoError && (
          <button
            type="button"
            onClick={togglePlayPause}
            aria-label="Resume Klyp"
            className="absolute inset-0 z-[5] flex items-center justify-center bg-black/20"
          >
            <span className="flex h-16 w-16 items-center justify-center rounded-full bg-black/65 text-[#DFE104] backdrop-blur">
              <Play className="ml-1 h-8 w-8" />
            </span>
          </button>
        )}

        {/* Right Actions */}
        <div className="absolute bottom-20 right-3 z-10 flex flex-col items-center gap-3">
          <button
            type="button"
            onClick={() => setMuted((m) => !m)}
            aria-label={muted ? 'Unmute' : 'Mute'}
            className="touch-target flex h-11 w-11 items-center justify-center rounded-full bg-black/55 text-white backdrop-blur"
          >
            {muted ? <VolumeX className="h-5 w-5" /> : <Volume2 className="h-5 w-5" />}
          </button>

          <button
            type="button"
            onClick={togglePlayPause}
            aria-label={paused ? 'Play' : 'Pause'}
            className="touch-target flex h-11 w-11 items-center justify-center rounded-full bg-black/55 text-white backdrop-blur"
          >
            {paused ? <Play className="h-5 w-5" /> : <Pause className="h-5 w-5" />}
          </button>

          <div className="flex items-center justify-center rounded-full bg-black/55 px-2.5 py-2 backdrop-blur">
            <FlameLikeButton
              liked={liked}
              count={current.likesCount}
              onToggle={() => void handleToggleLike(current)}
            />
          </div>

          <button
            type="button"
            onClick={() => setCommentKlypId(current.id)}
            aria-label="Comments"
            className="touch-target flex flex-col items-center justify-center rounded-full bg-black/55 px-2.5 py-2 text-white backdrop-blur"
          >
            <MessageCircle className="h-5 w-5" />
            <span className="text-[11px]">{current.commentsCount}</span>
          </button>

          <button
            type="button"
            onClick={() => void handleToggleSave(current)}
            aria-label={saved ? 'Unsave Klyp' : 'Save Klyp'}
            className={`touch-target flex h-11 w-11 items-center justify-center rounded-full bg-black/55 backdrop-blur ${
              saved ? 'text-[#DFE104]' : 'text-white'
            }`}
          >
            <Bookmark className={`h-5 w-5 ${saved ? 'fill-[#DFE104]' : ''}`} />
          </button>

          <button
            type="button"
            onClick={() => void handleShare(current)}
            aria-label="Share Klyp"
            className="touch-target flex h-11 w-11 items-center justify-center rounded-full bg-black/55 text-white backdrop-blur"
          >
            <Share2 className="h-5 w-5" />
          </button>

          <div className="relative">
            <button
              type="button"
              onClick={() => setMenuOpen((v) => !v)}
              aria-label="Klyp options"
              className="touch-target flex h-11 w-11 items-center justify-center rounded-full bg-black/55 text-white backdrop-blur"
            >
              <MoreVertical className="h-5 w-5" />
            </button>

            {menuOpen && (
              <div className="absolute bottom-12 right-0 z-30 w-44 rounded-xl border border-[#24242D] bg-[#0D0D10] p-1.5 shadow-2xl">
                <button
                  type="button"
                  onClick={() => {
                    setMenuOpen(false);
                    void handleShare(current);
                  }}
                  className="flex w-full items-center gap-2 rounded-lg px-3 py-2 text-xs font-semibold text-[#F0F0F5] hover:bg-[#1E1E26]"
                >
                  <Share2 className="h-3.5 w-3.5" />
                  Copy link
                </button>
                <Link
                  to={`/profile/${current.authorId}`}
                  onClick={() => setMenuOpen(false)}
                  className="flex w-full items-center gap-2 rounded-lg px-3 py-2 text-xs font-semibold text-[#F0F0F5] hover:bg-[#1E1E26]"
                >
                  <User className="h-3.5 w-3.5" />
                  View profile
                </Link>
                {isOwner && (
                  <button
                    type="button"
                    disabled={deletingId === current.id}
                    onClick={() => {
                      setMenuOpen(false);
                      void handleDelete(current);
                    }}
                    className="flex w-full items-center gap-2 rounded-lg px-3 py-2 text-xs font-semibold text-[#FF453A] hover:bg-[#2A1111] disabled:opacity-40"
                  >
                    <Trash2 className="h-3.5 w-3.5" />
                    Delete Klyp
                  </button>
                )}
              </div>
            )}
          </div>
        </div>

        {/* Navigation Arrows & Create Klyp (+) */}
        <div className="absolute right-3 top-4 z-10 flex flex-col gap-2">
          <button
            type="button"
            onClick={() => setCreateKlypOpen(true)}
            aria-label="Create Klyp"
            className="touch-target flex h-10 w-10 items-center justify-center rounded-full bg-[#DFE104] text-[#0A0A0C] shadow-lg"
          >
            <Plus className="h-5 w-5 stroke-[2.5]" />
          </button>
          <button
            type="button"
            disabled={activeIndex === 0}
            onClick={() => setActiveIndex((i) => Math.max(0, i - 1))}
            aria-label="Previous Klyp"
            className="touch-target flex h-10 w-10 items-center justify-center rounded-full bg-black/55 text-white disabled:opacity-30"
          >
            <ChevronUp className="h-5 w-5" />
          </button>
          <button
            type="button"
            disabled={activeIndex >= klyps.length - 1}
            onClick={() => setActiveIndex((i) => Math.min(klyps.length - 1, i + 1))}
            aria-label="Next Klyp"
            className="touch-target flex h-10 w-10 items-center justify-center rounded-full bg-black/55 text-white disabled:opacity-30"
          >
            <ChevronDown className="h-5 w-5" />
          </button>
        </div>

        {/* Caption Overlay */}
        <div className="absolute inset-x-0 bottom-0 bg-gradient-to-t from-black/90 via-black/45 to-transparent p-4 pr-20">
          <Link to={current.authorId ? `/profile/${current.authorId}` : '/profile'} className="inline-flex items-center gap-2 hover:opacity-90">
            {showAvatarImg ? (
              <img
                src={current.authorAvatar}
                alt={current.authorUsername}
                onError={() =>
                  setFailedAvatars((prev) => {
                    const copy = new Set(prev);
                    copy.add(current.id);
                    return copy;
                  })
                }
                className="h-8 w-8 rounded-full border border-[#DFE104]/60 object-cover"
              />
            ) : (
              <div className="flex h-8 w-8 items-center justify-center rounded-full border border-[#DFE104]/60 bg-[#1E1E26] text-xs font-bold text-[#DFE104]">
                {current.authorUsername.slice(0, 2).toUpperCase()}
              </div>
            )}
            <span className="text-sm font-bold text-white">@{current.authorUsername}</span>
          </Link>
          {current.caption && (
            <p className="mt-1.5 line-clamp-3 text-xs leading-relaxed text-white/90">
              {renderCaptionWithHashtags(current.caption)}
            </p>
          )}
        </div>
      </div>

      <CommentDrawer
        postId={commentKlypId}
        targetCollection="reels"
        onClose={() => setCommentKlypId(null)}
      />
      <CreateKlypModal open={createKlypOpen} onClose={() => setCreateKlypOpen(false)} />
    </div>
  );
}

export default KlypsPage;
