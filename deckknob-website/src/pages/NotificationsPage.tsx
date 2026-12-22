import {
  Bell,
  BellRing,
  CheckCheck,
  Flame,
  Heart,
  MessageCircle,
  Sparkles,
  UserCheck,
  UserPlus,
  Calendar,
} from 'lucide-react';
import { useEffect, useMemo, useRef, useState } from 'react';
import { useNavigate } from 'react-router-dom';
import { useToast } from '../contexts/ToastContext';
import type { NotificationItem } from '../models/types';
import { firestoreService } from '../services/firestoreService';
import { useAuthStore } from '../stores/authStore';
import { useUIStore } from '../stores/uiStore';
import { formatRelativeTime } from '../utilities/format';

type FilterTab = 'all' | 'likes' | 'comments' | 'follows' | 'stories';

const FILTER_TABS: { id: FilterTab; label: string }[] = [
  { id: 'all', label: 'All' },
  { id: 'likes', label: 'Likes' },
  { id: 'comments', label: 'Comments' },
  { id: 'follows', label: 'Follows' },
  { id: 'stories', label: 'Stories' },
];

function getBucket(ms: number): 'today' | 'week' | 'earlier' {
  const diff = Date.now() - ms;
  if (diff < 24 * 60 * 60 * 1000) return 'today';
  if (diff < 7 * 24 * 60 * 60 * 1000) return 'week';
  return 'earlier';
}

function getTypeBadge(type: NotificationItem['type']) {
  switch (type) {
    case 'like':
      return { Icon: Flame, bg: 'bg-[#DFE104]', fg: 'text-[#0A0A0C]' };
    case 'story_like':
      return { Icon: Heart, bg: 'bg-rose-500', fg: 'text-white' };
    case 'comment':
    case 'story_reply':
    case 'message':
      return { Icon: MessageCircle, bg: 'bg-sky-500', fg: 'text-white' };
    case 'follow':
    case 'follow_request':
      return { Icon: UserPlus, bg: 'bg-[#DFE104]', fg: 'text-[#0A0A0C]' };
    case 'follow_accepted':
      return { Icon: UserCheck, bg: 'bg-emerald-500', fg: 'text-white' };
    case 'event':
      return { Icon: Calendar, bg: 'bg-purple-500', fg: 'text-white' };
    default:
      return { Icon: Sparkles, bg: 'bg-[#24242D]', fg: 'text-[#DFE104]' };
  }
}

export function NotificationsPage() {
  const user = useAuthStore((s) => s.user);
  const setUnread = useUIStore((s) => s.setUnreadNotifications);
  const { showToast } = useToast();
  const navigate = useNavigate();

  const [items, setItems] = useState<NotificationItem[]>([]);
  const [filter, setFilter] = useState<FilterTab>('all');
  const [busyId, setBusyId] = useState<string | null>(null);
  const [markingAll, setMarkingAll] = useState(false);
  const [perm, setPerm] = useState<NotificationPermission | 'unsupported'>(() =>
    typeof window !== 'undefined' && 'Notification' in window ? Notification.permission : 'unsupported'
  );
  const seenIdsRef = useRef<Set<string>>(new Set());
  const firstLoadRef = useRef(true);

  useEffect(() => {
    if (!user) return;
    firstLoadRef.current = true;
    seenIdsRef.current.clear();
    return firestoreService.subscribeNotifications(user.uid, (list) => {
      setItems(list);
      setUnread(list.filter((n) => !n.read).length);

      // Post browser system-tray alerts for newly arrived unread notifications
      if (firstLoadRef.current) {
        list.forEach((n) => seenIdsRef.current.add(n.id));
        firstLoadRef.current = false;
        return;
      }
      if (typeof window !== 'undefined' && 'Notification' in window && Notification.permission === 'granted') {
        for (const n of list) {
          if (!seenIdsRef.current.has(n.id) && !n.read) {
            seenIdsRef.current.add(n.id);
            try {
              new Notification('DECKKNOB', {
                body: `${n.actorName} ${n.message}`,
                icon: '/icons/deckknob-icon.png',
              });
            } catch {
              // ignore browser restriction
            }
          }
        }
      }
    });
  }, [user, setUnread]);

  const followRequests = useMemo(
    () => items.filter((n) => n.type === 'follow_request'),
    [items]
  );

  const filtered = useMemo(() => {
    return items.filter((n) => {
      if (n.type === 'follow_request' && filter === 'all') return false;
      if (filter === 'likes') return n.type === 'like' || n.type === 'story_like';
      if (filter === 'comments') return n.type === 'comment' || n.type === 'story_reply' || n.type === 'message';
      if (filter === 'follows') return n.type === 'follow' || n.type === 'follow_request' || n.type === 'follow_accepted';
      if (filter === 'stories') return n.type === 'story_like' || n.type === 'story_reply';
      return true;
    });
  }, [items, filter]);

  const grouped = useMemo(() => {
    const today: NotificationItem[] = [];
    const week: NotificationItem[] = [];
    const earlier: NotificationItem[] = [];
    for (const n of filtered) {
      const b = getBucket(n.createdAtMs);
      if (b === 'today') today.push(n);
      else if (b === 'week') week.push(n);
      else earlier.push(n);
    }
    return { today, week, earlier };
  }, [filtered]);

  const unreadCount = useMemo(() => items.filter((n) => !n.read).length, [items]);

  const handleEnableAlerts = async () => {
    if (typeof window === 'undefined' || !('Notification' in window)) {
      showToast('System alerts require a supported browser or installed PWA.', 'info');
      return;
    }
    try {
      const res = await Notification.requestPermission();
      setPerm(res);
      if (res === 'granted') {
        showToast('Browser notifications enabled!', 'success');
      } else {
        showToast('Notification permission denied in browser settings.', 'error');
      }
    } catch {
      showToast('Could not request notification permission.', 'error');
    }
  };

  const handleMarkAllRead = async () => {
    if (!user || markingAll || unreadCount === 0) return;
    setMarkingAll(true);
    try {
      await firestoreService.markAllNotificationsRead(user.uid);
      showToast('All caught up!', 'success');
    } catch {
      showToast('Could not mark notifications read.', 'error');
    } finally {
      setMarkingAll(false);
    }
  };

  const handleAcceptRequest = async (n: NotificationItem) => {
    if (!user || !n.fromUid || busyId) return;
    setBusyId(n.id);
    try {
      await firestoreService.acceptFollowRequest(user, n.fromUid, n.id);
      showToast(`Accepted @${n.actorName}`, 'success');
    } catch {
      showToast('Could not accept follow request.', 'error');
    } finally {
      setBusyId(null);
    }
  };

  const handleRejectRequest = async (n: NotificationItem) => {
    if (busyId) return;
    setBusyId(n.id);
    try {
      await firestoreService.rejectFollowRequest(n.id);
      showToast('Request removed.', 'info');
    } catch {
      showToast('Could not remove request.', 'error');
    } finally {
      setBusyId(null);
    }
  };

  const handleOpen = async (n: NotificationItem) => {
    if (!n.read) {
      firestoreService.markNotificationRead(n.id).catch(() => undefined);
    }
    navigate(n.targetRoute || (n.fromUid ? `/profile/${n.fromUid}` : '/'));
  };

  const renderRow = (n: NotificationItem) => {
    const { Icon, bg, fg } = getTypeBadge(n.type);
    const isReq = n.type === 'follow_request';
    return (
      <div
        key={n.id}
        className={`flex items-center gap-3 rounded-2xl border p-3.5 transition ${
          n.read ? 'border-[#24242D] bg-[#141418]' : 'border-[#DFE104]/45 bg-[#DFE104]/6'
        }`}
      >
        <button
          type="button"
          onClick={() => handleOpen(n)}
          className="relative flex h-11 w-11 shrink-0 items-center justify-center rounded-full bg-[#1E1E26] text-xs font-bold text-[#DFE104]"
        >
          {n.actorAvatar ? (
            <img src={n.actorAvatar} alt={n.actorName} className="h-full w-full rounded-full object-cover" />
          ) : (
            n.actorName.slice(0, 2).toUpperCase()
          )}
          <span
            className={`absolute -bottom-0.5 -right-0.5 flex h-5 w-5 items-center justify-center rounded-full border-2 border-[#0A0A0C] ${bg} ${fg}`}
          >
            <Icon className="h-2.5 w-2.5" />
          </span>
        </button>

        <button
          type="button"
          onClick={() => handleOpen(n)}
          className="min-w-0 flex-1 text-left"
        >
          <p className="text-sm leading-snug text-[#F0F0F5]">
            <span className="font-bold">{n.actorName}</span> {n.message}
          </p>
          <p className="mt-0.5 text-xs text-[#6B6B7B]">{formatRelativeTime(n.createdAtMs)}</p>
        </button>

        {isReq ? (
          <div className="flex shrink-0 items-center gap-1.5">
            <button
              type="button"
              disabled={busyId === n.id}
              onClick={() => handleAcceptRequest(n)}
              className="rounded-lg bg-[#DFE104] px-3 py-1.5 text-xs font-extrabold text-[#0A0A0C] disabled:opacity-50"
            >
              Confirm
            </button>
            <button
              type="button"
              disabled={busyId === n.id}
              onClick={() => handleRejectRequest(n)}
              className="rounded-lg border border-[#2C2C38] bg-[#1E1E26] px-2.5 py-1.5 text-xs font-bold text-[#F0F0F5] disabled:opacity-50"
            >
              Delete
            </button>
          </div>
        ) : (
          !n.read && <span className="h-2.5 w-2.5 shrink-0 rounded-full bg-[#DFE104]" aria-label="Unread" />
        )}
      </div>
    );
  };

  const renderSection = (title: string, list: NotificationItem[]) => {
    if (list.length === 0) return null;
    return (
      <section className="space-y-2">
        <h2 className="px-1 text-xs font-black uppercase tracking-wider text-[#8E8E9F]">{title}</h2>
        <div className="space-y-2">{list.map(renderRow)}</div>
      </section>
    );
  };

  return (
    <div className="mx-auto max-w-2xl space-y-5 px-4 py-5">
      <div className="flex flex-wrap items-center justify-between gap-2">
        <div>
          <h1 className="text-2xl font-extrabold tracking-tight text-[#F0F0F5]">Activity</h1>
          <p className="text-xs text-[#8E8E9F]">
            Likes, story reactions, replies, follows &amp; requests synced live.
          </p>
        </div>

        <div className="flex items-center gap-2">
          {perm === 'default' && (
            <button
              type="button"
              onClick={handleEnableAlerts}
              className="inline-flex items-center gap-1.5 rounded-xl border border-[#DFE104]/40 bg-[#DFE104]/10 px-3 py-1.5 text-xs font-bold text-[#DFE104]"
            >
              <BellRing className="h-3.5 w-3.5" />
              Enable Alerts
            </button>
          )}
          {unreadCount > 0 && (
            <button
              type="button"
              disabled={markingAll}
              onClick={handleMarkAllRead}
              className="inline-flex items-center gap-1.5 rounded-xl border border-[#24242D] bg-[#141418] px-3 py-1.5 text-xs font-bold text-[#F0F0F5] hover:border-[#DFE104]/40 disabled:opacity-50"
            >
              <CheckCheck className="h-3.5 w-3.5 text-[#DFE104]" />
              Mark all read
            </button>
          )}
        </div>
      </div>

      {/* Filter Pills */}
      <div className="flex gap-2 overflow-x-auto pb-1">
        {FILTER_TABS.map((tab) => {
          const active = filter === tab.id;
          return (
            <button
              key={tab.id}
              type="button"
              onClick={() => setFilter(tab.id)}
              className={`shrink-0 rounded-full px-3.5 py-1.5 text-xs font-bold transition ${
                active
                  ? 'bg-[#DFE104] text-[#0A0A0C]'
                  : 'border border-[#24242D] bg-[#141418] text-[#B0B0C0] hover:text-[#F0F0F5]'
              }`}
            >
              {tab.label}
            </button>
          );
        })}
      </div>

      {/* Follow Requests */}
      {filter === 'all' && followRequests.length > 0 && (
        <section className="space-y-2 rounded-2xl border border-[#DFE104]/30 bg-[#141418] p-3">
          <div className="flex items-center justify-between px-1">
            <h2 className="text-xs font-black uppercase tracking-wider text-[#DFE104]">
              Follow Requests ({followRequests.length})
            </h2>
          </div>
          <div className="space-y-2">{followRequests.map(renderRow)}</div>
        </section>
      )}

      {filtered.length === 0 && followRequests.length === 0 ? (
        <div className="rounded-2xl border border-[#24242D] bg-[#141418] p-10 text-center">
          <Bell className="mx-auto mb-3 h-8 w-8 text-[#DFE104]" />
          <p className="font-bold text-[#F0F0F5]">You&apos;re all caught up</p>
          <p className="mt-1 text-sm text-[#8E8E9F]">
            Likes, story reactions, replies, follows, and event updates appear here in real time.
          </p>
        </div>
      ) : (
        <div className="space-y-5">
          {renderSection('Today', grouped.today)}
          {renderSection('This Week', grouped.week)}
          {renderSection('Earlier', grouped.earlier)}
        </div>
      )}
    </div>
  );
}

export default NotificationsPage;
