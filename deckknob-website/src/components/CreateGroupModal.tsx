import { Check, Loader2, Search, Users, X } from 'lucide-react';
import { useEffect, useState, type FormEvent } from 'react';
import { useToast } from '../contexts/ToastContext';
import type { DeckKnobUser } from '../models/types';
import { firestoreService } from '../services/firestoreService';
import { useAuthStore } from '../stores/authStore';

interface CreateGroupModalProps {
  open: boolean;
  onClose: () => void;
  onCreated: (conversationId: string) => void;
}

export function CreateGroupModal({ open, onClose, onCreated }: CreateGroupModalProps) {
  const user = useAuthStore((s) => s.user);
  const { showToast } = useToast();
  const [name, setName] = useState('');
  const [memberQuery, setMemberQuery] = useState('');
  const [candidates, setCandidates] = useState<DeckKnobUser[]>([]);
  const [selectedMembers, setSelectedMembers] = useState<DeckKnobUser[]>([]);
  const [loadingUsers, setLoadingUsers] = useState(false);
  const [disappearing, setDisappearing] = useState(false);
  const [creating, setCreating] = useState(false);

  useEffect(() => {
    if (!open || !firestoreService.isReady()) return;
    let cancelled = false;
    const timer = window.setTimeout(async () => {
      setLoadingUsers(true);
      try {
        const list = await firestoreService.searchUsers(memberQuery);
        if (!cancelled) {
          setCandidates(list.filter((u) => u.uid !== user?.uid));
        }
      } catch {
        if (!cancelled) setCandidates([]);
      } finally {
        if (!cancelled) setLoadingUsers(false);
      }
    }, memberQuery.trim() ? 220 : 0);
    return () => {
      cancelled = true;
      window.clearTimeout(timer);
    };
  }, [open, memberQuery, user?.uid]);

  if (!open) return null;

  const toggleMember = (u: DeckKnobUser) => {
    setSelectedMembers((prev) =>
      prev.some((m) => m.uid === u.uid) ? prev.filter((m) => m.uid !== u.uid) : [...prev, u]
    );
  };

  const handleSubmit = async (e: FormEvent) => {
    e.preventDefault();
    if (!name.trim()) {
      showToast('Enter a group name.', 'error');
      return;
    }
    if (!user || !firestoreService.isReady()) {
      showToast('Sign in to create groups.', 'error');
      return;
    }
    setCreating(true);
    try {
      const id = await firestoreService.createGroupConversation({
        creator: user,
        name: name.trim(),
        memberIds: selectedMembers.map((m) => m.uid),
        disappearingEnabled: disappearing,
      });
      showToast('Group created.', 'success');
      setName('');
      setMemberQuery('');
      setSelectedMembers([]);
      onCreated(id);
      onClose();
    } catch (err) {
      showToast(err instanceof Error ? err.message : 'Failed to create group.', 'error');
    } finally {
      setCreating(false);
    }
  };

  return (
    <div className="fixed inset-0 z-50 flex items-center justify-center bg-black/80 p-4 pt-safe pb-safe" onClick={onClose}>
      <form
        onSubmit={handleSubmit}
        onClick={(e) => e.stopPropagation()}
        className="flex max-h-[88dvh] w-full max-w-md flex-col gap-3 rounded-3xl border border-[#24242D] bg-[#141418] p-5"
      >
        <div className="flex items-center justify-between">
          <h2 className="inline-flex items-center gap-2 text-base font-extrabold text-[#F0F0F5]">
            <Users className="h-5 w-5 text-[#DFE104]" />
            New Group Chat
          </h2>
          <button
            type="button"
            onClick={onClose}
            aria-label="Close group dialog"
            className="touch-target flex items-center justify-center text-[#8E8E9F] hover:text-white"
          >
            <X className="h-5 w-5" />
          </button>
        </div>

        <input
          type="text"
          value={name}
          onChange={(e) => setName(e.target.value)}
          placeholder="Group name (e.g. Warehouse Crew)"
          className="w-full rounded-xl border border-[#24242D] bg-[#0A0A0C] px-3.5 py-2.5 text-sm text-[#F0F0F5] placeholder-[#5A5A6A] focus:border-[#DFE104] focus:outline-none"
        />

        {/* Selected Member Chips */}
        {selectedMembers.length > 0 && (
          <div className="flex flex-wrap gap-1.5">
            {selectedMembers.map((m) => (
              <button
                key={m.uid}
                type="button"
                onClick={() => toggleMember(m)}
                className="inline-flex items-center gap-1 rounded-full bg-[#DFE104]/15 px-2.5 py-1 text-xs font-bold text-[#DFE104] hover:bg-[#DFE104]/25"
              >
                @{m.username}
                <X className="h-3 w-3" />
              </button>
            ))}
          </div>
        )}

        {/* Search Friends by Name or Username */}
        <div className="relative">
          <Search className="pointer-events-none absolute left-3 top-1/2 h-4 w-4 -translate-y-1/2 text-[#5A5A6A]" />
          <input
            type="search"
            value={memberQuery}
            onChange={(e) => setMemberQuery(e.target.value)}
            placeholder="Search people by name or @username..."
            className="w-full rounded-xl border border-[#24242D] bg-[#0A0A0C] py-2.5 pl-9 pr-3 text-sm text-[#F0F0F5] placeholder-[#5A5A6A] focus:border-[#DFE104] focus:outline-none"
          />
        </div>

        <div className="min-h-[140px] max-h-56 flex-1 space-y-1 overflow-y-auto rounded-2xl border border-[#24242D] bg-[#0A0A0C] p-1.5">
          {loadingUsers ? (
            <div className="flex items-center justify-center py-8">
              <Loader2 className="h-5 w-5 animate-spin text-[#DFE104]" />
            </div>
          ) : candidates.length === 0 ? (
            <p className="py-8 text-center text-xs text-[#8E8E9F]">No matching users found.</p>
          ) : (
            candidates.map((u) => {
              const selected = selectedMembers.some((m) => m.uid === u.uid);
              return (
                <button
                  key={u.uid}
                  type="button"
                  onClick={() => toggleMember(u)}
                  className={`flex w-full items-center justify-between rounded-xl px-2.5 py-2 text-left transition ${
                    selected ? 'bg-[#DFE104]/10' : 'hover:bg-[#1E1E26]'
                  }`}
                >
                  <div className="flex min-w-0 items-center gap-2.5">
                    {u.avatar ? (
                      <img src={u.avatar} alt={u.displayName} className="h-9 w-9 shrink-0 rounded-full object-cover" />
                    ) : (
                      <div className="flex h-9 w-9 shrink-0 items-center justify-center rounded-full bg-[#1E1E26] text-xs font-extrabold text-[#DFE104]">
                        {(u.displayName || u.username).slice(0, 2).toUpperCase()}
                      </div>
                    )}
                    <div className="min-w-0">
                      <p className="truncate text-sm font-bold text-[#F0F0F5]">{u.displayName}</p>
                      <p className="truncate text-xs text-[#8E8E9F]">@{u.username}</p>
                    </div>
                  </div>
                  <div
                    className={`flex h-5 w-5 shrink-0 items-center justify-center rounded-full border ${
                      selected
                        ? 'border-[#DFE104] bg-[#DFE104] text-[#0A0A0C]'
                        : 'border-[#3F3F46] bg-transparent'
                    }`}
                  >
                    {selected && <Check className="h-3.5 w-3.5 stroke-[3]" />}
                  </div>
                </button>
              );
            })
          )}
        </div>

        <label className="flex items-center gap-2 text-xs text-[#8E8E9F]">
          <input
            type="checkbox"
            checked={disappearing}
            onChange={(e) => setDisappearing(e.target.checked)}
            className="h-4 w-4 accent-[#DFE104]"
          />
          Enable disappearing messages mode
        </label>

        <button
          type="submit"
          disabled={creating}
          className="touch-target w-full rounded-xl bg-[#DFE104] py-3 text-sm font-extrabold text-[#0A0A0C] disabled:opacity-40"
        >
          {creating
            ? 'Creating…'
            : selectedMembers.length > 0
              ? `Create Group (${selectedMembers.length} added)`
              : 'Create Group'}
        </button>
      </form>
    </div>
  );
}
