import { Loader2, Plus, Trash2, X } from 'lucide-react';
import { useEffect, useState } from 'react';
import { useToast } from '../contexts/ToastContext';
import type { DeckKnobUser, StoryHighlight, StoryItem } from '../models/types';
import { firestoreService } from '../services/firestoreService';
import { StoryViewerModal } from './StoryViewerModal';

interface StoryHighlightsRowProps {
  ownerUid: string;
  isOwnProfile: boolean;
  currentUser: DeckKnobUser | null;
}

export function StoryHighlightsRow({ ownerUid, isOwnProfile, currentUser }: StoryHighlightsRowProps) {
  const { showToast } = useToast();
  const [highlights, setHighlights] = useState<StoryHighlight[]>([]);
  const [showCreate, setShowCreate] = useState(false);
  const [archive, setArchive] = useState<StoryItem[]>([]);
  const [loadingArchive, setLoadingArchive] = useState(false);
  const [selectedIds, setSelectedIds] = useState<string[]>([]);
  const [title, setTitle] = useState('');
  const [saving, setSaving] = useState(false);
  const [viewerStories, setViewerStories] = useState<StoryItem[] | null>(null);

  useEffect(() => {
    if (!ownerUid) return;
    let active = true;
    firestoreService.getHighlights(ownerUid).then((list) => {
      if (active) setHighlights(list);
    });
    return () => {
      active = false;
    };
  }, [ownerUid]);

  const openCreator = async () => {
    setShowCreate(true);
    setSelectedIds([]);
    setTitle('');
    setLoadingArchive(true);
    try {
      const list = await firestoreService.getArchivedStories(ownerUid);
      setArchive(list);
    } catch {
      setArchive([]);
    } finally {
      setLoadingArchive(false);
    }
  };

  const handleSave = async () => {
    if (!title.trim() || selectedIds.length === 0 || saving) return;
    setSaving(true);
    try {
      const cover = archive.find((s) => selectedIds.includes(s.id))?.mediaUrl ?? '';
      const created = await firestoreService.createHighlight({
        ownerId: ownerUid,
        title: title.trim(),
        coverUrl: cover,
        storyIds: selectedIds,
      });
      setHighlights((prev) => [created, ...prev]);
      setShowCreate(false);
      showToast('Highlight saved to your profile!', 'success');
    } catch {
      showToast('Could not save highlight.', 'error');
    } finally {
      setSaving(false);
    }
  };

  const handleOpenHighlight = async (hl: StoryHighlight) => {
    const stories = await firestoreService.getStoriesByIds(hl.storyIds);
    if (stories.length === 0) {
      showToast('No stories found in this highlight.', 'info');
      return;
    }
    setViewerStories(stories);
  };

  const handleDelete = async (hl: StoryHighlight) => {
    if (!window.confirm(`Delete highlight "${hl.title}"?`)) return;
    try {
      await firestoreService.deleteHighlight(hl.id);
      setHighlights((prev) => prev.filter((item) => item.id !== hl.id));
      showToast('Highlight deleted.', 'info');
    } catch {
      showToast('Could not delete highlight.', 'error');
    }
  };

  if (!isOwnProfile && highlights.length === 0) return null;

  return (
    <div className="mt-4">
      <div className="flex gap-3.5 overflow-x-auto pb-1">
        {isOwnProfile && (
          <button
            type="button"
            onClick={openCreator}
            className="flex shrink-0 flex-col items-center gap-1.5"
          >
            <div className="flex h-16 w-16 items-center justify-center rounded-full border border-dashed border-[#DFE104]/60 bg-[#141418] text-[#DFE104] transition hover:border-[#DFE104] hover:bg-[#DFE104]/10">
              <Plus className="h-6 w-6" />
            </div>
            <span className="max-w-[68px] truncate text-[11px] font-semibold text-[#B0B0C0]">New</span>
          </button>
        )}

        {highlights.map((hl) => (
          <div key={hl.id} className="group relative flex shrink-0 flex-col items-center gap-1.5">
            <button
              type="button"
              onClick={() => void handleOpenHighlight(hl)}
              className="flex h-16 w-16 items-center justify-center overflow-hidden rounded-full border-2 border-[#DFE104] bg-[#141418] p-0.5"
            >
              {hl.coverUrl ? (
                <img src={hl.coverUrl} alt={hl.title} className="h-full w-full rounded-full object-cover" />
              ) : (
                <span className="text-xs font-extrabold text-[#DFE104]">
                  {hl.title.slice(0, 2).toUpperCase()}
                </span>
              )}
            </button>
            {isOwnProfile && (
              <button
                type="button"
                aria-label={`Delete highlight ${hl.title}`}
                onClick={() => void handleDelete(hl)}
                className="absolute -right-0.5 -top-0.5 flex h-5 w-5 items-center justify-center rounded-full bg-black/80 text-red-400 opacity-0 transition group-hover:opacity-100"
              >
                <Trash2 className="h-3 w-3" />
              </button>
            )}
            <span className="max-w-[68px] truncate text-[11px] font-semibold text-[#F0F0F5]">
              {hl.title}
            </span>
          </div>
        ))}
      </div>

      {/* Create Highlight / Story Archive Modal */}
      {showCreate && (
        <div
          className="fixed inset-0 z-50 flex items-center justify-center bg-black/80 p-4 backdrop-blur-sm"
          onClick={() => setShowCreate(false)}
        >
          <div
            role="dialog"
            aria-label="Create Highlight"
            onClick={(e) => e.stopPropagation()}
            className="flex max-h-[85vh] w-full max-w-md flex-col rounded-2xl border border-[#24242D] bg-[#141418] p-5"
          >
            <div className="mb-3 flex items-center justify-between">
              <div>
                <h3 className="text-base font-extrabold text-[#F0F0F5]">Story Archive &amp; Highlights</h3>
                <p className="text-xs text-[#8E8E9F]">Expired 24h stories stay saved here for Highlights.</p>
              </div>
              <button
                type="button"
                onClick={() => setShowCreate(false)}
                aria-label="Close"
                className="rounded-full p-1 text-[#8E8E9F] hover:text-white"
              >
                <X className="h-5 w-5" />
              </button>
            </div>

            <input
              type="text"
              value={title}
              onChange={(e) => setTitle(e.target.value)}
              placeholder="Highlight title (e.g. Sets, Gigs, Backstage)"
              className="mb-3 rounded-xl border border-[#24242D] bg-[#0A0A0C] px-3.5 py-2.5 text-sm text-[#F0F0F5] placeholder-[#5A5A6A] focus:border-[#DFE104] focus:outline-none"
            />

            <div className="flex-1 overflow-y-auto">
              {loadingArchive ? (
                <div className="flex justify-center py-10">
                  <Loader2 className="h-6 w-6 animate-spin text-[#DFE104]" />
                </div>
              ) : archive.length === 0 ? (
                <p className="py-10 text-center text-sm text-[#8E8E9F]">
                  No stories in your archive yet.
                </p>
              ) : (
                <div className="grid grid-cols-3 gap-2">
                  {archive.map((s) => {
                    const picked = selectedIds.includes(s.id);
                    return (
                      <button
                        key={s.id}
                        type="button"
                        onClick={() =>
                          setSelectedIds((prev) =>
                            picked ? prev.filter((id) => id !== s.id) : [...prev, s.id]
                          )
                        }
                        className={`relative aspect-[3/4] overflow-hidden rounded-xl border-2 bg-black ${
                          picked ? 'border-[#DFE104]' : 'border-transparent'
                        }`}
                      >
                        {s.mediaType === 'video' ? (
                          <video src={s.mediaUrl} muted playsInline preload="metadata" className="h-full w-full object-cover" />
                        ) : (
                          <img src={s.mediaUrl} alt="Archived story" className="h-full w-full object-cover" />
                        )}
                        <span
                          className={`absolute right-1.5 top-1.5 flex h-5 w-5 items-center justify-center rounded-full text-[10px] font-black ${
                            picked ? 'bg-[#DFE104] text-[#0A0A0C]' : 'border border-white/60 bg-black/50 text-white'
                          }`}
                        >
                          {picked ? '✓' : ''}
                        </span>
                        {s.isArchived && (
                          <span className="absolute bottom-1 left-1 rounded bg-black/75 px-1.5 py-0.5 text-[9px] font-bold text-[#B0B0C0]">
                            Archived
                          </span>
                        )}
                      </button>
                    );
                  })}
                </div>
              )}
            </div>

            <button
              type="button"
              disabled={saving || !title.trim() || selectedIds.length === 0}
              onClick={() => void handleSave()}
              className="mt-4 w-full rounded-xl bg-[#DFE104] py-2.5 text-sm font-extrabold text-[#0A0A0C] disabled:opacity-40"
            >
              {saving ? 'Saving…' : `Save Highlight (${selectedIds.length})`}
            </button>
          </div>
        </div>
      )}

      {viewerStories && (
        <StoryViewerModal
          stories={viewerStories}
          initialIndex={0}
          currentUser={currentUser}
          onClose={() => setViewerStories(null)}
          onViewed={() => undefined}
        />
      )}
    </div>
  );
}
