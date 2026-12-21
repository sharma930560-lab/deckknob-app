import { useEffect, useState } from 'react';

const INTRO_SESSION_KEY = 'deckknob_intro_seen_v1';
const INTRO_MAX_DURATION_MS = 6500;

/**
 * Fullscreen DECKKNOB intro splash video shown once per browser session on launch.
 * Compatible with iOS Safari, Android Chrome, and Desktop browsers (muted + playsInline).
 * Includes Skip button, reduced-motion respect, smooth fade-out, and fail-safe timeout.
 */
export function IntroSplash() {
  const [visible, setVisible] = useState<boolean>(() => {
    try {
      if (window.matchMedia?.('(prefers-reduced-motion: reduce)').matches) return false;
      return !sessionStorage.getItem(INTRO_SESSION_KEY);
    } catch {
      return false;
    }
  });
  const [fading, setFading] = useState(false);

  const dismiss = () => {
    if (fading) return;
    try {
      sessionStorage.setItem(INTRO_SESSION_KEY, '1');
    } catch {
      // Ignore storage errors
    }
    setFading(true);
    window.setTimeout(() => setVisible(false), 380);
  };

  useEffect(() => {
    if (!visible) return;
    const timer = window.setTimeout(dismiss, INTRO_MAX_DURATION_MS);
    return () => window.clearTimeout(timer);
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [visible]);

  if (!visible) return null;

  return (
    <div
      className={`fixed inset-0 z-[9999] flex items-center justify-center bg-black transition-opacity duration-300 ${
        fading ? 'pointer-events-none opacity-0' : 'opacity-100'
      }`}
    >
      <video
        src="/intro/deckknob-intro.mp4"
        autoPlay
        muted
        playsInline
        preload="auto"
        onEnded={dismiss}
        onError={dismiss}
        className="h-full w-full object-contain"
      />
      <button
        type="button"
        onClick={dismiss}
        className="absolute right-4 top-4 rounded-full border border-white/25 bg-black/60 px-4 py-1.5 text-xs font-bold uppercase tracking-wider text-white backdrop-blur-md transition hover:border-[#DFE104] hover:text-[#DFE104]"
        style={{ marginTop: 'env(safe-area-inset-top, 0px)' }}
      >
        Skip
      </button>
    </div>
  );
}
