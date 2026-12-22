import { Flame } from 'lucide-react';
import { useState } from 'react';
import { formatCount } from '../utilities/format';

interface FlameLikeButtonProps {
  liked: boolean;
  count: number;
  onToggle: () => void;
  ariaLabel?: string;
}

const SPARKLES = [
  { x: '-16px', y: '-18px', color: '#DFE104' },
  { x: '16px', y: '-16px', color: '#D8B46A' },
  { x: '-20px', y: '4px', color: '#BDEBFF' },
  { x: '19px', y: '6px', color: '#C32135' },
  { x: '0px', y: '-22px', color: '#FFF8EE' },
];

/** Preserves DECKKNOB's signature Flame like icon with subtle festive sparkle burst. */
export function FlameLikeButton({ liked, count, onToggle, ariaLabel = 'Like' }: FlameLikeButtonProps) {
  const [pop, setPop] = useState(false);

  const handleClick = () => {
    setPop(true);
    window.setTimeout(() => setPop(false), 580);
    onToggle();
  };

  return (
    <button
      type="button"
      onClick={handleClick}
      aria-label={ariaLabel}
      aria-pressed={liked}
      className={`touch-target relative inline-flex items-center gap-1.5 rounded-full px-2.5 py-1.5 text-sm font-semibold transition-colors ${
        liked
          ? 'text-[#DFE104] bg-[#DFE104]/10'
          : 'text-[#8E8E9F] hover:text-[#F0F0F5] hover:bg-[#1E1E26]'
      }`}
    >
      <span className="relative inline-flex items-center justify-center">
        <Flame
          className={`h-5 w-5 ${pop ? 'animate-flame-pop' : ''} ${
            liked ? 'fill-[#DFE104] text-[#DFE104] drop-shadow-[0_0_8px_rgba(223,225,4,0.65)]' : ''
          }`}
        />
        {pop &&
          SPARKLES.map((s, i) => (
            <span
              key={i}
              aria-hidden="true"
              className="dk-sparkle h-1.5 w-1.5 rounded-full"
              style={{
                backgroundColor: s.color,
                boxShadow: `0 0 6px ${s.color}`,
                ['--sp-x' as string]: s.x,
                ['--sp-y' as string]: s.y,
              }}
            />
          ))}
      </span>
      <span>{formatCount(count)}</span>
    </button>
  );
}
