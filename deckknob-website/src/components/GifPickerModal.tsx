import { useEffect, useRef, useState } from 'react';
import { Link2, Loader2, Search, Send, Upload, X } from 'lucide-react';
import { uploadMediaToCloudinary } from '../services/mediaUpload';

interface GifItem {
  id: string;
  title: string;
  previewUrl: string;
  fullUrl: string;
}

interface GifPickerModalProps {
  open: boolean;
  onClose: () => void;
  onSelectGif?: (gifUrl: string) => void;
}

const GIPHY_KEY = (import.meta.env.VITE_GIPHY_API_KEY ?? '').trim();
const TENOR_KEY = (import.meta.env.VITE_TENOR_API_KEY ?? '').trim();
const CATEGORIES = ['Trending', 'DJ', 'Party', 'Fire', 'Hype', 'Dance'];

/**
 * Cross-platform GIF Picker supporting:
 * 1. GIPHY / Google Tenor API search (when VITE_GIPHY_API_KEY or VITE_TENOR_API_KEY is set)
 * 2. Direct HTTPS GIF URL paste (Google / Tenor / GIPHY copy-link)
 * 3. Free GIF / animated WebP upload via Cloudinary
 */
export function GifPickerModal({ open, onClose, onSelectGif }: GifPickerModalProps) {
  const [query, setQuery] = useState('');
  const [gifs, setGifs] = useState<GifItem[]>([]);
  const [loading, setLoading] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const [gifUrl, setGifUrl] = useState('');
  const [uploading, setUploading] = useState(false);
  const fileRef = useRef<HTMLInputElement>(null);

  const hasApiKey = Boolean(GIPHY_KEY || TENOR_KEY);

  useEffect(() => {
    if (!open || !hasApiKey) return;
    let cancelled = false;
    const timer = setTimeout(async () => {
      setLoading(true);
      setError(null);
      try {
        const clean = query.trim();
        let results: GifItem[] = [];
        if (GIPHY_KEY) {
          const endpoint = clean
            ? `https://api.giphy.com/v1/gifs/search?api_key=${encodeURIComponent(GIPHY_KEY)}&q=${encodeURIComponent(clean)}&limit=18&rating=pg-13`
            : `https://api.giphy.com/v1/gifs/trending?api_key=${encodeURIComponent(GIPHY_KEY)}&limit=18&rating=pg-13`;
          const res = await fetch(endpoint);
          if (!res.ok) throw new Error(`GIPHY HTTP ${res.status}`);
          const data = await res.json();
          results = (data.data ?? [])
            .map((item: { id: string; title?: string; images?: { original?: { url?: string }; fixed_width_small?: { url?: string } } }) => ({
              id: item.id,
              title: item.title ?? 'GIF',
              previewUrl: item.images?.fixed_width_small?.url ?? item.images?.original?.url ?? '',
              fullUrl: item.images?.original?.url ?? '',
            }))
            .filter((g: GifItem) => Boolean(g.fullUrl));
        } else if (TENOR_KEY) {
          const endpoint = clean
            ? `https://tenor.googleapis.com/v2/search?key=${encodeURIComponent(TENOR_KEY)}&q=${encodeURIComponent(clean)}&limit=18&media_filter=gif,tinygif`
            : `https://tenor.googleapis.com/v2/featured?key=${encodeURIComponent(TENOR_KEY)}&limit=18&media_filter=gif,tinygif`;
          const res = await fetch(endpoint);
          if (!res.ok) throw new Error(`Tenor HTTP ${res.status}`);
          const data = await res.json();
          results = (data.results ?? [])
            .map((item: { id: string; content_description?: string; media_formats?: { gif?: { url?: string }; tinygif?: { url?: string } } }) => ({
              id: item.id,
              title: item.content_description ?? 'GIF',
              previewUrl: item.media_formats?.tinygif?.url ?? item.media_formats?.gif?.url ?? '',
              fullUrl: item.media_formats?.gif?.url ?? '',
            }))
            .filter((g: GifItem) => Boolean(g.fullUrl));
        }
        if (!cancelled) setGifs(results);
      } catch (err) {
        if (!cancelled) setError(err instanceof Error ? err.message : 'Unable to load GIFs.');
      } finally {
        if (!cancelled) setLoading(false);
      }
    }, 250);
    return () => {
      cancelled = true;
      clearTimeout(timer);
    };
  }, [open, query, hasApiKey]);

  if (!open) return null;

  const trimmedUrl = gifUrl.trim();
  const isValidUrl = trimmedUrl.startsWith('https://');

  const handleUpload = async (file: File) => {
    setUploading(true);
    setError(null);
    try {
      const uploadedUrl = await uploadMediaToCloudinary(file, 'posts');
      if (onSelectGif) {
        onSelectGif(uploadedUrl);
        setGifUrl('');
        onClose();
      } else {
        setGifUrl(uploadedUrl);
      }
    } catch (err) {
      setError(err instanceof Error ? err.message : 'GIF upload failed.');
    } finally {
      setUploading(false);
    }
  };

  const handleSendUrl = () => {
    if (!isValidUrl || !onSelectGif) return;
    onSelectGif(trimmedUrl);
    setGifUrl('');
    onClose();
  };

  return (
    <div className="fixed inset-0 z-50 flex items-center justify-center bg-black/80 p-4" onClick={onClose}>
      <div
        onClick={(e) => e.stopPropagation()}
        className="w-full max-w-md space-y-3 rounded-3xl border border-[#24242D] bg-[#141418] p-5"
      >
        <div className="flex items-center justify-between">
          <h3 className="text-base font-extrabold text-[#F0F0F5]">Send a GIF</h3>
          <button type="button" onClick={onClose} aria-label="Close GIF picker" className="text-[#8E8E9F] hover:text-white">
            <X className="h-5 w-5" />
          </button>
        </div>

        {hasApiKey && (
          <>
            <div className="relative">
              <Search className="pointer-events-none absolute left-3 top-1/2 h-4 w-4 -translate-y-1/2 text-[#8E8E9F]" />
              <input
                type="text"
                value={query}
                onChange={(e) => setQuery(e.target.value)}
                placeholder="Search GIFs..."
                className="w-full rounded-xl border border-[#24242D] bg-[#0A0A0C] py-2 pl-9 pr-3 text-sm text-[#F0F0F5] placeholder-[#5A5A6A] focus:border-[#DFE104] focus:outline-none"
              />
            </div>

            <div className="flex flex-wrap gap-1.5">
              {CATEGORIES.map((cat) => {
                const active = (cat === 'Trending' && !query.trim()) || query.toLowerCase() === cat.toLowerCase();
                return (
                  <button
                    key={cat}
                    type="button"
                    onClick={() => setQuery(cat === 'Trending' ? '' : cat)}
                    className={`rounded-full px-3 py-1 text-xs font-bold transition ${
                      active ? 'bg-[#DFE104] text-[#0A0A0C]' : 'bg-[#1E1E26] text-[#F0F0F5] hover:bg-[#2A2A35]'
                    }`}
                  >
                    {cat}
                  </button>
                );
              })}
            </div>

            {loading ? (
              <div className="flex justify-center py-8">
                <Loader2 className="h-6 w-6 animate-spin text-[#DFE104]" />
              </div>
            ) : gifs.length > 0 ? (
              <div className="grid max-h-60 grid-cols-3 gap-1.5 overflow-y-auto">
                {gifs.map((g) => (
                  <button
                    key={g.id}
                    type="button"
                    onClick={() => {
                      onSelectGif?.(g.fullUrl);
                      onClose();
                    }}
                    className="aspect-square overflow-hidden rounded-xl bg-[#0A0A0C] hover:ring-2 hover:ring-[#DFE104]"
                  >
                    <img src={g.previewUrl} alt={g.title} className="h-full w-full object-cover" loading="lazy" />
                  </button>
                ))}
              </div>
            ) : null}
          </>
        )}

        {/* Works without any paid/external API key */}
        <div className="space-y-2.5 rounded-2xl border border-[#24242D] bg-[#0A0A0C] p-3.5">
          <div className="flex items-center gap-2 text-xs font-bold text-[#DFE104]">
            <Link2 className="h-3.5 w-3.5" />
            <span>Paste any GIF link (Google / Tenor / GIPHY)</span>
          </div>
          <div className="flex gap-2">
            <input
              type="url"
              value={gifUrl}
              onChange={(e) => setGifUrl(e.target.value)}
              placeholder="https://...gif"
              className="flex-1 rounded-xl border border-[#24242D] bg-[#141418] px-3 py-2 text-xs text-[#F0F0F5] placeholder-[#5A5A6A] focus:border-[#DFE104] focus:outline-none"
            />
            <button
              type="button"
              onClick={handleSendUrl}
              disabled={!isValidUrl || !onSelectGif}
              className="inline-flex items-center gap-1 rounded-xl bg-[#DFE104] px-3 py-2 text-xs font-extrabold text-[#0A0A0C] disabled:opacity-40"
            >
              <Send className="h-3.5 w-3.5" />
              Send
            </button>
          </div>
          {isValidUrl && (
            <img src={trimmedUrl} alt="GIF preview" className="max-h-40 w-full rounded-xl bg-black object-contain" />
          )}

          <div className="flex items-center gap-2 pt-1">
            <input
              ref={fileRef}
              type="file"
              accept="image/gif,image/webp"
              className="hidden"
              onChange={(e) => {
                const file = e.target.files?.[0];
                if (file) handleUpload(file);
                e.target.value = '';
              }}
            />
            <button
              type="button"
              disabled={uploading}
              onClick={() => fileRef.current?.click()}
              className="inline-flex w-full items-center justify-center gap-2 rounded-xl border border-[#24242D] bg-[#141418] py-2 text-xs font-bold text-[#F0F0F5] hover:border-[#DFE104]/50 disabled:opacity-50"
            >
              {uploading ? <Loader2 className="h-4 w-4 animate-spin text-[#DFE104]" /> : <Upload className="h-4 w-4 text-[#DFE104]" />}
              {uploading ? 'Uploading GIF...' : 'Upload GIF from device'}
            </button>
          </div>
        </div>

        {!hasApiKey && (
          <p className="text-center text-[11px] text-[#8E8E9F]">
            Animated GIFs sent from Android Google Keyboard (Gboard) also play automatically here.
          </p>
        )}

        {error && <p className="text-center text-xs text-red-400">{error}</p>}
      </div>
    </div>
  );
}
