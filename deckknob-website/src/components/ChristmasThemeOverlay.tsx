import { useMemo } from 'react';

interface Snowflake {
  id: number;
  left: number;
  size: number;
  duration: number;
  delay: number;
  opacity: number;
  blur: number;
  sway: number;
  depth: 'far' | 'mid' | 'near';
  kind: 'crystal' | 'orb';
}

const BULB_PALETTE = [
  { core: '#FFE6A7', rim: '#FFB703', glow: 'rgba(255, 209, 102, 0.55)' }, // Warm Champagne
  { core: '#FF6B81', rim: '#C9184A', glow: 'rgba(255, 77, 109, 0.48)' },  // Muted Ruby
  { core: '#F5F76A', rim: '#DFE104', glow: 'rgba(223, 225, 4, 0.46)' },   // Signature Acid Gold
  { core: '#6EE7B7', rim: '#059669', glow: 'rgba(16, 185, 129, 0.46)' },  // Pine Emerald
];

/** Bespoke geometric crystal snowflake (consistent across Windows/iOS/Android) */
function CrystalFlake({ size }: { size: number }) {
  return (
    <svg
      width={size}
      height={size}
      viewBox="0 0 24 24"
      fill="none"
      aria-hidden="true"
      className="block"
    >
      <g stroke="currentColor" strokeWidth="1.25" strokeLinecap="round">
        <line x1="12" y1="2" x2="12" y2="22" />
        <line x1="3.34" y1="7" x2="20.66" y2="17" />
        <line x1="3.34" y1="17" x2="20.66" y2="7" />
        <polyline points="9.5,4.8 12,7.2 14.5,4.8" />
        <polyline points="9.5,19.2 12,16.8 14.5,19.2" />
        <polyline points="4.6,10.5 7.9,9.6 6.9,6.3" />
        <polyline points="19.4,13.5 16.1,14.4 17.1,17.7" />
        <polyline points="6.9,17.7 7.9,14.4 4.6,13.5" />
        <polyline points="17.1,6.3 16.1,9.6 19.4,10.5" />
      </g>
    </svg>
  );
}

/** Refined 3D shaded Santa hat perched cleanly on the brand mark */
export function SantaHatAccent({ className = '' }: { className?: string }) {
  return (
    <svg
      viewBox="0 0 64 48"
      aria-hidden="true"
      className={`dk-santa-hat pointer-events-none select-none ${className}`}
    >
      <defs>
        <linearGradient id="dkHatSilk" x1="0%" y1="0%" x2="100%" y2="100%">
          <stop offset="0%" stopColor="#FF4D6D" />
          <stop offset="48%" stopColor="#C9184A" />
          <stop offset="100%" stopColor="#590D22" />
        </linearGradient>
        <radialGradient id="dkHatTrim" cx="35%" cy="28%" r="72%">
          <stop offset="0%" stopColor="#FFFFFF" />
          <stop offset="68%" stopColor="#E5E9F2" />
          <stop offset="100%" stopColor="#9AA4B8" />
        </radialGradient>
        <filter id="dkHatDepth" x="-25%" y="-25%" width="150%" height="150%">
          <feDropShadow dx="0" dy="3" stdDeviation="2.4" floodColor="#000000" floodOpacity="0.6" />
        </filter>
      </defs>
      <g filter="url(#dkHatDepth)">
        <path
          d="M10 35 C12 14, 31 3, 53 18 C47 22, 41 25, 38 35 Z"
          fill="url(#dkHatSilk)"
        />
        <path
          d="M16 32 C19 18, 32 10, 45 17"
          stroke="rgba(255,255,255,0.3)"
          strokeWidth="2.2"
          strokeLinecap="round"
          fill="none"
        />
        <path
          d="M52 18 C57 20, 58 26, 55 31"
          stroke="#800F2F"
          strokeWidth="4"
          strokeLinecap="round"
          fill="none"
        />
        <circle cx="55" cy="31" r="5.6" fill="url(#dkHatTrim)" />
        <rect x="6" y="31" width="36" height="9.5" rx="4.75" fill="url(#dkHatTrim)" />
      </g>
    </svg>
  );
}

/**
 * Strictly BACKGROUND-ONLY (z-0) luxury winter atmosphere.
 * Renders behind all posts, images, cards, modals, and sidebar text
 * so media is never obscured.
 */
export function ChristmasBackgroundLayer() {
  const flakes = useMemo<Snowflake[]>(() => {
    return Array.from({ length: 44 }, (_, i) => {
      const seed = (i * 9301 + 49297) % 233280;
      const r1 = seed / 233280;
      const r2 = ((seed * 7 + 19) % 233280) / 233280;
      const r3 = ((seed * 13 + 73) % 233280) / 233280;
      const depth: Snowflake['depth'] = i < 20 ? 'far' : i < 36 ? 'mid' : 'near';
      return {
        id: i,
        left: r1 * 100,
        size: depth === 'far' ? 3 + r2 * 2.5 : depth === 'mid' ? 11 + r2 * 7 : 18 + r2 * 8,
        duration: depth === 'far' ? 18 + r3 * 10 : depth === 'mid' ? 12 + r3 * 7 : 8.5 + r3 * 4.5,
        delay: -(r2 * 22),
        opacity: depth === 'far' ? 0.24 + r3 * 0.2 : depth === 'mid' ? 0.36 + r3 * 0.22 : 0.45 + r3 * 0.2,
        blur: depth === 'far' ? 0.4 : depth === 'near' ? 1.6 : 0,
        sway: depth === 'far' ? 16 : depth === 'mid' ? 28 : 42,
        depth,
        kind: depth === 'mid' && i % 2 === 0 ? 'crystal' : 'orb',
      };
    });
  }, []);

  return (
    <div
      aria-hidden="true"
      className="dk-xmas-layer pointer-events-none fixed inset-0 z-0 overflow-hidden"
    >
      {/* Luxury midnight winter aurora washes (pure ambient depth) */}
      <div className="dk-xmas-aurora pointer-events-none absolute inset-0" />

      {/* Subtle crystalline vignette at bottom corners */}
      <div className="dk-xmas-vignette pointer-events-none absolute inset-0" />

      {/* Background-only 3D parallax snowfall */}
      {flakes.map((f) => (
        <span
          key={f.id}
          className="dk-snowflake absolute -top-10 select-none will-change-transform"
          style={{
            left: `${f.left}%`,
            opacity: f.opacity,
            filter: f.blur ? `blur(${f.blur}px)` : undefined,
            color: '#DCEBFF',
            animationDuration: `${f.duration}s`,
            animationDelay: `${f.delay}s`,
            ['--dk-sway' as string]: `${f.sway}px`,
          }}
        >
          {f.kind === 'crystal' ? (
            <CrystalFlake size={f.size} />
          ) : (
            <span
              className="block rounded-full"
              style={{
                width: `${f.size}px`,
                height: `${f.size}px`,
                background:
                  'radial-gradient(circle at 35% 35%, rgba(255,255,255,0.95) 0%, rgba(220,235,255,0.35) 60%, transparent 100%)',
              }}
            />
          )}
        </span>
      ))}
    </div>
  );
}

/**
 * Minimal architectural fairy-light garland pinned strictly to the top 24px bezel.
 * Does not cross over posts or photos.
 */
export function ChristmasTopGarland() {
  const bulbs = useMemo(
    () =>
      Array.from({ length: 16 }, (_, i) => ({
        id: i,
        palette: BULB_PALETTE[i % BULB_PALETTE.length],
        delay: (i % 4) * 0.65,
        drop: i % 2 === 0 ? 3 : 8,
      })),
    []
  );

  return (
    <div
      aria-hidden="true"
      className="pointer-events-none fixed inset-x-0 top-0 z-30 hidden h-7 md:left-60 md:block lg:left-64"
    >
      <svg
        viewBox="0 0 1200 28"
        preserveAspectRatio="none"
        className="h-full w-full overflow-visible"
      >
        <path
          d="M0 3 Q 75 16, 150 4 T 300 4 T 450 4 T 600 4 T 750 4 T 900 4 T 1050 4 T 1200 3"
          fill="none"
          stroke="rgba(68, 76, 86, 0.55)"
          strokeWidth="1.25"
        />
      </svg>
      <div className="absolute inset-x-0 top-0 flex justify-around px-4">
        {bulbs.map((b) => (
          <div
            key={b.id}
            className="flex flex-col items-center"
            style={{ marginTop: `${b.drop}px` }}
          >
            <span className="h-1 w-1 rounded-[1px] bg-[#3A414C]" />
            <span
              className="dk-xmas-bulb block h-2.5 w-2 rounded-full"
              style={{
                background: `radial-gradient(circle at 35% 30%, #FFFFFF 0%, ${b.palette.core} 45%, ${b.palette.rim} 100%)`,
                boxShadow: `0 0 8px 1px ${b.palette.glow}, 0 0 18px 3px ${b.palette.glow}`,
                animationDelay: `${b.delay}s`,
              }}
            />
          </div>
        ))}
      </div>
    </div>
  );
}

/** Animated 5-bar festival equalizer */
export function ChristmasEqualizer({ bars = 5, className = '' }: { bars?: number; className?: string }) {
  return (
    <div aria-hidden="true" className={`flex h-6 items-end gap-1 ${className}`}>
      {Array.from({ length: bars }, (_, i) => (
        <span
          key={i}
          className="dk-eq-bar w-1 rounded-full"
          style={{
            height: `${55 + (i % 3) * 18}%`,
            background:
              i % 3 === 0 ? '#DFE104' : i % 3 === 1 ? '#D8B46A' : '#BDEBFF',
            animationDelay: `${i * 0.14}s`,
          }}
        />
      ))}
    </div>
  );
}

/** Cinematic Christmas DJ Festival hero banner (Feed / Home header) */
export function ChristmasHeroBanner({ imageUrl }: { imageUrl?: string }) {
  return (
    <section
      aria-label="Christmas Winter Festival"
      className="relative overflow-hidden rounded-3xl border border-[#D8B46A]/30 bg-[#08090D] shadow-[0_20px_50px_rgba(0,0,0,0.55)]"
    >
      {imageUrl && (
        <img
          src={imageUrl}
          alt=""
          loading="lazy"
          className="pointer-events-none absolute inset-0 h-full w-full object-cover opacity-55"
        />
      )}

      {/* Atmospheric crimson / pine / champagne volumetric stage lighting */}
      <div
        aria-hidden="true"
        className="pointer-events-none absolute inset-0"
        style={{
          background:
            'radial-gradient(55% 95% at 12% 18%, rgba(139,16,37,0.52) 0%, transparent 65%),' +
            'radial-gradient(50% 90% at 90% 85%, rgba(8,118,83,0.48) 0%, transparent 65%),' +
            'linear-gradient(125deg, rgba(8,9,13,0.82) 0%, rgba(8,9,13,0.45) 55%, rgba(8,9,13,0.88) 100%)',
        }}
      />

      {/* Sweeping golden spotlight sheen */}
      <div className="dk-xmas-hero-sweep" />

      <div className="relative z-10 flex items-center justify-between gap-4 px-5 py-6 sm:px-7 sm:py-7">
        <div className="min-w-0">
          <p className="inline-flex items-center gap-1.5 rounded-full border border-[#D8B46A]/35 bg-[#D8B46A]/10 px-2.5 py-0.5 text-[10px] font-black uppercase tracking-[0.16em] text-[#D8B46A]">
            Winter Festival Edition
          </p>
          <h2 className="mt-2.5 text-xl font-black tracking-tight text-[#FFF8EE] sm:text-2xl">
            FEEL THE <span className="text-[#DFE104]">CHRISTMAS</span> BEAT
          </h2>
          <p className="mt-1 text-xs font-medium text-[#BDEBFF]/85 sm:text-sm">
            Where Christmas meets the rhythm.
          </p>
        </div>

        <div className="flex shrink-0 items-center justify-center rounded-2xl border border-[#D8B46A]/25 bg-black/40 p-3 backdrop-blur-md">
          <ChristmasEqualizer bars={6} className="h-8" />
        </div>
      </div>
    </section>
  );
}

/** Subtle gold & crystal geometric section divider (zero emojis) */
export function ChristmasSectionDivider({ label }: { label?: string }) {
  return (
    <div aria-hidden="true" className="flex items-center gap-3 py-1">
      <span className="h-px flex-1 bg-gradient-to-r from-transparent via-[#D8B46A]/35 to-[#D8B46A]/15" />
      {label ? (
        <span className="text-[10px] font-black uppercase tracking-[0.2em] text-[#D8B46A]/85">
          {label}
        </span>
      ) : (
        <span className="h-1.5 w-1.5 rotate-45 border border-[#D8B46A]/70 bg-[#DFE104]/30" />
      )}
      <span className="h-px flex-1 bg-gradient-to-l from-transparent via-[#D8B46A]/35 to-[#D8B46A]/15" />
    </div>
  );
}

/** Tasteful vector pine branch corner accent for cards/sidebars */
export function ChristmasPineCorner({ className = '' }: { className?: string }) {
  return (
    <svg
      viewBox="0 0 80 48"
      fill="none"
      aria-hidden="true"
      className={`pointer-events-none select-none ${className}`}
    >
      <path d="M2 6 C22 8, 48 16, 74 34" stroke="#087653" strokeWidth="2.2" strokeLinecap="round" />
      <path d="M10 8 L4 20 M18 11 L11 24 M28 14 L22 27 M40 19 L34 31 M52 24 L48 36" stroke="#0B9B6D" strokeWidth="1.6" strokeLinecap="round" opacity="0.8" />
      <path d="M14 9 L24 3 M26 13 L38 7 M38 18 L50 13 M52 25 L64 21" stroke="#087653" strokeWidth="1.5" strokeLinecap="round" opacity="0.7" />
      <circle cx="24" cy="18" r="3.6" fill="#C32135" />
      <circle cx="23" cy="17" r="1.1" fill="#FFF8EE" opacity="0.85" />
      <circle cx="46" cy="24" r="3.2" fill="#D8B46A" />
      <circle cx="45" cy="23" r="1" fill="#FFF8EE" opacity="0.9" />
      <circle cx="62" cy="30" r="2.2" fill="#DFE104" opacity="0.85" />
    </svg>
  );
}

/** Reusable cinematic page header with optional festival photograph */
export function ChristmasPageHeader({
  eyebrow,
  title,
  subtitle,
  imageUrl,
  rightSlot,
}: {
  eyebrow: string;
  title: string;
  subtitle?: string;
  imageUrl?: string;
  rightSlot?: React.ReactNode;
}) {
  return (
    <div className="dk-xmas-studio-banner relative overflow-hidden rounded-3xl p-5 shadow-[0_18px_42px_rgba(0,0,0,0.48)]">
      {imageUrl && (
        <img
          src={imageUrl}
          alt=""
          loading="lazy"
          className="pointer-events-none absolute inset-0 h-full w-full object-cover opacity-38"
        />
      )}
      <div
        aria-hidden="true"
        className="pointer-events-none absolute inset-0"
        style={{
          background:
            'linear-gradient(115deg, rgba(8,9,13,0.88) 0%, rgba(8,9,13,0.52) 55%, rgba(8,9,13,0.88) 100%)',
        }}
      />
      <div className="dk-xmas-hero-sweep" />
      <ChristmasPineCorner className="absolute -right-2 -top-1 h-12 w-20 opacity-85" />
      <div className="relative z-10 flex flex-wrap items-center justify-between gap-3">
        <div className="min-w-0">
          <p className="text-[10px] font-black uppercase tracking-[0.18em] text-[#D8B46A]">
            {eyebrow}
          </p>
          <h1 className="mt-1 text-2xl font-black tracking-tight text-[#FFF8EE]">
            {title}
          </h1>
          {subtitle && (
            <p className="mt-0.5 text-xs font-medium text-[#BDEBFF]/82 sm:text-sm">
              {subtitle}
            </p>
          )}
        </div>
        {rightSlot && <div className="relative z-10">{rightSlot}</div>}
      </div>
    </div>
  );
}
