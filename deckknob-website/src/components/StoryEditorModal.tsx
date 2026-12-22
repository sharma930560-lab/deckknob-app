import { ImagePlus, X } from 'lucide-react';
import { useEffect, useState, type ChangeEvent, type FormEvent } from 'react';
import { useToast } from '../contexts/ToastContext';
import { firestoreService } from '../services/firestoreService';
import { uploadMediaToCloudinary } from '../services/mediaUpload';
import { useAuthStore } from '../stores/authStore';
import { extractMentions } from '../utilities/format';

interface StoryEditorModalProps {
  open: boolean;
  onClose: () => void;
}

export function StoryEditorModal({ open, onClose }: StoryEditorModalProps) {
  const user = useAuthStore((s) => s.user);
  const { showToast } = useToast();
  const [selectedFile, setSelectedFile] = useState<File | null>(null);
  const [previewUrl, setPreviewUrl] = useState<string | null>(null);
  const [mediaType, setMediaType] = useState<'image' | 'video'>('image');
  const [caption, setCaption] = useState('');
  const [privacy, setPrivacy] = useState<'everyone' | 'followers' | 'close_friends'>('everyone');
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
    if (!file.type.startsWith('image/') && !file.type.startsWith('video/')) {
      showToast('Please select a supported image or video file.', 'error');
      return;
    }
    const maxBytes = file.type.startsWith('video/') ? 50 * 1024 * 1024 : 15 * 1024 * 1024;
    if (file.size > maxBytes) {
      showToast(file.type.startsWith('video/') ? 'Video must be under 50 MB.' : 'Image must be under 15 MB.', 'error');
      return;
    }
    if (previewUrl) URL.revokeObjectURL(previewUrl);
    setSelectedFile(file);
    setMediaType(file.type.startsWith('video/') ? 'video' : 'image');
    setPreviewUrl(URL.createObjectURL(file));
  };

  const handlePublish = async (e: FormEvent) => {
    e.preventDefault();
    if (!selectedFile || !previewUrl) {
      showToast('Select an image or video first.', 'error');
      return;
    }
    if (!user || !firestoreService.isReady()) {
      showToast('Configure VITE_FIREBASE_* keys and sign in to publish Stories.', 'error');
      return;
    }
    setPublishing(true);
    try {
      const secureUrl = await uploadMediaToCloudinary(selectedFile, 'stories');
      await firestoreService.createStory({
        user,
        mediaUrl: secureUrl,
        mediaType,
        caption: caption.trim(),
        privacy,
        mentions: extractMentions(caption),
      });
      showToast('Story published.', 'success');
      setCaption('');
      setSelectedFile(null);
      setPreviewUrl(null);
      onClose();
    } catch (err) {
      showToast(err instanceof Error ? err.message : 'Failed to publish Story.', 'error');
    } finally {
      setPublishing(false);
    }
  };

  return (
    <div className="fixed inset-0 z-50 flex items-center justify-center bg-black/85 p-4 pt-safe pb-safe" onClick={onClose}>
      <form
        onSubmit={handlePublish}
        onClick={(e) => e.stopPropagation()}
        className="w-full max-w-md space-y-4 rounded-3xl border border-[#24242D] bg-[#141418] p-5"
      >
        <div className="flex items-center justify-between">
          <h2 className="text-base font-extrabold text-[#F0F0F5]">Create Story</h2>
          <button
            type="button"
            onClick={onClose}
            aria-label="Close story editor"
            className="touch-target flex items-center justify-center rounded-full text-[#8E8E9F] hover:text-[#F0F0F5]"
          >
            <X className="h-5 w-5" />
          </button>
        </div>

        <label className="flex min-h-[200px] cursor-pointer flex-col items-center justify-center overflow-hidden rounded-2xl border border-dashed border-[#24242D] bg-[#0A0A0C]">
          {previewUrl ? (
            mediaType === 'video' ? (
              <video src={previewUrl} controls playsInline muted className="max-h-64 w-full object-contain" />
            ) : (
              <img src={previewUrl} alt="Story preview" className="max-h-64 w-full object-cover" />
            )
          ) : (
            <div className="p-6 text-center text-[#8E8E9F]">
              <ImagePlus className="mx-auto mb-2 h-8 w-8 text-[#DFE104]" />
              <p className="text-sm font-semibold text-[#F0F0F5]">Choose Photo or Video</p>
              <p className="mt-1 text-xs">iOS & Desktop gallery supported</p>
            </div>
          )}
          <input type="file" accept="image/*,video/*" className="sr-only" onChange={handleFile} />
        </label>

        <input
          type="text"
          value={caption}
          onChange={(e) => setCaption(e.target.value)}
          placeholder="Add text overlay or @mention..."
          className="w-full rounded-xl border border-[#24242D] bg-[#0A0A0C] px-3.5 py-2.5 text-[#F0F0F5] placeholder-[#5A5A6A] focus:border-[#DFE104] focus:outline-none"
        />

        <div className="flex items-center justify-between gap-2">
          <label className="text-xs font-semibold text-[#8E8E9F]" htmlFor="story-privacy">
            Audience
          </label>
          <select
            id="story-privacy"
            value={privacy}
            onChange={(e) => setPrivacy(e.target.value as typeof privacy)}
            className="rounded-xl border border-[#24242D] bg-[#0A0A0C] px-3 py-2 text-xs font-semibold text-[#F0F0F5]"
          >
            <option value="everyone">Everyone</option>
            <option value="followers">Followers</option>
            <option value="close_friends">Close Friends</option>
          </select>
        </div>

        <button
          type="submit"
          disabled={publishing || !previewUrl}
          className="touch-target w-full rounded-xl bg-[#DFE104] py-3 text-sm font-extrabold text-[#0A0A0C] disabled:opacity-40"
        >
          {publishing ? 'Publishing…' : 'Publish Story (24h)'}
        </button>
      </form>
    </div>
  );
}
