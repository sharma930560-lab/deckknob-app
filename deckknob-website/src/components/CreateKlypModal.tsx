import { Video, X } from 'lucide-react';
import { useEffect, useState, type ChangeEvent, type FormEvent } from 'react';
import { useToast } from '../contexts/ToastContext';
import { DECKKNOB_GENRES } from '../models/types';
import { firestoreService } from '../services/firestoreService';
import { uploadMediaToCloudinary } from '../services/mediaUpload';
import { useAuthStore } from '../stores/authStore';

interface CreateKlypModalProps {
  open: boolean;
  onClose: () => void;
}

export function CreateKlypModal({ open, onClose }: CreateKlypModalProps) {
  const user = useAuthStore((s) => s.user);
  const { showToast } = useToast();
  const [selectedFile, setSelectedFile] = useState<File | null>(null);
  const [previewUrl, setPreviewUrl] = useState<string | null>(null);
  const [caption, setCaption] = useState('');
  const [genre, setGenre] = useState('Techno');
  const [publishing, setPublishing] = useState(false);

  useEffect(() => {
    return () => {
      if (previewUrl) URL.revokeObjectURL(previewUrl);
    };
  }, [previewUrl]);

  if (!open) return null;

  const handleFile = (e: ChangeEvent<HTMLInputElement>) => {
    const file = e.target.files?.[0];
    e.target.value = '';
    if (!file) return;
    if (!file.type.startsWith('video/')) {
      showToast('Please select a video file for Klyps.', 'error');
      return;
    }
    if (previewUrl) URL.revokeObjectURL(previewUrl);
    setSelectedFile(file);
    setPreviewUrl(URL.createObjectURL(file));
  };

  const handleSubmit = async (e: FormEvent) => {
    e.preventDefault();
    if (!selectedFile) {
      showToast('Select a vertical video to publish a Klyp.', 'error');
      return;
    }
    if (!user || !firestoreService.isReady()) {
      showToast('Please sign in to upload Klyps.', 'error');
      return;
    }
    setPublishing(true);
    try {
      const videoUrl = await uploadMediaToCloudinary(selectedFile, 'reels');
      await firestoreService.createReel({
        user,
        videoUrl,
        caption: caption.trim(),
        genre,
      });
      showToast('Klyp published!', 'success');
      setCaption('');
      setSelectedFile(null);
      setPreviewUrl(null);
      onClose();
    } catch (err) {
      showToast(err instanceof Error ? err.message : 'Failed to upload Klyp.', 'error');
    } finally {
      setPublishing(false);
    }
  };

  return (
    <div className="fixed inset-0 z-50 flex items-center justify-center bg-black/80 p-4 pt-safe pb-safe" onClick={onClose}>
      <form
        onSubmit={handleSubmit}
        onClick={(e) => e.stopPropagation()}
        className="w-full max-w-lg space-y-4 rounded-3xl border border-[#24242D] bg-[#141418] p-5"
      >
        <div className="flex items-center justify-between">
          <h2 className="text-base font-extrabold text-[#F0F0F5]">Create Klyp</h2>
          <button type="button" onClick={onClose} aria-label="Close Klyp composer" className="touch-target flex items-center justify-center text-[#8E8E9F]">
            <X className="h-5 w-5" />
          </button>
        </div>

        <div className="flex items-center justify-between gap-3">
          <label className="inline-flex cursor-pointer items-center gap-2 rounded-xl border border-[#24242D] bg-[#1E1E26] px-3.5 py-2 text-xs font-bold text-[#F0F0F5]">
            <Video className="h-4 w-4 text-[#DFE104]" />
            {selectedFile ? 'Change Video' : 'Select Video (Max 50 MB)'}
            <input type="file" accept="video/*" className="sr-only" onChange={handleFile} />
          </label>
          <select
            aria-label="Klyp genre"
            value={genre}
            onChange={(e) => setGenre(e.target.value)}
            className="rounded-xl border border-[#24242D] bg-[#0A0A0C] px-3 py-2 text-xs font-semibold text-[#F0F0F5]"
          >
            {DECKKNOB_GENRES.filter((g) => g !== 'All').map((g) => (
              <option key={g} value={g}>
                {g}
              </option>
            ))}
          </select>
        </div>

        {previewUrl && (
          <div className="overflow-hidden rounded-xl border border-[#24242D] bg-black">
            <video src={previewUrl} controls playsInline muted className="mx-auto max-h-64 w-full object-contain" />
          </div>
        )}

        <textarea
          rows={2}
          value={caption}
          onChange={(e) => setCaption(e.target.value)}
          placeholder="Add a caption or #hashtags..."
          className="w-full rounded-xl border border-[#24242D] bg-[#0A0A0C] p-3 text-[#F0F0F5] placeholder-[#5A5A6A] focus:border-[#DFE104] focus:outline-none"
        />

        <button
          type="submit"
          disabled={publishing || !selectedFile}
          className="touch-target w-full rounded-xl bg-[#DFE104] py-3 text-sm font-extrabold text-[#0A0A0C] disabled:opacity-40"
        >
          {publishing ? 'Uploading Klyp…' : 'Publish Klyp'}
        </button>
      </form>
    </div>
  );
}
