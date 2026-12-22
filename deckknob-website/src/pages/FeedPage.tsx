import {
  Bookmark,
  MessageCircle,
  MoreVertical,
  Plus,
  RefreshCw,
  Search,
  Share2,
  Trash2,
  User,
  X,
} from 'lucide-react';
import { useEffect, useState } from 'react';
import { useNavigate } from 'react-router-dom';
import { CommentDrawer } from '../components/CommentDrawer';
import { ChristmasHeroBanner, ChristmasSectionDivider } from '../components/ChristmasThemeOverlay';
import { CreatePostModal } from '../components/CreatePostModal';
import { FlameLikeButton } from '../components/FlameLikeButton';
import { FeedSkeleton } from '../components/LoadingSkeleton';
import { PullToRefresh } from '../components/PullToRefresh';
import { StoryEditorModal } from '../components/StoryEditorModal';
import { StoryViewerModal } from '../components/StoryViewerModal';
import { useToast } from '../contexts/ToastContext';
import { DECKKNOB_GENRES, type PostItem, type StoryItem } from '../models/types';
import { firestoreService } from '../services/firestoreService';
import { useAuthStore } from '../stores/authStore';
import { useUIStore } from '../stores/uiStore';
import { formatRelativeTime } from '../utilities/format';

function CaptionWithHashtags({
  caption,
  onHashtagClick,
}: {
  caption: string;
  onHashtagClick: (tag: string) => void;
}) {
  const parts = caption.split(/(#[a-zA-Z0-9_]+)/g);
  return (
    <>
      {parts.map((part, i) =>
        part.startsWith('#') ? (
          <button
            key={i}
            type="button"
            onClick={() => onHashtagClick(part.slice(1).toLowerCase())}
            className="font-semibold text-[#DFE104] hover:underline"
          >
            {part}
          </button>
        ) : (
          <span key={i}>{part}</span>
        )
      )}
    </>
  );
}

export function FeedPage() {
  const user = useAuthStore((s) => s.user);
  const selectedGenre = useUIStore((s) => s.selectedGenre);
  const setSelectedGenre = useUIStore((s) => s.setSelectedGenre);
  const { showToast } = useToast();
  const navigate = useNavigate();

  const [posts, setPosts] = useState<PostItem[]>([]);
  const [stories, setStories] = useState<StoryItem[]>([]);
  const [loading, setLoading] = useState(true);
  const [refreshKey, setRefreshKey] = useState(0);
  const [maxItems, setMaxItems] = useState(20);
  const [activeHashtag, setActiveHashtag] = useState<string | null>(null);
  const [likedIds, setLikedIds] = useState<Set<string>>(new Set());
  const [savedIds, setSavedIds] = useState<Set<string>>(new Set());
  const [commentPostId, setCommentPostId] = useState<string | null>(null);
  const [storyIndex, setStoryIndex] = useState<number | null>(null);
  const [storyEditorOpen, setStoryEditorOpen] = useState(false);
  const [postComposerOpen, setPostComposerOpen] = useState(false);
  const [menuPostId, setMenuPostId] = useState<string | null>(null);
  const [lightboxUrl, setLightboxUrl] = useState<string | null>(null);

  useEffect(() => {
    setLoading(true);
    const unsubPosts = firestoreService.subscribePosts(
      (items) => {
        setPosts(items);
        setLoading(false);
      },
      { genre: selectedGenre, maxItems }
    );
    const unsubStories = firestoreService.subscribeStories(user?.uid ?? '', setStories);
    const unsubSaved = user?.uid
      ? firestoreService.subscribeSavedIds(user.uid, setSavedIds)
      : () => undefined;
    return () => {
      unsubPosts();
      unsubStories();
      unsubSaved();
    };
  }, [selectedGenre, maxItems, user?.uid, refreshKey]);

  const visiblePosts = activeHashtag
    ? posts.filter(
        (p) =>
          p.hashtags.map((h) => h.toLowerCase()).includes(activeHashtag) ||
          p.caption.toLowerCase().includes(`#${activeHashtag}`)
      )
    : posts;

  const handleToggleLike = async (post: PostItem) => {
    const nextLiked = !likedIds.has(post.id);
    setLikedIds((prev) => {
      const copy = new Set(prev);
      if (nextLiked) copy.add(post.id);
      else copy.delete(post.id);
      return copy;
    });
    if (user) {
      await firestoreService.togglePostLike(post.id, user.uid, nextLiked).catch(() => {
        showToast('Could not sync like right now.', 'error');
      });
    }
  };

  const handleShare = async (post: PostItem) => {
    const url = `${window.location.origin}/?post=${post.id}`;
    try {
      if (navigator.share) {
        await navigator.share({ title: `DECKKNOB — @${post.authorUsername}`, text: post.caption, url });
      } else {
        await navigator.clipboard.writeText(url);
        showToast('Post link copied.', 'success');
      }
    } catch {
      // dismissed
    }
    setMenuPostId(null);
  };

  const handleDeletePost = async (post: PostItem) => {
    setMenuPostId(null);
    if (!user || post.authorId !== user.uid) {
      showToast('You can only delete your own posts.', 'error');
      return;
    }
    try {
      await firestoreService.deletePost(post.id);
      showToast('Post deleted.', 'success');
    } catch {
      showToast('Could not delete post.', 'error');
    }
  };

  return (
    <PullToRefresh
      onRefresh={async () => {
        setRefreshKey((k) => k + 1);
      }}
    >
      <div className="mx-auto max-w-2xl space-y-4 px-3 py-4 sm:px-4">
      {/* Desktop quick action header (mirrors Android Feed Header) */}
      <div className="hidden items-center justify-between md:flex">
        <h1 className="text-lg font-black tracking-widest text-[#F0F0F5]">
          DECK<span className="text-[#DFE104]">KNOB</span> FEED
        </h1>
        <div className="flex items-center gap-2">
          <button
            type="button"
            onClick={() => navigate('/explore')}
            aria-label="Search Users"
            className="touch-target flex items-center justify-center rounded-xl border border-[#24242D] bg-[#141418] text-[#8E8E9F] hover:text-[#DFE104]"
          >
            <Search className="h-4 w-4" />
          </button>
          <button
            type="button"
            onClick={() => setPostComposerOpen(true)}
            className="inline-flex items-center gap-1.5 rounded-xl bg-[#DFE104] px-3.5 py-2 text-xs font-black text-[#0A0A0C]"
          >
            <Plus className="h-4 w-4" />
            POST
          </button>
        </div>
      </div>

      {/* Cinematic Christmas DJ Festival Hero */}
      <ChristmasHeroBanner imageUrl="/assets/christmas-hero.jpg" />

      {/* Stories Strip (Android StoriesStrip parity) */}
      <section aria-label="Stories" className="no-scrollbar flex gap-3 overflow-x-auto pb-1">
        <button
          type="button"
          onClick={() => setStoryEditorOpen(true)}
          className="flex w-16 shrink-0 flex-col items-center gap-1.5"
        >
          <div className="relative flex h-16 w-16 items-center justify-center rounded-full border border-dashed border-[#D8B46A]/70 bg-[#141418]">
            <Plus className="h-6 w-6 text-[#DFE104]" />
          </div>
          <span className="truncate text-[11px] font-medium text-[#8E8E9F]">Your story</span>
        </button>

        {stories.map((story, idx) => (
          <button
            key={story.id}
            type="button"
            onClick={() => setStoryIndex(idx)}
            className="flex w-16 shrink-0 flex-col items-center gap-1.5"
          >
            <div
              className={`h-16 w-16 rounded-full p-[2.5px] ${
                story.seenByMe ? 'bg-[#24242D]' : 'dk-xmas-story-ring'
              }`}
            >
              <div className="h-full w-full overflow-hidden rounded-full border-2 border-[#0A0A0C] bg-[#1E1E26]">
                {story.authorAvatar ? (
                  <img src={story.authorAvatar} alt="" className="h-full w-full object-cover" />
                ) : (
                  <div className="flex h-full w-full items-center justify-center text-xs font-bold text-[#DFE104]">
                    {story.authorUsername.slice(0, 2).toUpperCase()}
                  </div>
                )}
              </div>
            </div>
            <span className="w-full truncate text-center text-[11px] text-[#F0F0F5]">
              {story.authorUsername}
            </span>
          </button>
        ))}
      </section>

      <ChristmasSectionDivider label="Winter Feed" />

      {/* Genre Tabs (Android uppercase GENRE_TABS parity) + Mobile + Post */}
      <section aria-label="Genres" className="flex items-center gap-2">
        <div className="no-scrollbar flex flex-1 gap-2 overflow-x-auto pb-1">
          {DECKKNOB_GENRES.map((genre) => {
            const active = selectedGenre === genre;
            return (
              <button
                key={genre}
                type="button"
                onClick={() => setSelectedGenre(genre)}
                className={`shrink-0 rounded-full border px-3.5 py-1.5 text-[11px] font-black uppercase tracking-wider transition ${
                  active
                    ? 'border-[#DFE104] bg-[#DFE104] text-[#0A0A0C]'
                    : 'border-[#24242D] bg-[#141418] text-[#8E8E9F] hover:text-[#F0F0F5]'
                }`}
              >
                {genre}
              </button>
            );
          })}
        </div>
        <button
          type="button"
          onClick={() => setPostComposerOpen(true)}
          className="shrink-0 rounded-full bg-[#DFE104] px-3.5 py-1.5 text-xs font-black text-[#0A0A0C] md:hidden"
        >
          + Post
        </button>
      </section>

      {/* Active Hashtag Filter Pill (Android FeedScreen.kt line 602 parity) */}
      {activeHashtag && (
        <div className="flex items-center justify-between rounded-xl border border-[#DFE104]/30 bg-[#DFE104]/10 px-3.5 py-2 text-xs font-bold text-[#DFE104]">
          <span>FILTERED BY #{activeHashtag.toUpperCase()}</span>
          <button
            type="button"
            onClick={() => setActiveHashtag(null)}
            aria-label="Clear hashtag filter"
            className="rounded-full p-0.5 hover:bg-[#DFE104]/20"
          >
            <X className="h-4 w-4" />
          </button>
        </div>
      )}

      {/* Feed Content */}
      {loading ? (
        <FeedSkeleton />
      ) : visiblePosts.length === 0 ? (
        <div className="rounded-2xl border border-[#24242D] bg-[#141418] px-6 py-12 text-center">
          <p className="text-sm font-black tracking-wider text-[#F0F0F5]">
            {selectedGenre === 'All' ? 'NO POSTS YET' : `NO ${selectedGenre.toUpperCase()} POSTS`}
          </p>
          <p className="mt-1.5 text-xs text-[#8E8E9F]">
            Be the first underground DJ to share track drops, set transitions, and booth signals.
          </p>
        </div>
      ) : (
        <div className="space-y-4">
          {visiblePosts.map((post) => {
            const liked = likedIds.has(post.id);
            const saved = savedIds.has(post.id);
            const isOwner = Boolean(user && post.authorId === user.uid);
            return (
              <article
                key={post.id}
                className="dk-xmas-card overflow-hidden rounded-2xl border border-[#24242D]"
              >
                <div className="relative flex items-center justify-between px-4 py-3">
                  <button
                    type="button"
                    onClick={() => navigate(post.authorId ? `/profile/${post.authorId}` : '/profile')}
                    className="flex items-center gap-3 text-left"
                  >
                    <div className="h-9 w-9 overflow-hidden rounded-full bg-[#1E1E26]">
                      {post.authorAvatar ? (
                        <img
                          src={post.authorAvatar}
                          alt=""
                          onError={(e) => {
                            e.currentTarget.style.display = 'none';
                            const next = e.currentTarget.nextElementSibling as HTMLElement | null;
                            if (next) next.style.display = 'flex';
                          }}
                          className="h-full w-full object-cover"
                        />
                      ) : null}
                      <div
                        style={{ display: post.authorAvatar ? 'none' : 'flex' }}
                        className="h-full w-full items-center justify-center text-xs font-bold text-[#DFE104]"
                      >
                        {post.authorUsername.slice(0, 2).toUpperCase()}
                      </div>
                    </div>
                    <div>
                      <p className="text-sm font-bold text-[#F0F0F5]">@{post.authorUsername}</p>
                      <p className="text-[11px] uppercase text-[#8E8E9F]">
                        {post.genre} · {formatRelativeTime(post.createdAtMs)}
                      </p>
                    </div>
                  </button>

                  <button
                    type="button"
                    aria-label="Post options"
                    onClick={() => setMenuPostId(menuPostId === post.id ? null : post.id)}
                    className="touch-target flex items-center justify-center rounded-full text-[#8E8E9F] hover:text-[#F0F0F5]"
                  >
                    <MoreVertical className="h-5 w-5" />
                  </button>

                  {menuPostId === post.id && (
                    <div className="absolute right-4 top-12 z-20 w-48 rounded-xl border border-[#24242D] bg-[#0D0D10] p-1.5 shadow-xl">
                      <button
                        type="button"
                        onClick={async () => {
                          setMenuPostId(null);
                          if (!user) return;
                          const next = !savedIds.has(post.id);
                          try {
                            await firestoreService.togglePostSave(post.id, user.uid, next);
                            showToast(next ? 'Saved to vault.' : 'Removed from saved.', 'success');
                          } catch {
                            showToast('Could not update saved state.', 'error');
                          }
                        }}
                        className="flex w-full items-center gap-2 rounded-lg px-3 py-2 text-xs font-semibold text-[#F0F0F5] hover:bg-[#1E1E26]"
                      >
                        <Bookmark className="h-3.5 w-3.5" />
                        {savedIds.has(post.id) ? 'Unsave post' : 'Save post'}
                      </button>
                      <button
                        type="button"
                        onClick={() => handleShare(post)}
                        className="flex w-full items-center gap-2 rounded-lg px-3 py-2 text-xs font-semibold text-[#F0F0F5] hover:bg-[#1E1E26]"
                      >
                        <Share2 className="h-3.5 w-3.5" />
                        Copy link
                      </button>
                      <button
                        type="button"
                        onClick={() => {
                          setMenuPostId(null);
                          navigate(`/profile/${post.authorId}`);
                        }}
                        className="flex w-full items-center gap-2 rounded-lg px-3 py-2 text-xs font-semibold text-[#F0F0F5] hover:bg-[#1E1E26]"
                      >
                        <User className="h-3.5 w-3.5" />
                        View profile
                      </button>
                      {isOwner && (
                        <button
                          type="button"
                          onClick={() => {
                            if (window.confirm('Delete this post permanently?')) {
                              void handleDeletePost(post);
                            } else {
                              setMenuPostId(null);
                            }
                          }}
                          className="flex w-full items-center gap-2 rounded-lg px-3 py-2 text-xs font-semibold text-[#FF453A] hover:bg-[#2A1111]"
                        >
                          <Trash2 className="h-3.5 w-3.5" />
                          Delete post
                        </button>
                      )}
                    </div>
                  )}
                </div>

                {post.mediaUrl && (
                  <div className="bg-black">
                    {post.mediaType === 'video' ? (
                      <video
                        src={post.mediaUrl}
                        controls
                        playsInline
                        preload="metadata"
                        className="max-h-[70dvh] w-full object-contain"
                      />
                    ) : (
                      <button
                        type="button"
                        onClick={() => setLightboxUrl(post.mediaUrl)}
                        className="block w-full"
                        aria-label="Open media fullscreen"
                      >
                        <img
                          src={post.mediaUrl}
                          alt={post.caption || 'DECKKNOB post'}
                          loading="lazy"
                          className="max-h-[70dvh] w-full object-cover"
                        />
                      </button>
                    )}
                  </div>
                )}

                <div className="space-y-2 px-3 py-2.5">
                  <div className="flex items-center justify-between">
                    <div className="flex items-center gap-1">
                      <FlameLikeButton
                        liked={liked}
                        count={post.likesCount + (liked ? 1 : 0)}
                        onToggle={() => handleToggleLike(post)}
                        ariaLabel="Flame like"
                      />
                      <button
                        type="button"
                        onClick={() => setCommentPostId(post.id)}
                        aria-label="Open comments"
                        className="touch-target inline-flex items-center gap-1.5 rounded-full px-2.5 py-1.5 text-sm font-semibold text-[#8E8E9F] hover:bg-[#1E1E26] hover:text-[#F0F0F5]"
                      >
                        <MessageCircle className="h-5 w-5" />
                        <span>{post.commentsCount}</span>
                      </button>
                      <button
                        type="button"
                        onClick={() => handleShare(post)}
                        aria-label="Share post"
                        className="touch-target inline-flex items-center justify-center rounded-full px-2.5 py-1.5 text-[#8E8E9F] hover:bg-[#1E1E26] hover:text-[#F0F0F5]"
                      >
                        <Share2 className="h-5 w-5" />
                      </button>
                    </div>
                    <button
                      type="button"
                      onClick={async () => {
                        if (!user) {
                          showToast('Sign in to save posts.', 'error');
                          return;
                        }
                        const nextSaved = !saved;
                        setSavedIds((prev) => {
                          const next = new Set(prev);
                          if (nextSaved) next.add(post.id);
                          else next.delete(post.id);
                          return next;
                        });
                        try {
                          await firestoreService.togglePostSave(post.id, user.uid, nextSaved);
                          showToast(nextSaved ? 'Saved to vault.' : 'Removed from saved.', 'success');
                        } catch {
                          setSavedIds((prev) => {
                            const next = new Set(prev);
                            if (nextSaved) next.delete(post.id);
                            else next.add(post.id);
                            return next;
                          });
                          showToast('Could not update saved state.', 'error');
                        }
                      }}
                      aria-label={saved ? 'Saved to vault' : 'Save to vault'}
                      className={`touch-target flex items-center justify-center rounded-full ${
                        saved ? 'text-[#DFE104]' : 'text-[#8E8E9F] hover:text-[#F0F0F5]'
                      }`}
                    >
                      <Bookmark className={`h-5 w-5 ${saved ? 'fill-[#DFE104]' : ''}`} />
                    </button>
                  </div>

                  {post.caption && (
                    <p className="px-1 text-sm leading-relaxed text-[#E2E2EC]">
                      <span className="mr-1.5 font-bold text-[#F0F0F5]">{post.authorUsername}</span>
                      <CaptionWithHashtags
                        caption={post.caption}
                        onHashtagClick={(tag) => setActiveHashtag((prev) => (prev === tag ? null : tag))}
                      />
                    </p>
                  )}
                </div>
              </article>
            );
          })}

          {posts.length >= maxItems && (
            <div className="flex justify-center pt-2">
              <button
                type="button"
                onClick={() => setMaxItems((n) => n + 20)}
                className="inline-flex items-center gap-2 rounded-xl border border-[#24242D] bg-[#141418] px-5 py-2.5 text-xs font-bold text-[#F0F0F5] hover:border-[#DFE104]/50"
              >
                <RefreshCw className="h-3.5 w-3.5" />
                Load More Posts
              </button>
            </div>
          )}
        </div>
      )}

      {storyIndex !== null && (
        <StoryViewerModal
          stories={stories}
          initialIndex={storyIndex}
          currentUser={user}
          onClose={() => setStoryIndex(null)}
          onViewed={(story) => {
            if (user) firestoreService.markStoryViewed(story.id, user, story.authorId).catch(() => undefined);
          }}
          onDeleted={(storyId) => {
            setStories((prev) => prev.filter((s) => s.id !== storyId));
          }}
        />
      )}

      {lightboxUrl && (
        <div
          className="fixed inset-0 z-50 flex items-center justify-center bg-black/95 p-4"
          onClick={() => setLightboxUrl(null)}
        >
          <button
            type="button"
            onClick={() => setLightboxUrl(null)}
            aria-label="Close media viewer"
            className="absolute right-4 top-4 rounded-full bg-black/60 p-2 text-white"
          >
            <X className="h-6 w-6" />
          </button>
          <img src={lightboxUrl} alt="Fullscreen media" className="max-h-[88dvh] max-w-full rounded-xl object-contain" />
        </div>
      )}

      <CommentDrawer postId={commentPostId} onClose={() => setCommentPostId(null)} />
      <StoryEditorModal open={storyEditorOpen} onClose={() => setStoryEditorOpen(false)} />
      <CreatePostModal open={postComposerOpen} onClose={() => setPostComposerOpen(false)} />
      </div>
    </PullToRefresh>
  );
}
export default FeedPage;
