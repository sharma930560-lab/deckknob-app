import {
  ArrowLeft,
  Bookmark,
  Calendar,
  Download,
  ExternalLink,
  Film,
  Grid3X3,
  Lock,
  Music,
  Pencil,
  Play,
  Settings,
  Share2,
  Trash2,
  Unlock,
  Upload,
  User,
  X,
} from 'lucide-react';
import { useCallback, useEffect, useState, type ChangeEvent, type FormEvent } from 'react';
import { useNavigate, useParams } from 'react-router-dom';
import { StoryHighlightsRow } from '../components/StoryHighlightsRow';
import { StoryViewerModal } from '../components/StoryViewerModal';
import { useToast } from '../contexts/ToastContext';
import type { DJTrackDto, DeckKnobUser, KlypItem, PostItem, StoryItem } from '../models/types';
import { djTrackService } from '../services/djTrackService';
import { friendlyFetchError } from '../services/djangoApi';
import { firestoreService } from '../services/firestoreService';
import { useAuthStore } from '../stores/authStore';
import { formatCount, formatDuration } from '../utilities/format';

const GENRE_OPTIONS = [
  'Techno',
  'House',
  'Afro House',
  'Electro',
  'Drum & Bass',
  'Jungle',
  'Breaks',
  'Hard Groove',
  'Ambient',
  'Experimental',
  'Hip-Hop',
  'Trap',
  'Bass Music',
  'Other',
];

type ProfileTab = 'posts' | 'klyps' | 'saved' | 'demos' | 'calendar';
type SavedSection = 'all' | 'posts' | 'klyps' | 'songs';

export function ProfilePage() {
  const { uid: routeUid } = useParams<{ uid?: string }>();
  const authUser = useAuthStore((s) => s.user);
  const updateLocalUser = useAuthStore((s) => s.updateLocalUser);
  const { showToast } = useToast();
  const navigate = useNavigate();

  const isOwnProfile = !routeUid || routeUid === authUser?.uid;
  const targetUid = isOwnProfile ? authUser?.uid : routeUid;
  const [viewedProfile, setViewedProfile] = useState<Partial<DeckKnobUser> | null>(null);
  const user: DeckKnobUser | null = isOwnProfile
    ? authUser
    : viewedProfile
    ? {
        uid: routeUid || '',
        email: null,
        username: viewedProfile.username || 'dj',
        displayName: viewedProfile.displayName || viewedProfile.username || 'DECKKNOB User',
        avatar: viewedProfile.avatar || '',
        coverImage: viewedProfile.coverImage,
        bio: viewedProfile.bio || '',
        city: viewedProfile.city,
        role: viewedProfile.role || 'dj',
        genres: viewedProfile.genres || [],
        followersCount: viewedProfile.followersCount ?? 0,
        followingCount: viewedProfile.followingCount ?? 0,
        postsCount: viewedProfile.postsCount ?? 0,
        socialLinks: viewedProfile.socialLinks || {},
        isPrivate: viewedProfile.isPrivate,
        isVerified: viewedProfile.isVerified,
      }
    : null;

  const [activeTab, setActiveTab] = useState<ProfileTab>('posts');
  const [savedSection, setSavedSection] = useState<SavedSection>('all');
  const [userPosts, setUserPosts] = useState<PostItem[]>([]);
  const [userKlyps, setUserKlyps] = useState<KlypItem[]>([]);
  const [savedPosts, setSavedPosts] = useState<PostItem[]>([]);
  const [savedKlyps, setSavedKlyps] = useState<KlypItem[]>([]);
  const [loadingSaved, setLoadingSaved] = useState(false);
  const [tracks, setTracks] = useState<DJTrackDto[]>([]);
  const [title, setTitle] = useState('');
  const [uploading, setUploading] = useState(false);

  const [editOpen, setEditOpen] = useState(false);
  const [followModal, setFollowModal] = useState<'followers' | 'following' | null>(null);
  const [coverViewerOpen, setCoverViewerOpen] = useState(false);
  const [avatarViewerOpen, setAvatarViewerOpen] = useState(false);
  const [avatarChoiceOpen, setAvatarChoiceOpen] = useState(false);
  const [activeStories, setActiveStories] = useState<StoryItem[]>([]);
  const [storyViewerOpen, setStoryViewerOpen] = useState(false);

  const [editDisplayName, setEditDisplayName] = useState(user?.displayName || '');
  const [editUsername, setEditUsername] = useState(user?.username || '');
  const [editBio, setEditBio] = useState(user?.bio || '');
  const [editCity, setEditCity] = useState(user?.city || '');
  const [editGenre, setEditGenre] = useState(user?.genres?.[0] || 'Techno');
  const [editWebsite, setEditWebsite] = useState(user?.socialLinks?.website || '');
  const [editInstagram, setEditInstagram] = useState(user?.socialLinks?.instagram || '');
  const [editSoundcloud, setEditSoundcloud] = useState(user?.socialLinks?.soundcloud || '');
  const [editSpotify, setEditSpotify] = useState(user?.socialLinks?.spotify || '');
  const [editPrivate, setEditPrivate] = useState(Boolean(user?.isPrivate));
  const [saving, setSaving] = useState(false);

  const loadTracks = useCallback(async () => {
    if (!targetUid) return;
    try {
      const ownerKey = targetUid.startsWith('fb_') ? targetUid : `fb_${targetUid}`;
      setTracks(await djTrackService.listTracks(ownerKey));
    } catch {
      // Backend may be offline in local dev
    }
  }, [targetUid]);

  useEffect(() => {
    void loadTracks();
  }, [loadTracks]);

  const refreshSaved = useCallback(async () => {
    if (!isOwnProfile || !authUser?.uid) return;
    setLoadingSaved(true);
    try {
      const vault = await firestoreService.loadSavedVault(authUser.uid);
      setSavedPosts(vault.posts);
      setSavedKlyps(vault.klyps);
    } finally {
      setLoadingSaved(false);
    }
  }, [isOwnProfile, authUser?.uid]);

  useEffect(() => {
    if (activeTab === 'saved') {
      void refreshSaved();
    }
  }, [activeTab, refreshSaved]);

  useEffect(() => {
    if (!targetUid) return;
    const unsubProfile = !isOwnProfile
      ? firestoreService.subscribeUserProfile(targetUid, setViewedProfile)
      : () => undefined;
    if (isOwnProfile) setViewedProfile(null);
    const unsubPosts = firestoreService.subscribeUserPosts(targetUid, setUserPosts);
    const unsubKlyps = firestoreService.subscribeUserKlyps(targetUid, setUserKlyps);
    firestoreService
      .getActiveStoriesByUser(targetUid, authUser?.uid ?? '')
      .then(setActiveStories)
      .catch(() => setActiveStories([]));
    return () => {
      unsubProfile();
      unsubPosts();
      unsubKlyps();
    };
  }, [targetUid, isOwnProfile, authUser?.uid]);

  useEffect(() => {
    if (!user) return;
    setEditDisplayName(user.displayName || '');
    setEditUsername(user.username || '');
    setEditBio(user.bio || '');
    setEditCity(user.city || '');
    setEditGenre(user.genres?.[0] || 'Techno');
    setEditWebsite(user.socialLinks?.website || '');
    setEditInstagram(user.socialLinks?.instagram || '');
    setEditSoundcloud(user.socialLinks?.soundcloud || '');
    setEditSpotify(user.socialLinks?.spotify || '');
    setEditPrivate(Boolean(user.isPrivate));
  }, [user]);

  const handleSaveProfile = async (e: FormEvent) => {
    e.preventDefault();
    if (!user) return;
    setSaving(true);
    const socialLinks: Record<string, string> = {};
    if (editWebsite.trim()) socialLinks.website = editWebsite.trim();
    if (editInstagram.trim()) socialLinks.instagram = editInstagram.trim();
    if (editSoundcloud.trim()) socialLinks.soundcloud = editSoundcloud.trim();
    if (editSpotify.trim()) socialLinks.spotify = editSpotify.trim();

    const patch = {
      displayName: editDisplayName.trim() || user.displayName,
      username: editUsername.trim() || user.username,
      bio: editBio.trim(),
      city: editCity.trim(),
      genres: [editGenre],
      socialLinks,
      isPrivate: editPrivate,
    };
    try {
      if (firestoreService.isReady()) {
        await firestoreService.updateUserProfile(user.uid, patch);
      }
      updateLocalUser(patch);
      setEditOpen(false);
      showToast('Profile saved.', 'success');
    } catch (err) {
      showToast(err instanceof Error ? err.message : 'Failed to update profile.', 'error');
    } finally {
      setSaving(false);
    }
  };

  const handleShareProfile = async () => {
    const url = targetUid ? `${window.location.origin}/profile/${targetUid}` : `${window.location.origin}/profile`;
    const shareText = `Check out @${user?.username || 'deckknob'} on DECKKNOB`;
    try {
      if (navigator.share) {
        await navigator.share({ title: shareText, url });
      } else {
        await navigator.clipboard.writeText(url);
        showToast('Profile link copied.', 'success');
      }
    } catch {
      // dismissed
    }
  };

  const handleUploadTrack = async (e: ChangeEvent<HTMLInputElement>) => {
    const file = e.target.files?.[0];
    e.target.value = '';
    if (!file || uploading) return;
    setUploading(true);
    try {
      const created = await djTrackService.uploadTrack({
        file,
        title: title.trim() || file.name.replace(/\.[^.]+$/, ''),
        allowDownload: false,
        isPublic: true,
      });
      setTracks((prev) => [created, ...prev]);
      setTitle('');
      showToast('DJ track uploaded (downloads OFF by default).', 'success');
    } catch (err) {
      showToast(friendlyFetchError(err, 'Failed to upload track.'), 'error');
    } finally {
      setUploading(false);
    }
  };

  const toggleDownload = async (track: DJTrackDto) => {
    try {
      const updated = await djTrackService.updatePermissions(track.id, {
        allow_download: !track.allow_download,
      });
      setTracks((prev) => prev.map((t) => (t.id === track.id ? updated : t)));
      showToast(
        updated.allow_download ? 'Downloads enabled for listeners.' : 'Downloads disabled (streaming only).',
        'success'
      );
    } catch (err) {
      showToast(friendlyFetchError(err, 'Could not update download permission.'), 'error');
    }
  };

  const postsCount = Math.max(userPosts.length, user?.postsCount ?? 0);
  const genreLabel = user?.genres?.[0] || 'Sound Artist';
  const cityLabel = user?.city || 'Global';
  const socialEntries = Object.entries(user?.socialLinks || {}).filter(([, v]) => Boolean(v));

  return (
    <div className="mx-auto max-w-3xl pb-8">
      {/* Android-equivalent Top Header Row */}
      <div className="flex items-center justify-between px-4 py-3">
        <div className="flex items-center gap-2">
          {!isOwnProfile && (
            <button
              type="button"
              onClick={() => navigate(-1)}
              aria-label="Go Back"
              className="touch-target flex items-center justify-center rounded-full text-[#F0F0F5] hover:bg-[#1E1E26]"
            >
              <ArrowLeft className="h-5 w-5" />
            </button>
          )}
          <h1 className="text-base font-black tracking-widest text-[#F0F0F5]">
            {isOwnProfile ? 'DECKKNOB PROFILE' : `@${user?.username || 'PROFILE'}`.toUpperCase()}
          </h1>
        </div>
        {isOwnProfile && (
          <button
            type="button"
            onClick={() => navigate('/settings')}
            aria-label="Open Settings"
            className="touch-target flex items-center justify-center rounded-full text-[#F0F0F5] hover:bg-[#1E1E26]"
          >
            <Settings className="h-5 w-5" />
          </button>
        )}
      </div>

      {/* Cover Photo Banner */}
      <div
        role={user?.coverImage ? 'button' : undefined}
        tabIndex={user?.coverImage ? 0 : undefined}
        onClick={() => user?.coverImage && setCoverViewerOpen(true)}
        className={`relative h-36 w-full overflow-hidden border-y border-[#24242D] sm:h-44 sm:rounded-t-3xl sm:border-x ${
          user?.coverImage ? 'cursor-pointer' : 'bg-gradient-to-br from-[#141418] via-[#1C1C10] to-[#0A0A0C]'
        }`}
      >
        {user?.coverImage && (
          <img src={user.coverImage} alt="Cover" className="h-full w-full object-cover" />
        )}
        <div className="pointer-events-none absolute inset-0 bg-gradient-to-t from-[#0A0A0C]/80 via-transparent to-transparent" />
      </div>

      {/* Profile Identity Card */}
      <div className="relative px-4 pb-5">
        <div className="-mt-12 mb-3 flex items-end justify-between gap-4">
          <button
            type="button"
            onClick={() => {
              if (activeStories.length > 0) {
                setAvatarChoiceOpen(true);
              } else if (user?.avatar) {
                setAvatarViewerOpen(true);
              }
            }}
            aria-label={activeStories.length > 0 ? 'View story or profile photo' : 'View profile photo'}
            className={`h-24 w-24 shrink-0 rounded-full p-[3px] transition active:scale-95 ${
              activeStories.length > 0
                ? 'bg-gradient-to-tr from-[#DFE104] via-[#00F0FF] to-[#FF0055]'
                : 'bg-[#DFE104]'
            }`}
          >
            <div className="h-full w-full overflow-hidden rounded-full border-4 border-[#0A0A0C] bg-[#1E1E26]">
              {user?.avatar ? (
                <img
                  src={user.avatar}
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
                style={{ display: user?.avatar ? 'none' : 'flex' }}
                className="h-full w-full items-center justify-center text-2xl font-extrabold text-[#DFE104]"
              >
                {(user?.displayName || 'DK').slice(0, 2).toUpperCase()}
              </div>
            </div>
          </button>

          <div className="flex flex-wrap gap-2">
            {isOwnProfile && (
              <button
                type="button"
                onClick={() => setEditOpen(true)}
                className="inline-flex items-center gap-1.5 rounded-xl bg-[#DFE104] px-4 py-2 text-xs font-black tracking-wide text-[#0A0A0C]"
              >
                <Pencil className="h-3.5 w-3.5" />
                EDIT PROFILE
              </button>
            )}
            <button
              type="button"
              onClick={handleShareProfile}
              className="inline-flex items-center gap-1.5 rounded-xl border border-[#24242D] bg-[#141418] px-3.5 py-2 text-xs font-bold text-[#F0F0F5]"
            >
              <Share2 className="h-3.5 w-3.5" />
              SHARE PROFILE
            </button>
          </div>
        </div>

        <h2 className="text-xl font-extrabold text-[#F0F0F5]">{user?.displayName || 'Guest Selector'}</h2>
        <p className="text-sm text-[#8E8E9F]">@{user?.username || 'guest'}</p>

        {/* Genre & City Pill (matches Android ProfileScreen.kt) */}
        <div className="mt-2.5 inline-flex items-center rounded-full border border-[#DFE104]/30 bg-[#DFE104]/10 px-3 py-1 text-xs font-bold text-[#DFE104]">
          {genreLabel} • {cityLabel}
        </div>

        {/* Multiline Bio */}
        {user?.bio && (
          <p className="mt-2.5 whitespace-pre-line text-sm leading-relaxed text-[#D7D7E0]">{user.bio}</p>
        )}

        {/* Social Links Row */}
        {socialEntries.length > 0 && (
          <div className="mt-3 flex flex-wrap gap-2">
            {socialEntries.map(([platform, link]) => (
              <a
                key={platform}
                href={link.startsWith('http') ? link : `https://${link}`}
                target="_blank"
                rel="noopener noreferrer"
                className="inline-flex items-center gap-1 rounded-full border border-[#24242D] bg-[#141418] px-3 py-1 text-xs font-semibold capitalize text-[#F0F0F5] hover:border-[#DFE104]/50"
              >
                <ExternalLink className="h-3 w-3 text-[#DFE104]" />
                {platform}
              </a>
            ))}
          </div>
        )}

        {/* 4-Metric Stats Row (matches Android ProfileScreen.kt) */}
        <div className="mt-5 grid grid-cols-4 divide-x divide-[#24242D] rounded-2xl border border-[#24242D] bg-[#141418] py-3 text-center">
          <button type="button" onClick={() => setActiveTab('posts')} className="px-1">
            <p className="text-lg font-black text-[#F0F0F5]">{formatCount(postsCount)}</p>
            <p className="text-[10px] font-bold tracking-wider text-[#8E8E9F]">POSTS</p>
          </button>
          <button type="button" onClick={() => setActiveTab('klyps')} className="px-1">
            <p className="text-lg font-black text-[#F0F0F5]">{formatCount(userKlyps.length)}</p>
            <p className="text-[10px] font-bold tracking-wider text-[#8E8E9F]">KLYPS</p>
          </button>
          <button type="button" onClick={() => setFollowModal('followers')} className="px-1">
            <p className="text-lg font-black text-[#F0F0F5]">{formatCount(user?.followersCount ?? 0)}</p>
            <p className="text-[10px] font-bold tracking-wider text-[#8E8E9F]">FOLLOWERS</p>
          </button>
          <button type="button" onClick={() => setFollowModal('following')} className="px-1">
            <p className="text-lg font-black text-[#F0F0F5]">{formatCount(user?.followingCount ?? 0)}</p>
            <p className="text-[10px] font-bold tracking-wider text-[#8E8E9F]">FOLLOWING</p>
          </button>
        </div>

        {/* Story Highlights (synced with Android storyHighlights collection) */}
        {targetUid && (
          <StoryHighlightsRow
            ownerUid={targetUid}
            isOwnProfile={isOwnProfile}
            currentUser={authUser}
          />
        )}
      </div>

      {/* 5 Content Tabs matching Android (Posts / Klyps / Saved / DJ Demos / Calendar) */}
      <div role="tablist" aria-label="Profile sections" className="grid grid-cols-5 border-y border-[#24242D] bg-[#0D0D10]">
        {[
          { id: 'posts' as ProfileTab, label: 'Posts', Icon: Grid3X3 },
          { id: 'klyps' as ProfileTab, label: 'Klyps', Icon: Film },
          { id: 'saved' as ProfileTab, label: 'Saved', Icon: Bookmark },
          { id: 'demos' as ProfileTab, label: 'Demos', Icon: Music },
          { id: 'calendar' as ProfileTab, label: 'Calendar', Icon: Calendar },
        ].map(({ id, label, Icon }) => {
          const active = activeTab === id;
          return (
            <button
              key={id}
              role="tab"
              aria-selected={active}
              aria-label={label}
              type="button"
              onClick={() => setActiveTab(id)}
              className={`flex flex-col items-center gap-1 border-b-2 py-3 text-[10px] font-bold uppercase tracking-wider transition ${
                active ? 'border-[#DFE104] text-[#DFE104]' : 'border-transparent text-[#8E8E9F] hover:text-[#F0F0F5]'
              }`}
            >
              <Icon className="h-5 w-5" />
              <span className="hidden sm:inline">{label}</span>
            </button>
          );
        })}
      </div>

      {/* Tab Content */}
      <div className="p-4">
        {!isOwnProfile && user?.isPrivate ? (
          <div className="rounded-2xl border border-[#24242D] bg-[#141418] p-10 text-center">
            <div className="mx-auto mb-3 flex h-14 w-14 items-center justify-center rounded-full border border-[#DFE104]/30 bg-[#DFE104]/10">
              <Lock className="h-7 w-7 text-[#DFE104]" />
            </div>
            <p className="text-base font-black tracking-wide text-[#F0F0F5]">THIS ACCOUNT IS PRIVATE</p>
            <p className="mx-auto mt-1.5 max-w-sm text-sm text-[#8E8E9F]">
              @{user.username} keeps their posts, Klyps, and demos private.
            </p>
          </div>
        ) : (
        <>
        {activeTab === 'posts' && (
          userPosts.length === 0 ? (
            <EmptyTab icon={<Grid3X3 className="h-8 w-8 text-[#DFE104]" />} title="NO POSTS YET" subtitle="Share your first set photo or clip from the Feed." />
          ) : (
            <div className="grid grid-cols-3 gap-1.5 sm:gap-2.5">
              {userPosts.map((p) => (
                <div key={p.id} className="group relative aspect-square overflow-hidden rounded-xl border border-[#24242D] bg-[#141418]">
                  {p.mediaUrl ? (
                    p.mediaType === 'video' ? (
                      <video src={p.mediaUrl} muted playsInline preload="metadata" className="h-full w-full object-cover" />
                    ) : (
                      <img src={p.mediaUrl} alt={p.caption || 'Post'} loading="lazy" className="h-full w-full object-cover" />
                    )
                  ) : (
                    <div className="flex h-full items-center justify-center p-2 text-center text-xs text-[#8E8E9F]">
                      {p.caption || 'Text post'}
                    </div>
                  )}
                  {isOwnProfile && (
                    <button
                      type="button"
                      aria-label="Delete post"
                      onClick={async () => {
                        if (!window.confirm('Delete this post permanently?')) return;
                        try {
                          await firestoreService.deletePost(p.id);
                          showToast('Post deleted.', 'success');
                        } catch {
                          showToast('Could not delete post.', 'error');
                        }
                      }}
                      className="absolute right-1.5 top-1.5 rounded-full bg-black/75 p-1.5 text-red-400 opacity-90 transition hover:bg-red-500/20 sm:opacity-0 sm:group-hover:opacity-100"
                    >
                      <Trash2 className="h-3.5 w-3.5" />
                    </button>
                  )}
                </div>
              ))}
            </div>
          )
        )}

        {activeTab === 'klyps' && (
          userKlyps.length === 0 ? (
            <EmptyTab icon={<Film className="h-8 w-8 text-[#DFE104]" />} title="NO KLYPS YET" subtitle="Short vertical DJ clips will appear here." />
          ) : (
            <div className="grid grid-cols-3 gap-1.5 sm:gap-2.5">
              {userKlyps.map((k) => (
                <div key={k.id} className="group relative aspect-[9/16] overflow-hidden rounded-xl border border-[#24242D] bg-black">
                  <video src={k.videoUrl} poster={k.thumbnailUrl} muted playsInline preload="metadata" className="h-full w-full object-cover" />
                  {isOwnProfile && (
                    <button
                      type="button"
                      aria-label="Delete Klyp"
                      onClick={async () => {
                        if (!window.confirm('Delete this Klyp permanently?')) return;
                        try {
                          await firestoreService.deleteReel(k.id);
                          showToast('Klyp deleted.', 'success');
                        } catch {
                          showToast('Could not delete Klyp.', 'error');
                        }
                      }}
                      className="absolute right-1.5 top-1.5 rounded-full bg-black/75 p-1.5 text-red-400 opacity-90 transition hover:bg-red-500/20 sm:opacity-0 sm:group-hover:opacity-100"
                    >
                      <Trash2 className="h-3.5 w-3.5" />
                    </button>
                  )}
                </div>
              ))}
            </div>
          )
        )}

        {activeTab === 'saved' && (
          !isOwnProfile ? (
            <EmptyTab
              icon={<Lock className="h-8 w-8 text-[#DFE104]" />}
              title="PRIVATE VAULT"
              subtitle="Saved bookmarks are private to the account owner."
            />
          ) : loadingSaved ? (
            <p className="py-10 text-center text-sm text-[#8E8E9F]">Loading saved vault…</p>
          ) : (
            <div className="space-y-4">
              {/* Saved sub-section filter pills: All / Posts / Klyps / Songs */}
              <div className="flex gap-2 overflow-x-auto pb-1">
                {(
                  [
                    { id: 'all', label: `All (${savedPosts.length + savedKlyps.length + tracks.length})` },
                    { id: 'posts', label: `Posts (${savedPosts.length})` },
                    { id: 'klyps', label: `Klyps (${savedKlyps.length})` },
                    { id: 'songs', label: `Songs (${tracks.length})` },
                  ] as const
                ).map((sec) => {
                  const active = savedSection === sec.id;
                  return (
                    <button
                      key={sec.id}
                      type="button"
                      onClick={() => setSavedSection(sec.id)}
                      className={`shrink-0 rounded-full px-3.5 py-1.5 text-xs font-bold transition ${
                        active
                          ? 'bg-[#DFE104] text-[#0A0A0C]'
                          : 'border border-[#24242D] bg-[#141418] text-[#B0B0C0] hover:text-[#F0F0F5]'
                      }`}
                    >
                      {sec.label}
                    </button>
                  );
                })}
              </div>

              {savedSection === 'all' &&
                savedPosts.length === 0 &&
                savedKlyps.length === 0 &&
                tracks.length === 0 && (
                  <EmptyTab
                    icon={<Bookmark className="h-8 w-8 text-[#DFE104]" />}
                    title="SAVED VAULT"
                    subtitle="Your saved Posts, Klyps, and Songs appear here organized by section."
                  />
                )}

              {(savedSection === 'all' || savedSection === 'posts') && (
                savedPosts.length > 0 ? (
                  <div>
                    <p className="mb-2 text-xs font-bold uppercase tracking-wider text-[#8E8E9F]">
                      Saved Posts ({savedPosts.length})
                    </p>
                    <div className="grid grid-cols-3 gap-1.5 sm:gap-2.5">
                      {savedPosts.map((p) => (
                        <div key={p.id} className="group relative aspect-square overflow-hidden rounded-xl border border-[#24242D] bg-[#141418]">
                          {p.mediaUrl ? (
                            p.mediaType === 'video' ? (
                              <video src={p.mediaUrl} muted playsInline preload="metadata" className="h-full w-full object-cover" />
                            ) : (
                              <img src={p.mediaUrl} alt={p.caption || 'Saved post'} loading="lazy" className="h-full w-full object-cover" />
                            )
                          ) : (
                            <div className="flex h-full items-center justify-center p-2 text-center text-xs text-[#8E8E9F]">
                              {p.caption || 'Text post'}
                            </div>
                          )}
                          <button
                            type="button"
                            aria-label="Remove saved post"
                            onClick={async () => {
                              if (!authUser?.uid) return;
                              await firestoreService.togglePostSave(p.id, authUser.uid, false);
                              setSavedPosts((prev) => prev.filter((item) => item.id !== p.id));
                              showToast('Removed from saved.', 'success');
                            }}
                            className="absolute right-1.5 top-1.5 rounded-full bg-black/70 p-1.5 text-[#DFE104]"
                          >
                            <Bookmark className="h-3.5 w-3.5 fill-[#DFE104]" />
                          </button>
                        </div>
                      ))}
                    </div>
                  </div>
                ) : savedSection === 'posts' ? (
                  <EmptyTab
                    icon={<Grid3X3 className="h-8 w-8 text-[#DFE104]" />}
                    title="NO SAVED POSTS"
                    subtitle="Tap Save from any post's 3-dot menu to keep it here."
                  />
                ) : null
              )}

              {(savedSection === 'all' || savedSection === 'klyps') && (
                savedKlyps.length > 0 ? (
                  <div>
                    <p className="mb-2 text-xs font-bold uppercase tracking-wider text-[#8E8E9F]">
                      Saved Klyps ({savedKlyps.length})
                    </p>
                    <div className="grid grid-cols-3 gap-1.5 sm:gap-2.5">
                      {savedKlyps.map((k) => (
                        <div key={k.id} className="group relative aspect-[9/16] overflow-hidden rounded-xl border border-[#24242D] bg-black">
                          <video src={k.videoUrl} poster={k.thumbnailUrl} muted playsInline preload="metadata" className="h-full w-full object-cover" />
                          <button
                            type="button"
                            aria-label="Remove saved Klyp"
                            onClick={async () => {
                              if (!authUser?.uid) return;
                              await firestoreService.toggleReelSave(k.id, authUser.uid, false);
                              setSavedKlyps((prev) => prev.filter((item) => item.id !== k.id));
                              showToast('Removed from saved.', 'success');
                            }}
                            className="absolute right-1.5 top-1.5 rounded-full bg-black/70 p-1.5 text-[#DFE104]"
                          >
                            <Bookmark className="h-3.5 w-3.5 fill-[#DFE104]" />
                          </button>
                        </div>
                      ))}
                    </div>
                  </div>
                ) : savedSection === 'klyps' ? (
                  <EmptyTab
                    icon={<Film className="h-8 w-8 text-[#DFE104]" />}
                    title="NO SAVED KLYPS"
                    subtitle="Tap Save on any Klyp to find it here anytime."
                  />
                ) : null
              )}

              {(savedSection === 'all' || savedSection === 'songs') && (
                tracks.length > 0 ? (
                  <div>
                    <p className="mb-2 text-xs font-bold uppercase tracking-wider text-[#8E8E9F]">
                      Saved Songs ({tracks.length})
                    </p>
                    <div className="space-y-2.5">
                      {tracks.map((track) => (
                        <div
                          key={track.id}
                          className="flex items-center justify-between gap-3 rounded-2xl border border-[#24242D] bg-[#141418] p-3.5"
                        >
                          <div className="flex min-w-0 items-center gap-3">
                            <div className="flex h-10 w-10 shrink-0 items-center justify-center rounded-xl bg-[#DFE104]/15 text-[#DFE104]">
                              <Music className="h-5 w-5" />
                            </div>
                            <div className="min-w-0">
                              <p className="truncate text-sm font-bold text-[#F0F0F5]">{track.title}</p>
                              <p className="text-xs text-[#8E8E9F]">
                                {track.genre || 'Electronic'} · {track.bpm ? `${track.bpm} BPM · ` : ''}
                                {formatDuration(track.duration_seconds)}
                              </p>
                            </div>
                          </div>
                          <button
                            type="button"
                            onClick={() => setActiveTab('demos')}
                            className="shrink-0 rounded-lg border border-[#24242D] bg-[#1E1E26] px-3 py-1.5 text-xs font-bold text-[#DFE104]"
                          >
                            Open
                          </button>
                        </div>
                      ))}
                    </div>
                  </div>
                ) : savedSection === 'songs' ? (
                  <EmptyTab
                    icon={<Music className="h-8 w-8 text-[#DFE104]" />}
                    title="NO SAVED SONGS"
                    subtitle="Uploaded DJ tracks and saved songs appear in this section."
                  />
                ) : null
              )}
            </div>
          )
        )}

        {activeTab === 'demos' && (
          <div className="space-y-4">
            {isOwnProfile && (
              <div className="flex flex-col gap-2 sm:flex-row">
                <input
                  type="text"
                  value={title}
                  onChange={(e) => setTitle(e.target.value)}
                  placeholder="Track title..."
                  className="flex-1 rounded-xl border border-[#24242D] bg-[#141418] px-3.5 py-2.5 text-[#F0F0F5] placeholder-[#5A5A6A] focus:border-[#DFE104] focus:outline-none"
                />
                <label className="touch-target inline-flex cursor-pointer items-center justify-center gap-2 rounded-xl bg-[#DFE104] px-4 py-2.5 text-xs font-extrabold text-[#0A0A0C]">
                  <Upload className="h-4 w-4" />
                  {uploading ? 'Uploading…' : 'Upload Track'}
                  <input type="file" accept=".mp3,.wav,.m4a,.aac,.flac,.ogg,audio/*" className="sr-only" onChange={handleUploadTrack} />
                </label>
              </div>
            )}
            {tracks.length === 0 ? (
              <EmptyTab icon={<Music className="h-8 w-8 text-[#DFE104]" />} title="NO DJ DEMOS YET" subtitle="Streamed through DECKKNOB's authenticated Django proxy with owner-controlled downloads." />
            ) : (
              <div className="space-y-2.5">
                {tracks.map((track) => (
                  <div key={track.id} className="flex flex-wrap items-center justify-between gap-3 rounded-2xl border border-[#24242D] bg-[#141418] p-3.5">
                    <div className="min-w-0">
                      <p className="truncate text-sm font-bold text-[#F0F0F5]">{track.title}</p>
                      <p className="text-xs text-[#8E8E9F]">
                        {track.genre || 'Electronic'} · {track.bpm ? `${track.bpm} BPM · ` : ''}
                        {formatDuration(track.duration_seconds)}
                      </p>
                    </div>
                    <div className="flex items-center gap-2">
                      {isOwnProfile ? (
                        <button
                          type="button"
                          onClick={() => toggleDownload(track)}
                          className={`inline-flex items-center gap-1.5 rounded-lg px-2.5 py-1.5 text-xs font-bold ${
                            track.allow_download ? 'bg-[#32D74B]/15 text-[#32D74B]' : 'bg-[#1E1E26] text-[#8E8E9F]'
                          }`}
                        >
                          {track.allow_download ? <Unlock className="h-3.5 w-3.5" /> : <Lock className="h-3.5 w-3.5" />}
                          {track.allow_download ? 'Download ON' : 'Stream Only'}
                        </button>
                      ) : (
                        <span
                          className={`inline-flex items-center gap-1.5 rounded-lg px-2.5 py-1.5 text-xs font-bold ${
                            track.allow_download ? 'bg-[#32D74B]/15 text-[#32D74B]' : 'bg-[#1E1E26] text-[#8E8E9F]'
                          }`}
                        >
                          {track.allow_download ? <Unlock className="h-3.5 w-3.5" /> : <Lock className="h-3.5 w-3.5" />}
                          {track.allow_download ? 'Downloadable' : 'Stream Only'}
                        </span>
                      )}
                      {track.allow_download && (
                        <a href={djTrackService.downloadUrl(track.id)} className="rounded-lg bg-[#DFE104]/15 p-2 text-[#DFE104]" aria-label={`Download ${track.title}`}>
                          <Download className="h-4 w-4" />
                        </a>
                      )}
                    </div>
                  </div>
                ))}
              </div>
            )}
          </div>
        )}

        {activeTab === 'calendar' && (
          <EmptyTab
            icon={<Calendar className="h-8 w-8 text-[#DFE104]" />}
            title="DJ CALENDAR"
            subtitle="Upcoming gig dates and bookings synced with your Android DJ Calendar."
          />
        )}
        </>
        )}
      </div>

      {/* Edit Profile Modal (Android-equivalent fields) */}
      {editOpen && (
        <div className="fixed inset-0 z-50 flex items-center justify-center bg-black/80 p-4 pt-safe pb-safe" onClick={() => setEditOpen(false)}>
          <form
            onSubmit={handleSaveProfile}
            onClick={(e) => e.stopPropagation()}
            className="scroll-touch max-h-[88dvh] w-full max-w-lg space-y-3 overflow-y-auto rounded-3xl border border-[#24242D] bg-[#141418] p-5"
          >
            <div className="flex items-center justify-between">
              <h2 className="text-base font-extrabold text-[#F0F0F5]">Edit Profile</h2>
              <button type="button" onClick={() => setEditOpen(false)} aria-label="Close edit profile" className="text-[#8E8E9F]">
                <X className="h-5 w-5" />
              </button>
            </div>
            <input type="text" value={editDisplayName} onChange={(e) => setEditDisplayName(e.target.value)} placeholder="Display name" className="w-full rounded-xl border border-[#24242D] bg-[#0A0A0C] px-3.5 py-2.5 text-[#F0F0F5]" />
            <input type="text" value={editUsername} onChange={(e) => setEditUsername(e.target.value)} placeholder="Username" className="w-full rounded-xl border border-[#24242D] bg-[#0A0A0C] px-3.5 py-2.5 text-[#F0F0F5]" />
            <div className="grid gap-3 sm:grid-cols-2">
              <input type="text" value={editCity} onChange={(e) => setEditCity(e.target.value)} placeholder="City" className="w-full rounded-xl border border-[#24242D] bg-[#0A0A0C] px-3.5 py-2.5 text-[#F0F0F5]" />
              <select aria-label="Primary genre" value={editGenre} onChange={(e) => setEditGenre(e.target.value)} className="w-full rounded-xl border border-[#24242D] bg-[#0A0A0C] px-3 py-2.5 text-[#F0F0F5]">
                {GENRE_OPTIONS.map((g) => (
                  <option key={g} value={g}>{g}</option>
                ))}
              </select>
            </div>
            <textarea rows={3} value={editBio} onChange={(e) => setEditBio(e.target.value)} placeholder="DJ bio..." className="w-full rounded-xl border border-[#24242D] bg-[#0A0A0C] px-3.5 py-2.5 text-[#F0F0F5]" />
            <div className="grid gap-2 sm:grid-cols-2">
              <input type="text" value={editWebsite} onChange={(e) => setEditWebsite(e.target.value)} placeholder="Website URL" className="w-full rounded-xl border border-[#24242D] bg-[#0A0A0C] px-3 py-2 text-sm text-[#F0F0F5]" />
              <input type="text" value={editInstagram} onChange={(e) => setEditInstagram(e.target.value)} placeholder="Instagram URL" className="w-full rounded-xl border border-[#24242D] bg-[#0A0A0C] px-3 py-2 text-sm text-[#F0F0F5]" />
              <input type="text" value={editSoundcloud} onChange={(e) => setEditSoundcloud(e.target.value)} placeholder="SoundCloud URL" className="w-full rounded-xl border border-[#24242D] bg-[#0A0A0C] px-3 py-2 text-sm text-[#F0F0F5]" />
              <input type="text" value={editSpotify} onChange={(e) => setEditSpotify(e.target.value)} placeholder="Spotify URL" className="w-full rounded-xl border border-[#24242D] bg-[#0A0A0C] px-3 py-2 text-sm text-[#F0F0F5]" />
            </div>
            <label className="flex items-center gap-2 text-xs text-[#8E8E9F]">
              <input type="checkbox" checked={editPrivate} onChange={(e) => setEditPrivate(e.target.checked)} className="h-4 w-4 accent-[#DFE104]" />
              Private account
            </label>
            <div className="flex justify-end gap-2 pt-2">
              <button type="button" onClick={() => setEditOpen(false)} className="rounded-xl border border-[#24242D] px-4 py-2 text-xs font-bold text-[#F0F0F5]">
                Cancel
              </button>
              <button type="submit" disabled={saving} className="rounded-xl bg-[#DFE104] px-5 py-2 text-xs font-extrabold text-[#0A0A0C] disabled:opacity-50">
                {saving ? 'Saving…' : 'Save Profile'}
              </button>
            </div>
          </form>
        </div>
      )}

      {/* Followers / Following Modal */}
      {followModal && (
        <div className="fixed inset-0 z-50 flex items-center justify-center bg-black/80 p-4" onClick={() => setFollowModal(null)}>
          <div onClick={(e) => e.stopPropagation()} className="w-full max-w-sm rounded-3xl border border-[#24242D] bg-[#141418] p-5">
            <div className="mb-3 flex items-center justify-between">
              <h3 className="text-base font-extrabold capitalize text-[#F0F0F5]">{followModal}</h3>
              <button type="button" onClick={() => setFollowModal(null)} aria-label="Close list" className="text-[#8E8E9F]">
                <X className="h-5 w-5" />
              </button>
            </div>
            <p className="py-6 text-center text-sm text-[#8E8E9F]">
              {followModal === 'followers'
                ? `${formatCount(user?.followersCount ?? 0)} followers synced from your DECKKNOB profile.`
                : `${formatCount(user?.followingCount ?? 0)} following synced from your DECKKNOB profile.`}
            </p>
          </div>
        </div>
      )}

      {/* Fullscreen Cover Viewer */}
      {coverViewerOpen && user?.coverImage && (
        <div className="fixed inset-0 z-50 flex items-center justify-center bg-black/95 p-4" onClick={() => setCoverViewerOpen(false)}>
          <button type="button" onClick={() => setCoverViewerOpen(false)} aria-label="Close cover viewer" className="absolute right-4 top-4 rounded-full bg-black/60 p-2 text-white">
            <X className="h-6 w-6" />
          </button>
          <img src={user.coverImage} alt="Cover full view" className="max-h-[85dvh] max-w-full rounded-2xl object-contain" />
        </div>
      )}

      {/* Fullscreen Avatar Viewer */}
      {avatarViewerOpen && user?.avatar && (
        <div className="fixed inset-0 z-50 flex items-center justify-center bg-black/95 p-4" onClick={() => setAvatarViewerOpen(false)}>
          <button type="button" onClick={() => setAvatarViewerOpen(false)} aria-label="Close avatar viewer" className="absolute right-4 top-4 rounded-full bg-black/60 p-2 text-white">
            <X className="h-6 w-6" />
          </button>
          <img src={user.avatar} alt="Profile photo full view" className="max-h-[85dvh] max-w-full rounded-2xl object-contain" />
        </div>
      )}

      {/* Story vs Profile Photo Action Menu (only shown when user has active story) */}
      {avatarChoiceOpen && (
        <div className="fixed inset-0 z-50 flex items-end justify-center bg-black/75 p-4 sm:items-center" onClick={() => setAvatarChoiceOpen(false)}>
          <div
            onClick={(e) => e.stopPropagation()}
            className="w-full max-w-xs space-y-2 rounded-3xl border border-[#24242D] bg-[#141418] p-4"
          >
            <div className="mb-1 flex items-center justify-between">
              <p className="text-sm font-extrabold text-[#F0F0F5]">@{user?.username}</p>
              <button type="button" onClick={() => setAvatarChoiceOpen(false)} aria-label="Close menu" className="text-[#8E8E9F]">
                <X className="h-4 w-4" />
              </button>
            </div>
            <button
              type="button"
              onClick={() => {
                setAvatarChoiceOpen(false);
                setStoryViewerOpen(true);
              }}
              className="flex w-full items-center gap-3 rounded-2xl bg-[#DFE104] px-4 py-3 text-sm font-black text-[#0A0A0C]"
            >
              <Play className="h-4 w-4 fill-current" />
              View Story ({activeStories.length})
            </button>
            {user?.avatar && (
              <button
                type="button"
                onClick={() => {
                  setAvatarChoiceOpen(false);
                  setAvatarViewerOpen(true);
                }}
                className="flex w-full items-center gap-3 rounded-2xl border border-[#24242D] bg-[#0A0A0C] px-4 py-3 text-sm font-bold text-[#F0F0F5] hover:border-[#DFE104]/50"
              >
                <User className="h-4 w-4 text-[#DFE104]" />
                View Profile Photo
              </button>
            )}
          </div>
        </div>
      )}

      {/* Profile Story Viewer */}
      {storyViewerOpen && activeStories.length > 0 && (
        <StoryViewerModal
          stories={activeStories}
          initialIndex={0}
          currentUser={authUser}
          onClose={() => setStoryViewerOpen(false)}
          onViewed={(story) => {
            if (authUser) firestoreService.markStoryViewed(story.id, authUser, story.authorId).catch(() => undefined);
          }}
          onDeleted={(storyId) => {
            setActiveStories((prev) => prev.filter((s) => s.id !== storyId));
          }}
        />
      )}
    </div>
  );
}

function EmptyTab({ icon, title, subtitle }: { icon: React.ReactNode; title: string; subtitle: string }) {
  return (
    <div className="rounded-2xl border border-[#24242D] bg-[#141418] px-6 py-12 text-center">
      <div className="mx-auto mb-3 flex w-fit items-center justify-center">{icon}</div>
      <p className="text-sm font-black tracking-wider text-[#F0F0F5]">{title}</p>
      <p className="mt-1 text-xs text-[#8E8E9F]">{subtitle}</p>
    </div>
  );
}

export default ProfilePage;
