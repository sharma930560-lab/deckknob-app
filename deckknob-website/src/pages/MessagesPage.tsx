import {
  ArrowLeft,
  CheckCheck,
  Clock,
  Info,
  MessageCircle,
  Plus,
  Search,
  Send,
  Smile,
  Users,
  X,
} from 'lucide-react';
import { useEffect, useRef, useState, type FormEvent } from 'react';
import { useNavigate } from 'react-router-dom';
import { CreateGroupModal } from '../components/CreateGroupModal';
import { GifPickerModal } from '../components/GifPickerModal';
import { useToast } from '../contexts/ToastContext';
import type { ChatConversation, ChatMessage } from '../models/types';
import { firestoreService } from '../services/firestoreService';
import { useAuthStore } from '../stores/authStore';
import { formatRelativeTime } from '../utilities/format';

export function MessagesPage() {
  const user = useAuthStore((s) => s.user);
  const { showToast } = useToast();
  const navigate = useNavigate();
  const [conversations, setConversations] = useState<ChatConversation[]>([]);
  const [peerMap, setPeerMap] = useState<
    Record<string, { uid: string; username: string; displayName: string; avatar: string; isPrivate: boolean }>
  >({});
  const [searchQuery, setSearchQuery] = useState('');
  const [activeId, setActiveId] = useState<string | null>(null);
  const [mobileShowChat, setMobileShowChat] = useState(false);
  const [messages, setMessages] = useState<ChatMessage[]>([]);
  const [draft, setDraft] = useState('');
  const [sending, setSending] = useState(false);
  const [groupModalOpen, setGroupModalOpen] = useState(false);
  const [detailsOpen, setDetailsOpen] = useState(false);
  const [gifOpen, setGifOpen] = useState(false);
  const [lightboxUrl, setLightboxUrl] = useState<string | null>(null);
  const bottomRef = useRef<HTMLDivElement | null>(null);

  useEffect(() => {
    if (!user) return;
    return firestoreService.subscribeConversations(user.uid, (list) => {
      setConversations(list);
      setActiveId((prev) => prev ?? list[0]?.id ?? null);
      const otherUids = list.flatMap((c) => c.participantIds).filter((id) => id && id !== user.uid);
      if (otherUids.length > 0) {
        void firestoreService.getUsersByIds(otherUids).then((map) => {
          setPeerMap((prev) => ({ ...prev, ...map }));
        });
      }
    });
  }, [user]);

  useEffect(() => {
    if (!activeId) {
      setMessages([]);
      return;
    }
    return firestoreService.subscribeMessages(activeId, (list) => {
      setMessages(list);
      window.setTimeout(() => bottomRef.current?.scrollIntoView({ behavior: 'smooth' }), 50);
    });
  }, [activeId]);

  const getChatMeta = (c: ChatConversation) => {
    if (c.isGroup) {
      return { name: c.name, avatar: c.avatar, peerUid: null as string | null };
    }
    const peerUid = c.participantIds.find((id) => id && id !== user?.uid) ?? null;
    const peer = peerUid ? peerMap[peerUid] : undefined;
    return {
      name: peer?.displayName || peer?.username || c.name,
      avatar: peer?.avatar || c.avatar,
      peerUid,
    };
  };

  const activeChat = conversations.find((c) => c.id === activeId) ?? null;
  const activeMeta = activeChat ? getChatMeta(activeChat) : null;
  const filteredConversations = conversations.filter((c) => {
    const q = searchQuery.trim().toLowerCase();
    if (!q) return true;
    const meta = getChatMeta(c);
    return meta.name.toLowerCase().includes(q) || c.lastMessage.toLowerCase().includes(q);
  });

  const handleSelectChat = (id: string) => {
    setActiveId(id);
    setMobileShowChat(true);
    setDetailsOpen(false);
  };

  const handleSend = async (e: FormEvent) => {
    e.preventDefault();
    if (!activeId || !user || !draft.trim() || sending) return;
    setSending(true);
    try {
      await firestoreService.sendMessage(activeId, user, draft.trim());
      setDraft('');
    } catch {
      showToast('Failed to send message.', 'error');
    } finally {
      setSending(false);
    }
  };

  if (!user) {
    return (
      <div className="mx-auto max-w-md p-6 text-center">
        <MessageCircle className="mx-auto mb-3 h-10 w-10 text-[#DFE104]" />
        <h1 className="text-xl font-bold">Messages</h1>
        <p className="mt-1 text-sm text-[#8E8E9F]">Sign in to sync 1:1 and group chats with Android.</p>
      </div>
    );
  }

  return (
    <div className="mx-auto grid h-[calc(100dvh-132px)] max-w-5xl md:h-[calc(100dvh-24px)] md:grid-cols-[300px_1fr] md:gap-4 md:p-4">
      {/* Inbox / Conversation List (shared `chats` collection) */}
      <aside
        className={`dk-xmas-card flex min-h-0 flex-col border-b border-[#D8B46A]/20 md:flex md:rounded-2xl md:border ${
          mobileShowChat ? 'hidden md:flex' : 'flex'
        }`}
      >
        <div className="flex items-center justify-between border-b border-[#D8B46A]/18 bg-gradient-to-r from-[#8B1025]/25 via-transparent to-[#087653]/25 px-4 py-3">
          <div>
            <p className="text-[9px] font-black uppercase tracking-[0.18em] text-[#D8B46A]">
              Winter Direct
            </p>
            <h1 className="text-base font-black tracking-wide text-[#FFF8EE]">MESSAGES</h1>
          </div>
          <button
            type="button"
            onClick={() => setGroupModalOpen(true)}
            aria-label="New group chat"
            className="inline-flex items-center gap-1 rounded-lg bg-[#DFE104]/15 px-2.5 py-1.5 text-xs font-bold text-[#DFE104] hover:bg-[#DFE104]/25"
          >
            <Plus className="h-3.5 w-3.5" />
            Group
          </button>
        </div>

        <div className="border-b border-[#24242D] p-2.5">
          <div className="relative">
            <Search className="pointer-events-none absolute left-3 top-2.5 h-4 w-4 text-[#5A5A6A]" />
            <input
              type="search"
              value={searchQuery}
              onChange={(e) => setSearchQuery(e.target.value)}
              placeholder="Search conversations..."
              className="w-full rounded-xl border border-[#24242D] bg-[#0A0A0C] py-2 pl-9 pr-3 text-sm text-[#F0F0F5] placeholder-[#5A5A6A] focus:border-[#DFE104] focus:outline-none"
            />
          </div>
        </div>

        <div className="scroll-touch flex-1 overflow-y-auto">
          {filteredConversations.length === 0 ? (
            <div className="p-6 text-center">
              <MessageCircle className="mx-auto mb-2 h-7 w-7 text-[#5A5A6A]" />
              <p className="text-xs font-semibold text-[#8E8E9F]">
                {searchQuery ? 'No matching chats.' : 'No conversations yet.'}
              </p>
            </div>
          ) : (
            filteredConversations.map((c) => {
              const meta = getChatMeta(c);
              return (
                <div
                  key={c.id}
                  className={`flex w-full items-center gap-3 border-b border-[#24242D]/50 px-4 py-3 transition ${
                    activeId === c.id ? 'bg-[#DFE104]/10' : 'hover:bg-[#1E1E26]'
                  }`}
                >
                  <button
                    type="button"
                    aria-label={`View ${meta.name} profile`}
                    onClick={(e) => {
                      e.stopPropagation();
                      if (meta.peerUid) navigate(`/profile/${meta.peerUid}`);
                      else handleSelectChat(c.id);
                    }}
                    className="flex h-10 w-10 shrink-0 items-center justify-center overflow-hidden rounded-full bg-[#1E1E26] text-xs font-bold text-[#DFE104] ring-1 ring-[#DFE104]/30 hover:ring-[#DFE104]"
                  >
                    {meta.avatar ? (
                      <img src={meta.avatar} alt={meta.name} className="h-full w-full object-cover" />
                    ) : (
                      meta.name.slice(0, 2).toUpperCase()
                    )}
                  </button>
                  <button
                    type="button"
                    onClick={() => handleSelectChat(c.id)}
                    className="flex min-w-0 flex-1 items-center gap-2 text-left"
                  >
                    <div className="min-w-0 flex-1">
                      <div className="flex items-center gap-1.5">
                        <p className="truncate text-sm font-bold text-[#F0F0F5]">{meta.name}</p>
                        {c.isGroup && (
                          <span className="shrink-0 rounded bg-[#24242D] px-1.5 py-0.5 text-[9px] font-bold uppercase text-[#DFE104]">
                            Group
                          </span>
                        )}
                      </div>
                      <p className="truncate text-xs text-[#8E8E9F]">{c.lastMessage || 'No messages yet'}</p>
                    </div>
                    <div className="flex shrink-0 flex-col items-end gap-1">
                      <span className="text-[10px] text-[#5A5A6A]">{formatRelativeTime(c.lastMessageAtMs)}</span>
                      {c.unreadCount > 0 && (
                        <span className="rounded-full bg-[#DFE104] px-1.5 py-0.5 text-[10px] font-extrabold text-[#0A0A0C]">
                          {c.unreadCount}
                        </span>
                      )}
                    </div>
                  </button>
                </div>
              );
            })
          )}
        </div>
      </aside>

      {/* Active Chat Panel */}
      <section
        className={`flex min-h-0 flex-col bg-[#141418] md:flex md:rounded-2xl md:border md:border-[#24242D] ${
          mobileShowChat ? 'flex' : 'hidden md:flex'
        }`}
      >
        {/* Chat Header */}
        <div className="flex items-center justify-between border-b border-[#24242D] px-3 py-2.5">
          <div className="flex min-w-0 items-center gap-2.5">
            <button
              type="button"
              onClick={() => setMobileShowChat(false)}
              aria-label="Back to inbox"
              className="touch-target flex items-center justify-center rounded-full text-[#F0F0F5] md:hidden"
            >
              <ArrowLeft className="h-5 w-5" />
            </button>
            {activeChat && activeMeta ? (
              <button
                type="button"
                onClick={() => activeMeta.peerUid && navigate(`/profile/${activeMeta.peerUid}`)}
                className={`flex min-w-0 items-center gap-2.5 text-left ${activeMeta.peerUid ? 'cursor-pointer hover:opacity-90' : 'cursor-default'}`}
              >
                <div className="flex h-9 w-9 shrink-0 items-center justify-center overflow-hidden rounded-full bg-[#1E1E26] text-xs font-bold text-[#DFE104] ring-1 ring-[#DFE104]/30">
                  {activeMeta.avatar ? (
                    <img src={activeMeta.avatar} alt={activeMeta.name} className="h-full w-full object-cover" />
                  ) : (
                    activeMeta.name.slice(0, 2).toUpperCase()
                  )}
                </div>
                <div className="min-w-0">
                  <p className="truncate text-sm font-bold text-[#F0F0F5]">{activeMeta.name}</p>
                  <p className="text-[11px] text-[#8E8E9F]">
                    {activeChat.isGroup
                      ? `Group · ${activeChat.participantIds.length} members`
                      : 'Tap to view profile'}
                  </p>
                </div>
              </button>
            ) : (
              <p className="text-sm font-semibold text-[#8E8E9F]">Select a conversation</p>
            )}
          </div>

          {activeChat && (
            <button
              type="button"
              onClick={() => setDetailsOpen((v) => !v)}
              aria-label="Chat details"
              className="touch-target flex items-center justify-center rounded-full text-[#8E8E9F] hover:text-[#DFE104]"
            >
              <Info className="h-5 w-5" />
            </button>
          )}
        </div>

        {/* Disappearing Mode Banner (honest Android parity notice) */}
        {activeChat?.disappearingEnabled && (
          <div className="flex items-center gap-2 border-b border-[#24242D] bg-[#242000] px-4 py-1.5 text-[11px] text-[#DFE104]">
            <Clock className="h-3.5 w-3.5 shrink-0" />
            <span>Disappearing mode enabled. OS screenshots cannot be blocked.</span>
          </div>
        )}

        {/* Messages Stream */}
        <div className="scroll-touch flex-1 space-y-2.5 overflow-y-auto p-4">
          {messages.length === 0 ? (
            <div className="py-12 text-center">
              <MessageCircle className="mx-auto mb-2 h-8 w-8 text-[#5A5A6A]" />
              <p className="text-sm text-[#8E8E9F]">
                {activeChat ? 'No messages yet. Say hello!' : 'Choose a direct or group chat to begin.'}
              </p>
            </div>
          ) : (
            messages.map((m) => {
              const mine = m.senderId === user.uid;
              const isRead = m.readBy.length > 1;
              const sender = peerMap[m.senderId];
              const displaySender = sender?.displayName || m.senderName;
              const senderAvatar = sender?.avatar || m.senderAvatar;
              return (
                <div key={m.id} className={`flex items-end gap-2 ${mine ? 'justify-end' : 'justify-start'}`}>
                  {!mine && (
                    <button
                      type="button"
                      onClick={() => m.senderId && navigate(`/profile/${m.senderId}`)}
                      aria-label={`View ${displaySender} profile`}
                      className="flex h-7 w-7 shrink-0 items-center justify-center overflow-hidden rounded-full bg-[#1E1E26] text-[10px] font-bold text-[#DFE104]"
                    >
                      {senderAvatar ? (
                        <img src={senderAvatar} alt={displaySender} className="h-full w-full object-cover" />
                      ) : (
                        displaySender.slice(0, 2).toUpperCase()
                      )}
                    </button>
                  )}
                  <div
                    className={`max-w-[78%] rounded-2xl px-3.5 py-2 text-sm ${
                      mine ? 'bg-[#DFE104] font-medium text-[#0A0A0C]' : 'bg-[#1E1E26] text-[#F0F0F5]'
                    }`}
                  >
                    {!mine && (
                      <button
                        type="button"
                        onClick={() => m.senderId && navigate(`/profile/${m.senderId}`)}
                        className="mb-0.5 block text-[10px] font-bold text-[#DFE104] hover:underline"
                      >
                        {displaySender}
                      </button>
                    )}
                    {m.mediaUrl && (m.mediaType === 'image' || m.mediaType === 'gif') && (
                      <button type="button" onClick={() => setLightboxUrl(m.mediaUrl!)} className="mb-1.5 block">
                        <img src={m.mediaUrl} alt="Chat media" className="max-h-56 rounded-xl object-cover" />
                      </button>
                    )}
                    {m.mediaUrl && m.mediaType === 'video' && (
                      <video
                        src={m.mediaUrl}
                        controls
                        playsInline
                        preload="metadata"
                        className="mb-1.5 max-h-56 rounded-xl"
                      />
                    )}
                    {m.text && <p className="break-words">{m.text}</p>}
                    <div
                      className={`mt-1 flex items-center justify-end gap-1 text-[10px] ${
                        mine ? 'text-[#0A0A0C]/65' : 'text-[#5A5A6A]'
                      }`}
                    >
                      <span>{formatRelativeTime(m.createdAtMs)}</span>
                      {mine && <CheckCheck className={`h-3 w-3 ${isRead ? 'text-[#0A0A0C]' : 'opacity-40'}`} />}
                    </div>
                  </div>
                </div>
              );
            })
          )}
          <div ref={bottomRef} />
        </div>

        {/* Message Composer */}
        <form onSubmit={handleSend} className="flex items-center gap-2 border-t border-[#24242D] p-3">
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
            value={draft}
            onChange={(e) => setDraft(e.target.value)}
            placeholder={activeChat ? 'Message...' : 'Select a chat first'}
            disabled={!activeChat || sending}
            className="flex-1 rounded-xl border border-[#24242D] bg-[#0A0A0C] px-3.5 py-2.5 text-[#F0F0F5] placeholder-[#5A5A6A] focus:border-[#DFE104] focus:outline-none disabled:opacity-50"
          />
          <button
            type="submit"
            disabled={!activeChat || !draft.trim() || sending}
            aria-label="Send message"
            className="touch-target flex items-center justify-center rounded-xl bg-[#DFE104] text-[#0A0A0C] disabled:opacity-40"
          >
            <Send className="h-5 w-5" />
          </button>
        </form>
      </section>

      {/* Group / Chat Details Modal */}
      {detailsOpen && activeChat && (
        <div className="fixed inset-0 z-50 flex items-center justify-center bg-black/80 p-4" onClick={() => setDetailsOpen(false)}>
          <div
            onClick={(e) => e.stopPropagation()}
            className="w-full max-w-sm space-y-4 rounded-3xl border border-[#24242D] bg-[#141418] p-5"
          >
            <div className="flex items-center justify-between">
              <h2 className="inline-flex items-center gap-2 text-base font-extrabold text-[#F0F0F5]">
                <Users className="h-5 w-5 text-[#DFE104]" />
                {activeChat.isGroup ? 'Group Details' : 'Chat Info'}
              </h2>
              <button type="button" onClick={() => setDetailsOpen(false)} aria-label="Close details" className="text-[#8E8E9F]">
                <X className="h-5 w-5" />
              </button>
            </div>
            <div className="space-y-1">
              <p className="font-bold text-[#F0F0F5]">{activeChat.name}</p>
              <p className="text-xs text-[#8E8E9F]">
                {activeChat.participantIds.length} participants · Schema: <code>chats/{activeChat.id}</code>
              </p>
            </div>
            <div className="rounded-xl border border-[#24242D] bg-[#0A0A0C] p-3 text-xs text-[#8E8E9F]">
              Synced in real time with Android using shared <code>chats</code> Firestore security rules.
            </div>
          </div>
        </div>
      )}

      {lightboxUrl && (
        <div className="fixed inset-0 z-50 flex items-center justify-center bg-black/95 p-4" onClick={() => setLightboxUrl(null)}>
          <button
            type="button"
            onClick={() => setLightboxUrl(null)}
            aria-label="Close media"
            className="absolute right-4 top-4 rounded-full bg-black/60 p-2 text-white"
          >
            <X className="h-6 w-6" />
          </button>
          <img src={lightboxUrl} alt="Chat media fullscreen" className="max-h-[85dvh] max-w-full rounded-xl object-contain" />
        </div>
      )}

      <CreateGroupModal
        open={groupModalOpen}
        onClose={() => setGroupModalOpen(false)}
        onCreated={(id) => handleSelectChat(id)}
      />
      <GifPickerModal
        open={gifOpen}
        onClose={() => setGifOpen(false)}
        onSelectGif={async (gifUrl) => {
          if (!activeId || !user) return;
          try {
            await firestoreService.sendGifMessage(activeId, user, gifUrl);
          } catch {
            showToast('Failed to send GIF.', 'error');
          }
        }}
      />
    </div>
  );
}
export default MessagesPage;
