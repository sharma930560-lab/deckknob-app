import { ImagePlus, X } from 'lucide-react';
import { useEffect, useState, type ChangeEvent, type FormEvent } from 'react';
import { useToast } from '../contexts/ToastContext';
import { DECKKNOB_GENRES } from '../models/types';
import { firestoreService } from '../services/firestoreService';
import { uploadMediaToCloudinary } from '../services/mediaUpload';
import { useAuthStore } from '../stores/authStore';

interface CreatePostModalProps {
  open: boolean;
  onClose: () => void;
}

export function CreatePostModal({ open, onClose }: CreatePostModalProps) {
  const user = useAuthStore((s) => s.user);
  const { showToast } = useToast();
  const [selectedFile, setSelectedFile] = useState<File | null>(null);
  const [previewUrl, setPreviewUrl] = useState<string | null>(null);
  const [mediaType, setMediaType] = useState<'image' | 'video'>('image');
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
    if (previewUrl) URL.revokeObjectURL(previewUrl);
    setSelectedFile(file);
    setMediaType(file.type.startsWith('video/') ? 'video' : 'image');
    setPreviewUrl(URL.createObjectURL(file));
  };

  const handleSubmit = async (e: FormEvent) => {
    e.preventDefault();
    if (!caption.trim() && !selectedFile) {
      showToast('Add a caption or attach a photo/video.', 'error');
      return;
    }
    if (!user || !firestoreService.isReady()) {
      showToast('Please sign in to post.', 'error');
      return;
    }
    setPublishing(true);
    try {
      let mediaUrl = '';
      if (selectedFile) {
        mediaUrl = await uploadMediaToCloudinary(selectedFile, 'posts');
      }
      await firestoreService.createPost({
        user,
        mediaUrl,
        mediaType,
        caption: caption.trim(),
        genre,
      });
      showToast('Post shared to DECKKNOB Feed.', 'success');
      setCaption('');
      setSelectedFile(null);
      setPreviewUrl(null);
      onClose();
    } catch (err) {
      showToast(err instanceof Error ? err.message : 'Failed to create post.', 'error');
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
          <h2 className="text-base font-extrabold text-[#F0F0F5]">Create Post</h2>
          <button type="button" onClick={onClose} aria-label="Close post composer" className="touch-target flex items-center justify-center text-[#8E8E9F]">
            <X className="h-5 w-5" />
          </button>
        </div>

        <textarea
          rows={3}
          value={caption}
          onChange={(e) => setCaption(e.target.value)}
          placeholder="Share a set, track ID, #hashtag, or @mention..."
          className="w-full rounded-xl border border-[#24242D] bg-[#0A0A0C] p-3 text-[#F0F0F5] placeholder-[#5A5A6A] focus:border-[#DFE104] focus:outline-none"
        />

        <div className="flex items-center justify-between gap-3">
          <label className="inline-flex cursor-pointer items-center gap-2 rounded-xl border border-[#24242D] bg-[#1E1E26] px-3.5 py-2 text-xs font-bold text-[#F0F0F5]">
            <ImagePlus className="h-4 w-4 text-[#DFE104]" />
            {selectedFile ? 'Change Media' : 'Add Photo / Video'}
            <input type="file" accept="image/*,video/*" className="sr-only" onChange={handleFile} />
          </label>
          <select
            aria-label="Post genre"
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
            {mediaType === 'video' ? (
              <video src={previewUrl} controls playsInline muted className="max-h-56 w-full object-contain" />
            ) : (
              <img src={previewUrl} alt="Post preview" className="max-h-56 w-full object-cover" />
            )}
          </div>
        )}

        <button
          type="submit"
          disabled={publishing}
          className="touch-target w-full rounded-xl bg-[#DFE104] py-3 text-sm font-extrabold text-[#0A0A0C] disabled:opacity-40"
        >
          {publishing ? 'Uploading & Posting…' : 'Publish Post'}
        </button>
      </form>
    </div>
  );
}
