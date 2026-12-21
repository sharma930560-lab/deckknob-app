import { Bell } from 'lucide-react';
import { useEffect, useState } from 'react';
import { useNavigate } from 'react-router-dom';
import type { NotificationItem } from '../models/types';
import { firestoreService } from '../services/firestoreService';
import { useAuthStore } from '../stores/authStore';
import { useUIStore } from '../stores/uiStore';
import { formatRelativeTime } from '../utilities/format';

export function NotificationsPage() {
  const user = useAuthStore((s) => s.user);
  const setUnread = useUIStore((s) => s.setUnreadNotifications);
  const [items, setItems] = useState<NotificationItem[]>([]);
  const navigate = useNavigate();

  useEffect(() => {
    if (!user) return;
    return firestoreService.subscribeNotifications(user.uid, (list) => {
      setItems(list);
      setUnread(list.filter((n) => !n.read).length);
    });
  }, [user, setUnread]);

  return (
    <div className="mx-auto max-w-2xl space-y-4 px-4 py-5">
      <h1 className="text-2xl font-extrabold text-[#F0F0F5]">Notifications</h1>

      {items.length === 0 ? (
        <div className="rounded-2xl border border-[#24242D] bg-[#141418] p-10 text-center">
          <Bell className="mx-auto mb-3 h-8 w-8 text-[#DFE104]" />
          <p className="font-bold text-[#F0F0F5]">You&apos;re all caught up</p>
          <p className="mt-1 text-sm text-[#8E8E9F]">
            Likes, comments, follows, mentions, and event updates sync in real time with Android.
          </p>
        </div>
      ) : (
        <div className="space-y-2">
          {items.map((n) => (
            <button
              key={n.id}
              type="button"
              onClick={() => navigate(n.targetRoute || '/')}
              className={`flex w-full items-center gap-3 rounded-2xl border p-3.5 text-left ${
                n.read
                  ? 'border-[#24242D] bg-[#141418]'
                  : 'border-[#DFE104]/40 bg-[#DFE104]/5'
              }`}
            >
              <div className="flex h-10 w-10 shrink-0 items-center justify-center rounded-full bg-[#1E1E26] text-xs font-bold text-[#DFE104]">
                {n.actorName.slice(0, 2).toUpperCase()}
              </div>
              <div className="min-w-0 flex-1">
                <p className="text-sm text-[#F0F0F5]">
                  <span className="font-bold">{n.actorName}</span> {n.message}
                </p>
                <p className="text-xs text-[#5A5A6A]">{formatRelativeTime(n.createdAtMs)}</p>
              </div>
            </button>
          ))}
        </div>
      )}
    </div>
  );
}
export default NotificationsPage;
