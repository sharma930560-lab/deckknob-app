import { Flame } from 'lucide-react';
import { useState } from 'react';
import { formatCount } from '../utilities/format';

interface FlameLikeButtonProps {
  liked: boolean;
  count: number;
  onToggle: () => void;
  ariaLabel?: string;
}

/** Preserves DECKKNOB's signature Flame / Whatshot like icon across platforms. */
export function FlameLikeButton({ liked, count, onToggle, ariaLabel = 'Like' }: FlameLikeButtonProps) {
  const [pop, setPop] = useState(false);

  const handleClick = () => {
    setPop(true);
    window.setTimeout(() => setPop(false), 300);
    onToggle();
  };

  return (
    <button
      type="button"
      onClick={handleClick}
      aria-label={ariaLabel}
      aria-pressed={liked}
      className={`touch-target inline-flex items-center gap-1.5 rounded-full px-2.5 py-1.5 text-sm font-semibold transition-colors ${
        liked
          ? 'text-[#DFE104] bg-[#DFE104]/10'
          : 'text-[#8E8E9F] hover:text-[#F0F0F5] hover:bg-[#1E1E26]'
      }`}
    >
      <Flame
        className={`h-5 w-5 ${pop ? 'animate-flame-pop' : ''} ${
          liked ? 'fill-[#DFE104] text-[#DFE104] drop-shadow-[0_0_8px_rgba(223,225,4,0.65)]' : ''
        }`}
      />
      <span>{formatCount(count)}</span>
    </button>
  );
}
