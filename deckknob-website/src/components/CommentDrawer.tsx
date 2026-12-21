import { Send, Smile, X } from 'lucide-react';
import { useEffect, useState, type FormEvent } from 'react';
import { GifPickerModal } from './GifPickerModal';
import type { CommentItem } from '../models/types';
import { firestoreService } from '../services/firestoreService';
import { useAuthStore } from '../stores/authStore';
import { formatRelativeTime } from '../utilities/format';

interface CommentDrawerProps {
  postId: string | null;
  targetCollection?: 'posts' | 'reels';
  onClose: () => void;
}

export function CommentDrawer({ postId, targetCollection = 'posts', onClose }: CommentDrawerProps) {
  const user = useAuthStore((s) => s.user);
  const [comments, setComments] = useState<CommentItem[]>([]);
  const [text, setText] = useState('');
  const [sending, setSending] = useState(false);
  const [gifOpen, setGifOpen] = useState(false);

  useEffect(() => {
    if (!postId) return;
    return firestoreService.subscribeComments(postId, setComments, targetCollection);
  }, [postId, targetCollection]);

  if (!postId) return null;

  const handleSubmit = async (e: FormEvent) => {
    e.preventDefault();
    if (!text.trim() || !user || sending) return;
    setSending(true);
    try {
      await firestoreService.addComment(postId, user, text.trim(), undefined, targetCollection);
      setText('');
    } finally {
      setSending(false);
    }
  };

  return (
    <div className="fixed inset-0 z-50 flex items-end justify-center bg-black/70 sm:items-center" onClick={onClose}>
      <div
        className="flex max-h-[82dvh] w-full max-w-lg flex-col rounded-t-3xl border border-[#24242D] bg-[#141418] pb-safe sm:rounded-3xl"
        onClick={(e) => e.stopPropagation()}
      >
        <div className="flex items-center justify-between border-b border-[#24242D] px-5 py-3.5">
          <h3 className="text-base font-bold text-[#F0F0F5]">Comments</h3>
          <button
            type="button"
            onClick={onClose}
            aria-label="Close comments"
            className="touch-target flex items-center justify-center rounded-full text-[#8E8E9F] hover:text-[#F0F0F5]"
          >
            <X className="h-5 w-5" />
          </button>
        </div>

        <div className="scroll-touch flex-1 space-y-3 overflow-y-auto px-5 py-4">
          {comments.length === 0 ? (
            <p className="py-8 text-center text-sm text-[#8E8E9F]">No comments yet. Start the conversation.</p>
          ) : (
            comments.map((c) => (
              <div key={c.id} className="flex gap-3">
                <div className="h-8 w-8 shrink-0 rounded-full bg-[#1E1E26] text-center text-xs font-bold leading-8 text-[#DFE104]">
                  {c.authorUsername.slice(0, 2).toUpperCase()}
                </div>
                <div className="min-w-0 flex-1">
                  <p className="text-sm">
                    <span className="mr-2 font-bold text-[#F0F0F5]">{c.authorUsername}</span>
                    <span className="text-xs text-[#5A5A6A]">{formatRelativeTime(c.createdAtMs)}</span>
                  </p>
                  <p className="mt-0.5 text-sm text-[#D7D7E0]">{c.text}</p>
                  {c.gifUrl && (
                    <img src={c.gifUrl} alt="GIF comment" className="mt-2 max-h-40 rounded-xl border border-[#24242D]" />
                  )}
                </div>
              </div>
            ))
          )}
        </div>

        <form onSubmit={handleSubmit} className="flex items-center gap-2 border-t border-[#24242D] p-3">
          <button
            type="button"
            onClick={() => setGifOpen(true)}
            aria-label="Open GIF picker"
            className="touch-target flex items-center justify-center rounded-xl border border-[#24242D] bg-[#0A0A0C] text-[#8E8E9F] hover:text-[#DFE104]"
          >
            <Smile className="h-5 w-5" />
          </button>
          <input
            type="text"
            value={text}
            onChange={(e) => setText(e.target.value)}
            placeholder={user ? 'Add a comment...' : 'Sign in to comment'}
            disabled={!user || sending}
            className="flex-1 rounded-xl border border-[#24242D] bg-[#0A0A0C] px-3.5 py-2.5 text-[#F0F0F5] placeholder-[#5A5A6A] focus:border-[#DFE104] focus:outline-none"
          />
          <button
            type="submit"
            disabled={!user || !text.trim() || sending}
            aria-label="Send comment"
            className="touch-target flex items-center justify-center rounded-xl bg-[#DFE104] text-[#0A0A0C] disabled:opacity-40"
          >
            <Send className="h-5 w-5" />
          </button>
        </form>
      </div>
      <GifPickerModal open={gifOpen} onClose={() => setGifOpen(false)} />
    </div>
  );
}
