import { CheckCircle2, Download, LogOut, Smartphone, XCircle } from 'lucide-react';
import { useState } from 'react';
import { useNavigate } from 'react-router-dom';
import { ChristmasPageHeader } from '../components/ChristmasThemeOverlay';
import { useToast } from '../contexts/ToastContext';
import { usePWAInstall } from '../hooks/usePWAInstall';
import { checkBackendHealth } from '../services/djangoApi';
import { useAuthStore } from '../stores/authStore';

export function SettingsPage() {
  const user = useAuthStore((s) => s.user);
  const logout = useAuthStore((s) => s.logout);
  const { canInstall, isInstalled, isIOS, promptInstall } = usePWAInstall();
  const [health, setHealth] = useState<'idle' | 'ok' | 'error'>('idle');
  const { showToast } = useToast();
  const navigate = useNavigate();

  const handleHealthCheck = async () => {
    try {
      await checkBackendHealth();
      setHealth('ok');
      showToast('Backend & database are healthy.', 'success');
    } catch {
      setHealth('error');
      showToast('Backend health check unreachable.', 'error');
    }
  };

  return (
    <div className="mx-auto max-w-2xl space-y-5 px-4 py-5">
      <ChristmasPageHeader
        eyebrow="Holiday Edition"
        title="Settings"
        subtitle="Manage app installation, backend status, and account."
      />

      {/* iOS / PWA Installation */}
      <section className="dk-xmas-card space-y-3 rounded-2xl border p-5">
        <div className="flex items-center gap-2.5">
          <Smartphone className="h-5 w-5 text-[#DFE104]" />
          <h2 className="font-bold text-[#F0F0F5]">Install App (iOS, Android & Desktop)</h2>
        </div>
        {isInstalled ? (
          <p className="text-sm text-[#32D74B]">Running in standalone app mode.</p>
        ) : isIOS ? (
          <p className="text-sm text-[#8E8E9F]">
            On iPhone/iPad Safari, tap <strong>Share</strong> → <strong>Add to Home Screen</strong> for full-screen DECKKNOB with safe-area support. Note: iOS Safari limits background execution and requires iOS 16.4+ for Web Push notifications.
          </p>
        ) : canInstall ? (
          <button
            type="button"
            onClick={() => void promptInstall()}
            className="inline-flex items-center gap-2 rounded-xl bg-[#DFE104] px-4 py-2.5 text-sm font-bold text-[#0A0A0C]"
          >
            <Download className="h-4 w-4" />
            Install DECKKNOB
          </button>
        ) : (
          <p className="text-sm text-[#8E8E9F]">
            Use your browser menu to install DECKKNOB as a standalone app.
          </p>
        )}
      </section>

      {/* Shared Backend Status */}
      <section className="dk-xmas-card flex items-center justify-between rounded-2xl border p-5">
        <div>
          <h2 className="font-bold text-[#F0F0F5]">Shared Backend Health</h2>
          <p className="text-xs text-[#8E8E9F]">Same Django API server used by Android</p>
        </div>
        <button
          type="button"
          onClick={handleHealthCheck}
          className="inline-flex items-center gap-2 rounded-xl border border-[#24242D] bg-[#1E1E26] px-3.5 py-2 text-xs font-bold text-[#F0F0F5]"
        >
          {health === 'ok' && <CheckCircle2 className="h-4 w-4 text-[#32D74B]" />}
          {health === 'error' && <XCircle className="h-4 w-4 text-[#FF453A]" />}
          Check
        </button>
      </section>

      {/* Account */}
      {user && (
        <section className="dk-xmas-card rounded-2xl border p-5">
          <p className="mb-3 text-sm text-[#8E8E9F]">
            Signed in as <strong className="text-[#F0F0F5]">{user.email || user.username}</strong>
          </p>
          <button
            type="button"
            onClick={() => logout().then(() => navigate('/auth'))}
            className="inline-flex items-center gap-2 rounded-xl border border-[#FF453A]/40 bg-[#FF453A]/10 px-4 py-2.5 text-sm font-bold text-[#FF8A80]"
          >
            <LogOut className="h-4 w-4" />
            Sign Out
          </button>
        </section>
      )}
    </div>
  );
}
export default SettingsPage;
