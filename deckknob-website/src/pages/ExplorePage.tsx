import { ChevronRight, Search, X } from 'lucide-react';
import { useEffect, useState } from 'react';
import { useNavigate } from 'react-router-dom';
import { ChristmasPageHeader } from '../components/ChristmasThemeOverlay';
import { DECKKNOB_GENRES, type DeckKnobUser } from '../models/types';
import { firestoreService } from '../services/firestoreService';
import { useAuthStore } from '../stores/authStore';
import { useUIStore } from '../stores/uiStore';

export function ExplorePage() {
  const [query, setQuery] = useState('');
  const [results, setResults] = useState<DeckKnobUser[]>([]);
  const [searching, setSearching] = useState(false);
  const currentUser = useAuthStore((s) => s.user);
  const setSelectedGenre = useUIStore((s) => s.setSelectedGenre);
  const navigate = useNavigate();

  useEffect(() => {
    let cancelled = false;
    const trimmed = query.trim();
    const timer = window.setTimeout(async () => {
      setSearching(true);
      try {
        const list = await firestoreService.searchUsers(trimmed);
        if (!cancelled) {
          setResults(list.filter((u) => u.uid !== currentUser?.uid));
        }
      } finally {
        if (!cancelled) setSearching(false);
      }
    }, trimmed ? 200 : 0);
    return () => {
      cancelled = true;
      window.clearTimeout(timer);
    };
  }, [query, currentUser?.uid]);

  return (
    <div className="mx-auto max-w-3xl space-y-6 px-4 py-5">
      <ChristmasPageHeader
        eyebrow="Winter Festival Discovery"
        title="Search"
        subtitle="Find DJs, creators, cities, or genres instantly."
      />

      <div className="relative">
        <Search className="pointer-events-none absolute left-3.5 top-3.5 h-5 w-5 text-[#D8B46A]" />
        <input
          type="search"
          value={query}
          onChange={(e) => setQuery(e.target.value)}
          placeholder="Search name, @username, city, or genre..."
          autoFocus
          className="dk-xmas-card w-full rounded-2xl border border-[#D8B46A]/25 py-3 pl-11 pr-10 text-[#FFF8EE] placeholder-[#6B6E7E] focus:border-[#DFE104] focus:outline-none focus:ring-2 focus:ring-[#DFE104]/20"
        />
        {query && (
          <button
            type="button"
            onClick={() => setQuery('')}
            aria-label="Clear search"
            className="absolute right-3 top-3 rounded-full p-0.5 text-[#8E8E9F] hover:text-white"
          >
            <X className="h-5 w-5" />
          </button>
        )}
      </div>

      {searching && <p className="text-xs text-[#8E8E9F]">Searching…</p>}

      {!searching && results.length > 0 && (
        <div className="space-y-2">
          <h2 className="text-xs font-bold uppercase tracking-wider text-[#8E8E9F]">
            {query.trim() ? 'Results' : 'Suggested DJs & Accounts'}
          </h2>
          {results.slice(0, query.trim() ? 30 : 12).map((u) => (
            <button
              key={u.uid}
              type="button"
              onClick={() => navigate(`/profile/${u.uid}`)}
              className="flex w-full items-center justify-between rounded-2xl border border-[#24242D] bg-[#141418] p-3 text-left transition hover:border-[#DFE104]/60"
            >
              <div className="flex min-w-0 items-center gap-3">
                {u.avatar ? (
                  <img
                    src={u.avatar}
                    alt={u.displayName}
                    className="h-11 w-11 shrink-0 rounded-full object-cover ring-1 ring-[#DFE104]/30"
                    onError={(e) => {
                      e.currentTarget.style.display = 'none';
                    }}
                  />
                ) : (
                  <div className="flex h-11 w-11 shrink-0 items-center justify-center rounded-full bg-[#1E1E26] text-xs font-extrabold text-[#DFE104] ring-1 ring-[#DFE104]/30">
                    {(u.displayName || u.username).slice(0, 2).toUpperCase()}
                  </div>
                )}
                <div className="min-w-0">
                  <p className="truncate text-sm font-bold text-[#F0F0F5]">{u.displayName}</p>
                  <p className="truncate text-xs text-[#8E8E9F]">
                    @{u.username}
                    {u.city ? ` · ${u.city}` : ''}
                    {u.genres?.[0] ? ` · ${u.genres[0]}` : ''}
                  </p>
                </div>
              </div>
              <div className="flex shrink-0 items-center gap-2">
                <span className="rounded-full bg-[#DFE104]/15 px-2.5 py-1 text-[11px] font-bold uppercase text-[#DFE104]">
                  {u.role}
                </span>
                <ChevronRight className="h-4 w-4 text-[#5A5A6A]" />
              </div>
            </button>
          ))}
        </div>
      )}

      {!searching && query.trim() && results.length === 0 && (
        <p className="rounded-2xl border border-[#24242D] bg-[#141418] p-6 text-center text-sm text-[#8E8E9F]">
          No profiles found for &ldquo;{query}&rdquo;.
        </p>
      )}

      <div>
        <h2 className="mb-3 text-xs font-bold uppercase tracking-wider text-[#8E8E9F]">Browse Genres</h2>
        <div className="grid grid-cols-2 gap-3 sm:grid-cols-3">
          {DECKKNOB_GENRES.filter((g) => g !== 'All').map((genre) => (
            <button
              key={genre}
              type="button"
              onClick={() => {
                setSelectedGenre(genre);
                navigate('/');
              }}
              className="rounded-2xl border border-[#24242D] bg-[#141418] px-4 py-5 text-left text-sm font-bold text-[#F0F0F5] transition hover:border-[#DFE104]/60 hover:text-[#DFE104]"
            >
              {genre}
            </button>
          ))}
        </div>
      </div>
    </div>
  );
}
export default ExplorePage;
