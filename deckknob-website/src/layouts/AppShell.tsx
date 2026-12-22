import {
  AudioWaveform,
  Bell,
  Calendar,
  Home,
  ImagePlus,
  Mail,
  Play,
  Plus,
  Search,
  Settings,
  Shield,
  User,
  Video,
  WifiOff,
} from 'lucide-react';
import { useRef, useState } from 'react';
import { NavLink, Outlet, useLocation, useNavigate } from 'react-router-dom';
import { CreateKlypModal } from '../components/CreateKlypModal';
import { CreatePostModal } from '../components/CreatePostModal';
import { ChristmasBackgroundLayer, ChristmasTopGarland, SantaHatAccent } from '../components/ChristmasThemeOverlay';
import { useOnlineStatus } from '../hooks/useOnlineStatus';
import { useAuthStore } from '../stores/authStore';
import { useUIStore } from '../stores/uiStore';
import { DeckKnobLogo } from '../components/DeckKnobLogo';

const DESKTOP_NAV = [
  { to: '/', label: 'Feed', icon: Home, end: true },
  { to: '/klyps', label: 'Klyps', icon: Play },
  { to: '/events', label: 'Events', icon: Calendar },
  { to: '/profile', label: 'Profile', icon: User },
  { to: '/studio', label: 'Music Studio', icon: AudioWaveform },
  { to: '/explore', label: 'Search', icon: Search },
  { to: '/messages', label: 'Messages', icon: Mail },
  { to: '/notifications', label: 'Notifications', icon: Bell },
  { to: '/settings', label: 'Settings', icon: Settings },
];

const MOBILE_NAV = [
  { to: '/', label: 'Feed', icon: Home, end: true },
  { to: '/klyps', label: 'Klyps', icon: Play },
  { to: '/events', label: 'Events', icon: Calendar },
  { to: '/profile', label: 'Profile', icon: User },
];

export function AppShell() {
  const online = useOnlineStatus();
  const unread = useUIStore((s) => s.unreadNotifications);
  const user = useAuthStore((s) => s.user);
  const [createMenuOpen, setCreateMenuOpen] = useState(false);
  const [postOpen, setPostOpen] = useState(false);
  const [klypOpen, setKlypOpen] = useState(false);

  const navigate = useNavigate();
  const location = useLocation();
  const navBarRef = useRef<HTMLDivElement | null>(null);
  const [dragPct, setDragPct] = useState<number | null>(null);
  const dragMovedRef = useRef(false);

  const activeMobileSlot = (() => {
    const p = location.pathname;
    if (p === '/') return 0;
    if (p.startsWith('/klyps')) return 1;
    if (p.startsWith('/events')) return 3;
    if (p.startsWith('/profile')) return 4;
    return -1;
  })();

  const updateDragFromClientX = (clientX: number) => {
    const el = navBarRef.current;
    if (!el) return -1;
    const rect = el.getBoundingClientRect();
    const innerWidth = rect.width - 12;
    const slotW = innerWidth / 5;
    if (slotW <= 0) return -1;
    const raw = (clientX - rect.left - 6 - slotW / 2) / slotW;
    const clamped = Math.max(0, Math.min(4, raw));
    setDragPct(clamped * 100);
    return Math.round(clamped);
  };

  const navigateSlot = (slot: number) => {
    if (slot === 0) navigate('/');
    else if (slot === 1) navigate('/klyps');
    else if (slot === 2) setCreateMenuOpen(true);
    else if (slot === 3) navigate('/events');
    else if (slot === 4) navigate('/profile');
  };

  return (
    <div className="relative flex min-h-[100dvh] bg-[#0A0A0C] text-[#F0F0F5]">
      {/* Strictly BACKGROUND-ONLY (z-0) snowfall & winter aurora */}
      <ChristmasBackgroundLayer />

      {/* Minimal top-bezel fairy-light garland (does not overlap posts/media) */}
      <ChristmasTopGarland />

      {/* Desktop / Tablet Sidebar — FIXED so it stays pinned while Feed scrolls */}
      <aside className="hidden md:flex md:w-60 lg:w-64 md:flex-col md:border-r md:border-[#24242D]/90 md:bg-[#0B0B0F]/88 md:backdrop-blur-2xl md:fixed md:inset-y-0 md:left-0 md:z-30 pt-safe pb-safe">
        <div className="relative px-5 py-5">
          <SantaHatAccent className="absolute left-3 top-1.5 z-10 h-8 w-8" />
          <DeckKnobLogo />
        </div>

        <nav aria-label="Primary navigation" className="flex-1 space-y-1 overflow-y-auto px-3">
          {DESKTOP_NAV.map(({ to, label, icon: Icon, end }) => (
            <NavLink
              key={to}
              to={to}
              end={end}
              className={({ isActive }) =>
                `flex items-center gap-3 rounded-xl px-3.5 py-2.5 text-sm font-semibold transition-colors ${
                  isActive
                    ? 'bg-[#DFE104]/15 text-[#DFE104] border border-[#DFE104]/30'
                    : 'text-[#8E8E9F] hover:bg-[#141418] hover:text-[#F0F0F5] border border-transparent'
                }`
              }
            >
              <Icon className="h-5 w-5 shrink-0" />
              <span className="truncate">{label}</span>
              {label === 'Notifications' && unread > 0 && (
                <span className="ml-auto rounded-full bg-[#DFE104] px-2 py-0.5 text-[11px] font-bold text-[#0A0A0C]">
                  {unread > 99 ? '99+' : unread}
                </span>
              )}
            </NavLink>
          ))}

          {user?.role === 'admin' && (
            <NavLink
              to="/admin"
              className={({ isActive }) =>
                `flex items-center gap-3 rounded-xl px-3.5 py-2.5 text-sm font-semibold transition-colors ${
                  isActive
                    ? 'bg-[#00F0FF]/15 text-[#00F0FF] border border-[#00F0FF]/30'
                    : 'text-[#8E8E9F] hover:bg-[#141418] hover:text-[#F0F0F5] border border-transparent'
                }`
              }
            >
              <Shield className="h-5 w-5 shrink-0" />
              <span>Admin</span>
            </NavLink>
          )}

          <button
            type="button"
            onClick={() => setCreateMenuOpen(true)}
            className="mt-3 flex w-full items-center justify-center gap-2 rounded-xl bg-[#DFE104] px-3.5 py-2.5 text-sm font-black text-[#0A0A0C] transition hover:brightness-105"
          >
            <Plus className="h-5 w-5 stroke-[2.5]" />
            <span>Create</span>
          </button>
        </nav>

        <div className="border-t border-[#24242D]/80 p-4 text-xs text-[#5A5A6A]">
          <p className="font-semibold text-[#8E8E9F]">Shared Platform</p>
          <p className="mt-0.5">Android · iOS · Web</p>
        </div>
      </aside>

      {/* Main Column — sits at z-10 strictly ABOVE background snowfall */}
      <div className="relative z-10 flex min-w-0 flex-1 flex-col md:pl-60 lg:pl-64">
        {/* Mobile Top Bar (matches Android FeedScreen header) */}
        <header className="sticky top-0 z-30 flex items-center justify-between gap-2 border-b border-[#24242D] bg-[#0A0A0C]/90 px-3 py-2 backdrop-blur-xl pt-safe md:hidden">
          <div className="relative shrink-0">
            <SantaHatAccent className="absolute -left-2 -top-3 z-10 h-6 w-6" />
            <DeckKnobLogo size={22} />
          </div>
          <div className="flex shrink-0 items-center gap-0.5">
            <NavLink
              to="/studio"
              aria-label="Music Studio"
              className="touch-target flex items-center justify-center rounded-full bg-[#DFE104]/15 text-[#DFE104]"
            >
              <AudioWaveform className="h-5 w-5" />
            </NavLink>
            <NavLink
              to="/explore"
              aria-label="Search Users"
              className="touch-target flex items-center justify-center rounded-full text-[#F0F0F5]"
            >
              <Search className="h-5 w-5" />
            </NavLink>
            <NavLink
              to="/messages"
              aria-label="Messages"
              className="touch-target flex items-center justify-center rounded-full text-[#F0F0F5]"
            >
              <Mail className="h-5 w-5" />
            </NavLink>
            <NavLink
              to="/notifications"
              aria-label="Notifications"
              className="touch-target relative flex items-center justify-center rounded-full text-[#F0F0F5]"
            >
              <Bell className="h-5 w-5" />
              {unread > 0 && (
                <span className="absolute right-2 top-2 h-2.5 w-2.5 rounded-full bg-[#DFE104]" />
              )}
            </NavLink>
          </div>
        </header>

        {!online && (
          <div className="flex items-center justify-center gap-2 bg-[#2A1F00] px-4 py-2 text-xs font-semibold text-[#DFE104]">
            <WifiOff className="h-4 w-4" />
            You are offline — showing cached shell until connection returns.
          </div>
        )}

        <main className="scroll-touch mx-auto w-full max-w-5xl flex-1 px-safe pb-[calc(96px+var(--safe-bottom))] md:pb-8">
          <div key={location.pathname} className="dk-page-enter">
            <Outlet />
          </div>
        </main>
      </div>

      {/* Mobile Floating Liquid Glass Bottom Navigation with sliding indicator & 3D center + */}
      <nav
        aria-label="Bottom navigation"
        className="pointer-events-none fixed inset-x-0 bottom-0 z-30 px-3 pb-[calc(10px+var(--safe-bottom))] md:hidden"
      >
        <div
          ref={navBarRef}
          onPointerDown={(e) => {
            dragMovedRef.current = false;
            (e.currentTarget as HTMLDivElement).setPointerCapture?.(e.pointerId);
          }}
          onPointerMove={(e) => {
            if (!(e.buttons & 1) && e.pointerType === 'mouse') return;
            if (dragPct === null && Math.abs(e.movementX) < 2) return;
            dragMovedRef.current = true;
            updateDragFromClientX(e.clientX);
          }}
          onPointerUp={(e) => {
            if (dragMovedRef.current) {
              const target = updateDragFromClientX(e.clientX);
              setDragPct(null);
              dragMovedRef.current = false;
              if (target >= 0) navigateSlot(target);
            } else {
              setDragPct(null);
            }
          }}
          onPointerCancel={() => {
            setDragPct(null);
            dragMovedRef.current = false;
          }}
          className="dk-glass-bar pointer-events-auto relative mx-auto grid h-16 max-w-md touch-none grid-cols-5 items-center rounded-[32px] p-1.5"
        >
          {(activeMobileSlot >= 0 || dragPct !== null) && (
            <span
              aria-hidden="true"
              className="dk-glass-pill pointer-events-none absolute inset-y-1.5 left-1.5 rounded-[24px]"
              style={{
                width: 'calc((100% - 12px) / 5)',
                transform: `translateX(${dragPct !== null ? dragPct : activeMobileSlot * 100}%) scale(${dragPct !== null ? '1.08, 1.12' : '1, 1'})`,
                transition: dragPct !== null ? 'none' : undefined,
              }}
            />
          )}

          {MOBILE_NAV.slice(0, 2).map(({ to, label, icon: Icon, end }) => (
            <NavLink
              key={to}
              to={to}
              end={end}
              className={({ isActive }) =>
                `touch-target relative z-10 flex flex-col items-center justify-center gap-0.5 rounded-[22px] text-[10.5px] font-semibold transition-all duration-200 active:scale-90 ${
                  isActive ? 'text-[#DFE104]' : 'text-[#A0A4B2]'
                }`
              }
            >
              <Icon className="h-5 w-5 drop-shadow-[0_2px_6px_rgba(0,0,0,0.45)]" />
              <span>{label}</span>
            </NavLink>
          ))}

          <button
            type="button"
            onClick={() => setCreateMenuOpen(true)}
            aria-label="Create Post or Klyp"
            className="touch-target relative z-10 flex items-center justify-center"
          >
            <span className="dk-btn-3d flex h-12 w-12 items-center justify-center rounded-[18px] text-[#0A0A0C]">
              <Plus className="h-6 w-6 stroke-[2.6]" />
            </span>
          </button>

          {MOBILE_NAV.slice(2).map(({ to, label, icon: Icon, end }) => (
            <NavLink
              key={to}
              to={to}
              end={end}
              className={({ isActive }) =>
                `touch-target relative z-10 flex flex-col items-center justify-center gap-0.5 rounded-[22px] text-[10.5px] font-semibold transition-all duration-200 active:scale-90 ${
                  isActive ? 'text-[#DFE104]' : 'text-[#A0A4B2]'
                }`
              }
            >
              <Icon className="h-5 w-5 drop-shadow-[0_2px_6px_rgba(0,0,0,0.45)]" />
              <span>{label}</span>
            </NavLink>
          ))}
        </div>
      </nav>

      {/* Create Picker Modal */}
      {createMenuOpen && (
        <div
          className="fixed inset-0 z-50 flex items-end justify-center bg-black/75 sm:items-center"
          onClick={() => setCreateMenuOpen(false)}
        >
          <div
            className="w-full max-w-sm space-y-2 rounded-t-3xl border border-[#24242D] bg-[#141418] p-5 pb-safe sm:rounded-3xl"
            onClick={(e) => e.stopPropagation()}
          >
            <p className="mb-3 text-center text-sm font-black tracking-wider text-[#F0F0F5]">CREATE</p>
            <button
              type="button"
              onClick={() => {
                setCreateMenuOpen(false);
                setPostOpen(true);
              }}
              className="flex w-full items-center gap-3 rounded-2xl border border-[#24242D] bg-[#0A0A0C] px-4 py-3.5 text-left text-sm font-bold text-[#F0F0F5] hover:border-[#DFE104]/60"
            >
              <span className="flex h-9 w-9 items-center justify-center rounded-xl bg-[#DFE104]/15 text-[#DFE104]">
                <ImagePlus className="h-5 w-5" />
              </span>
              <div>
                <p>New Post</p>
                <p className="text-xs font-normal text-[#8E8E9F]">Photo or video for the Feed</p>
              </div>
            </button>
            <button
              type="button"
              onClick={() => {
                setCreateMenuOpen(false);
                setKlypOpen(true);
              }}
              className="flex w-full items-center gap-3 rounded-2xl border border-[#24242D] bg-[#0A0A0C] px-4 py-3.5 text-left text-sm font-bold text-[#F0F0F5] hover:border-[#DFE104]/60"
            >
              <span className="flex h-9 w-9 items-center justify-center rounded-xl bg-[#DFE104]/15 text-[#DFE104]">
                <Video className="h-5 w-5" />
              </span>
              <div>
                <p>New Klyp</p>
                <p className="text-xs font-normal text-[#8E8E9F]">Short vertical DJ video clip</p>
              </div>
            </button>
          </div>
        </div>
      )}

      <CreatePostModal open={postOpen} onClose={() => setPostOpen(false)} />
      <CreateKlypModal open={klypOpen} onClose={() => setKlypOpen(false)} />
    </div>
  );
}
