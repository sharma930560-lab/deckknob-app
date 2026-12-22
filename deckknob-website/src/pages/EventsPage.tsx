import { Calendar, Edit, MapPin, MoreVertical, Plus, Search, Share2, Trash2, Users, X } from 'lucide-react';
import { useEffect, useState, type FormEvent } from 'react';
import { ChristmasPageHeader } from '../components/ChristmasThemeOverlay';
import { useToast } from '../contexts/ToastContext';
import { DECKKNOB_GENRES, type EventItem } from '../models/types';
import { firestoreService } from '../services/firestoreService';
import { useAuthStore } from '../stores/authStore';
import { isEventExpired } from '../utilities/validation';

export function EventsPage() {
  const user = useAuthStore((s) => s.user);
  const { showToast } = useToast();

  const [events, setEvents] = useState<EventItem[]>([]);
  const [searchQuery, setSearchQuery] = useState('');
  const [selectedGenre, setSelectedGenre] = useState('All');
  const [rsvpIds, setRsvpIds] = useState<Set<string>>(new Set());

  const [createOpen, setCreateOpen] = useState(false);
  const [editing, setEditing] = useState<EventItem | null>(null);
  const [deleting, setDeleting] = useState<EventItem | null>(null);
  const [menuEventId, setMenuEventId] = useState<string | null>(null);

  const [title, setTitle] = useState('');
  const [venue, setVenue] = useState('');
  const [city, setCity] = useState('');
  const [genre, setGenre] = useState('Techno');
  const [description, setDescription] = useState('');
  const [dateInput, setDateInput] = useState('');
  const [ticketUrl, setTicketUrl] = useState('');
  const [saving, setSaving] = useState(false);

  useEffect(() => firestoreService.subscribeEvents(setEvents), []);

  const visible = events.filter((ev) => {
    const expired = isEventExpired(ev.endsAtMs, ev.startsAtMs);
    if (expired && ev.createdBy !== user?.uid) return false;
    if (selectedGenre !== 'All' && ev.genre.toLowerCase() !== selectedGenre.toLowerCase()) return false;
    const q = searchQuery.trim().toLowerCase();
    if (!q) return true;
    return (
      ev.title.toLowerCase().includes(q) ||
      ev.venue.toLowerCase().includes(q) ||
      ev.city.toLowerCase().includes(q)
    );
  });

  const openCreate = () => {
    setEditing(null);
    setTitle('');
    setVenue('');
    setCity('');
    setGenre('Techno');
    setDescription('');
    setDateInput('');
    setTicketUrl('');
    setCreateOpen(true);
  };

  const openEdit = (ev: EventItem) => {
    setEditing(ev);
    setTitle(ev.title);
    setVenue(ev.venue);
    setCity(ev.city);
    setGenre(ev.genre || 'Techno');
    setDescription(ev.description);
    setTicketUrl('');
    setCreateOpen(true);
  };

  const handleSave = async (e: FormEvent) => {
    e.preventDefault();
    if (!title.trim() || !venue.trim()) {
      showToast('Event title and venue are required.', 'error');
      return;
    }
    if (!user) return;
    setSaving(true);
    try {
      if (editing) {
        await firestoreService.updateEvent(editing.id, { title, venue, city, genre, description });
        showToast('Event updated.', 'success');
      } else {
        const startsAt = dateInput ? new Date(dateInput) : new Date(Date.now() + 24 * 3600_000);
        await firestoreService.createEvent({
          user,
          title,
          venue,
          city,
          genre,
          description,
          startsAt,
          ticketUrl,
        });
        showToast('Event published.', 'success');
      }
      setCreateOpen(false);
    } catch (err) {
      showToast(err instanceof Error ? err.message : 'Failed to save event.', 'error');
    } finally {
      setSaving(false);
    }
  };

  const handleDelete = async () => {
    if (!deleting) return;
    try {
      await firestoreService.deleteEvent(deleting.id);
      showToast('Event deleted.', 'success');
    } catch {
      showToast('Could not delete event.', 'error');
    } finally {
      setDeleting(null);
    }
  };

  const toggleRsvp = async (ev: EventItem) => {
    const next = !rsvpIds.has(ev.id);
    setRsvpIds((prev) => {
      const copy = new Set(prev);
      if (next) copy.add(ev.id);
      else copy.delete(ev.id);
      return copy;
    });
    if (user) {
      await firestoreService.toggleEventRsvp(ev.id, user.uid, next).catch(() => {
        showToast('Could not update RSVP.', 'error');
      });
    }
  };

  const handleShare = async (ev: EventItem) => {
    const url = `${window.location.origin}/events?id=${ev.id}`;
    try {
      if (navigator.share) await navigator.share({ title: ev.title, url });
      else {
        await navigator.clipboard.writeText(url);
        showToast('Event link copied.', 'success');
      }
    } catch {
      // dismissed
    }
  };

  return (
    <div className="mx-auto max-w-4xl space-y-5 px-4 py-5">
      <ChristmasPageHeader
        eyebrow="Winter Festival Season"
        title="LIVE EVENTS"
        subtitle="Club nights, winter sets, and DJ showcases."
        imageUrl="/assets/christmas-events-bg.jpg"
        rightSlot={
          <button
            type="button"
            onClick={openCreate}
            className="inline-flex items-center gap-1.5 rounded-xl bg-[#DFE104] px-4 py-2.5 text-xs font-black text-[#0A0A0C] shadow-[0_6px_18px_rgba(223,225,4,0.28)]"
          >
            <Plus className="h-4 w-4" />
            HOST AN EVENT
          </button>
        }
      />

      {/* Search + Genre Filters */}
      <div className="space-y-3">
        <div className="relative">
          <Search className="pointer-events-none absolute left-3.5 top-3 h-4 w-4 text-[#5A5A6A]" />
          <input
            type="search"
            value={searchQuery}
            onChange={(e) => setSearchQuery(e.target.value)}
            placeholder="Search events, venues, or cities..."
            className="w-full rounded-xl border border-[#24242D] bg-[#141418] py-2.5 pl-10 pr-4 text-sm text-[#F0F0F5] placeholder-[#5A5A6A] focus:border-[#DFE104] focus:outline-none"
          />
        </div>
        <div className="no-scrollbar flex gap-2 overflow-x-auto pb-1">
          {DECKKNOB_GENRES.map((g) => (
            <button
              key={g}
              type="button"
              onClick={() => setSelectedGenre(g)}
              className={`shrink-0 rounded-full border px-3 py-1 text-[11px] font-black uppercase ${
                selectedGenre === g
                  ? 'border-[#DFE104] bg-[#DFE104] text-[#0A0A0C]'
                  : 'border-[#24242D] bg-[#141418] text-[#8E8E9F]'
              }`}
            >
              {g}
            </button>
          ))}
        </div>
      </div>

      {visible.length === 0 ? (
        <div className="rounded-2xl border border-[#24242D] bg-[#141418] p-10 text-center">
          <Calendar className="mx-auto mb-3 h-8 w-8 text-[#DFE104]" />
          <p className="font-bold text-[#F0F0F5]">No active events</p>
          <p className="mt-1 text-sm text-[#8E8E9F]">
            Expired events are hidden publicly while remaining visible only to their creator.
          </p>
        </div>
      ) : (
        <div className="grid gap-4 sm:grid-cols-2">
          {visible.map((ev) => {
            const attending = rsvpIds.has(ev.id);
            const expired = isEventExpired(ev.endsAtMs, ev.startsAtMs);
            const isOwner = Boolean(user && ev.createdBy === user.uid);
            return (
              <article key={ev.id} className="overflow-hidden rounded-2xl border border-[#24242D] bg-[#141418]">
                {ev.coverUrl && (
                  <img src={ev.coverUrl} alt={ev.title} className="h-44 w-full object-cover" loading="lazy" />
                )}
                <div className="space-y-3 p-4">
                  <div>
                    <div className="flex items-start justify-between gap-2">
                      <h2 className="font-bold text-[#F0F0F5]">
                        {expired && isOwner ? `${ev.title} (Expired • Only visible to you)` : ev.title}
                      </h2>
                      <div className="relative shrink-0">
                        <button
                          type="button"
                          onClick={() => setMenuEventId(menuEventId === ev.id ? null : ev.id)}
                          aria-label="Event options"
                          className="rounded-full p-1.5 text-[#8E8E9F] hover:bg-[#1E1E26] hover:text-[#F0F0F5]"
                        >
                          <MoreVertical className="h-4 w-4" />
                        </button>
                        {menuEventId === ev.id && (
                          <div className="absolute right-0 top-9 z-20 w-44 rounded-xl border border-[#24242D] bg-[#0D0D10] p-1.5 shadow-xl">
                            <button
                              type="button"
                              onClick={() => {
                                setMenuEventId(null);
                                void handleShare(ev);
                              }}
                              className="flex w-full items-center gap-2 rounded-lg px-3 py-2 text-xs font-semibold text-[#F0F0F5] hover:bg-[#1E1E26]"
                            >
                              <Share2 className="h-3.5 w-3.5" />
                              Copy link
                            </button>
                            {isOwner && (
                              <>
                                <button
                                  type="button"
                                  onClick={() => {
                                    setMenuEventId(null);
                                    openEdit(ev);
                                  }}
                                  className="flex w-full items-center gap-2 rounded-lg px-3 py-2 text-xs font-semibold text-[#F0F0F5] hover:bg-[#1E1E26]"
                                >
                                  <Edit className="h-3.5 w-3.5" />
                                  Edit event
                                </button>
                                <button
                                  type="button"
                                  onClick={() => {
                                    setMenuEventId(null);
                                    setDeleting(ev);
                                  }}
                                  className="flex w-full items-center gap-2 rounded-lg px-3 py-2 text-xs font-semibold text-[#FF453A] hover:bg-[#2A1111]"
                                >
                                  <Trash2 className="h-3.5 w-3.5" />
                                  Delete event
                                </button>
                              </>
                            )}
                          </div>
                        )}
                      </div>
                    </div>
                    <p className="mt-1 flex items-center gap-1.5 text-xs text-[#8E8E9F]">
                      <MapPin className="h-3.5 w-3.5" />
                      {ev.venue || 'Venue TBA'}
                      {ev.city ? ` • ${ev.city}` : ''}
                    </p>
                    <p className="mt-1 text-xs font-semibold text-[#DFE104]">
                      {expired ? 'EXPIRED • ' : ''}
                      {new Date(ev.startsAtMs).toLocaleString()}
                    </p>
                  </div>

                  {ev.description && (
                    <p className="line-clamp-2 text-xs text-[#C7C7D4]">{ev.description}</p>
                  )}

                  <div className="flex items-center justify-between pt-1">
                    <span className="inline-flex items-center gap-1 text-xs text-[#8E8E9F]">
                      <Users className="h-3.5 w-3.5" />
                      {ev.attendeesCount + (attending ? 1 : 0)} going
                    </span>
                    <button
                      type="button"
                      onClick={() => toggleRsvp(ev)}
                      className={`rounded-xl border px-3.5 py-2 text-xs font-black ${
                        attending
                          ? 'border-[#DFE104] bg-[#27272A] text-[#DFE104]'
                          : 'border-transparent bg-[#DFE104] text-[#0A0A0C]'
                      }`}
                    >
                      {attending ? 'GOING ✓' : 'RSVP'}
                    </button>
                  </div>
                </div>
              </article>
            );
          })}
        </div>
      )}

      {/* Create / Edit Event Modal */}
      {createOpen && (
        <div className="fixed inset-0 z-50 flex items-center justify-center bg-black/80 p-4 pt-safe pb-safe" onClick={() => setCreateOpen(false)}>
          <form
            onSubmit={handleSave}
            onClick={(e) => e.stopPropagation()}
            className="scroll-touch max-h-[88dvh] w-full max-w-lg space-y-3 overflow-y-auto rounded-3xl border border-[#24242D] bg-[#141418] p-5"
          >
            <div className="flex items-center justify-between">
              <h2 className="text-base font-black text-[#F0F0F5]">
                {editing ? 'EDIT EVENT' : 'CREATE EVENT'}
              </h2>
              <button type="button" onClick={() => setCreateOpen(false)} aria-label="Close event modal" className="text-[#8E8E9F]">
                <X className="h-5 w-5" />
              </button>
            </div>
            <input type="text" value={title} onChange={(e) => setTitle(e.target.value)} placeholder="Event title *" className="w-full rounded-xl border border-[#24242D] bg-[#0A0A0C] px-3.5 py-2.5 text-[#F0F0F5]" />
            <div className="grid gap-3 sm:grid-cols-2">
              <input type="text" value={venue} onChange={(e) => setVenue(e.target.value)} placeholder="Venue *" className="w-full rounded-xl border border-[#24242D] bg-[#0A0A0C] px-3.5 py-2.5 text-[#F0F0F5]" />
              <input type="text" value={city} onChange={(e) => setCity(e.target.value)} placeholder="City" className="w-full rounded-xl border border-[#24242D] bg-[#0A0A0C] px-3.5 py-2.5 text-[#F0F0F5]" />
            </div>
            {!editing && (
              <input type="datetime-local" value={dateInput} onChange={(e) => setDateInput(e.target.value)} className="w-full rounded-xl border border-[#24242D] bg-[#0A0A0C] px-3.5 py-2.5 text-[#F0F0F5]" />
            )}
            <select aria-label="Event genre" value={genre} onChange={(e) => setGenre(e.target.value)} className="w-full rounded-xl border border-[#24242D] bg-[#0A0A0C] px-3 py-2.5 text-[#F0F0F5]">
              {DECKKNOB_GENRES.filter((g) => g !== 'All').map((g) => (
                <option key={g} value={g}>{g}</option>
              ))}
            </select>
            <textarea rows={3} value={description} onChange={(e) => setDescription(e.target.value)} placeholder="Lineup & Description..." className="w-full rounded-xl border border-[#24242D] bg-[#0A0A0C] px-3.5 py-2.5 text-[#F0F0F5]" />
            {!editing && (
              <input type="url" value={ticketUrl} onChange={(e) => setTicketUrl(e.target.value)} placeholder="Ticket / RSVP URL (Optional)" className="w-full rounded-xl border border-[#24242D] bg-[#0A0A0C] px-3.5 py-2.5 text-[#F0F0F5]" />
            )}
            <div className="flex justify-end gap-2 pt-2">
              <button type="button" onClick={() => setCreateOpen(false)} className="rounded-xl border border-[#24242D] px-4 py-2 text-xs font-bold text-[#F0F0F5]">Cancel</button>
              <button type="submit" disabled={saving} className="rounded-xl bg-[#DFE104] px-5 py-2 text-xs font-black text-[#0A0A0C] disabled:opacity-50">
                {saving ? 'Saving…' : editing ? 'Save Changes' : 'Publish Event'}
              </button>
            </div>
          </form>
        </div>
      )}

      {/* Delete Confirmation */}
      {deleting && (
        <div className="fixed inset-0 z-50 flex items-center justify-center bg-black/80 p-4" onClick={() => setDeleting(null)}>
          <div onClick={(e) => e.stopPropagation()} className="w-full max-w-sm space-y-4 rounded-3xl border border-[#24242D] bg-[#141418] p-5 text-center">
            <h3 className="text-base font-black text-[#F0F0F5]">Delete Event?</h3>
            <p className="text-sm text-[#8E8E9F]">Delete &ldquo;{deleting.title}&rdquo; permanently?</p>
            <div className="flex justify-center gap-3">
              <button type="button" onClick={() => setDeleting(null)} className="rounded-xl border border-[#24242D] px-4 py-2 text-xs font-bold text-[#F0F0F5]">Cancel</button>
              <button type="button" onClick={handleDelete} className="rounded-xl bg-[#FF453A] px-4 py-2 text-xs font-bold text-white">Delete</button>
            </div>
          </div>
        </div>
      )}
    </div>
  );
}
export default EventsPage;
