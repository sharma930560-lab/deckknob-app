import { RefreshCw } from 'lucide-react';
import { useEffect, useRef, useState, type ReactNode } from 'react';

interface PullToRefreshProps {
  onRefresh: () => Promise<void> | void;
  children: ReactNode;
}

const THRESHOLD_PX = 64;
const MAX_PULL_PX = 104;

function isInteractiveTarget(target: EventTarget | null): boolean {
  if (!(target instanceof HTMLElement)) return false;
  return Boolean(target.closest('button, a, input, textarea, select, label, [role="button"]'));
}

/**
 * DECKKNOB pull-to-refresh supporting BOTH Touch (iOS/Android/PWA)
 * and Mouse drag (Desktop Chrome/Edge/Safari) without selecting page text.
 */
export function PullToRefresh({ onRefresh, children }: PullToRefreshProps) {
  const [pullY, setPullY] = useState(0);
  const [refreshing, setRefreshing] = useState(false);
  const [isDragging, setIsDragging] = useState(false);

  const startYRef = useRef<number | null>(null);
  const pullingRef = useRef(false);
  const pullYRef = useRef(0);
  const refreshingRef = useRef(false);

  useEffect(() => {
    refreshingRef.current = refreshing;
  }, [refreshing]);

  const isAtTop = () => {
    if (window.scrollY > 2) return false;
    const scroller = document.querySelector('main');
    if (scroller && scroller.scrollTop > 2) return false;
    return true;
  };

  const startPull = (clientY: number, target: EventTarget | null) => {
    if (refreshingRef.current || !isAtTop() || isInteractiveTarget(target)) return;
    startYRef.current = clientY;
    pullingRef.current = false;
  };

  const movePull = (clientY: number, preventDefault?: () => void) => {
    if (refreshingRef.current || startYRef.current === null) return;
    const delta = clientY - startYRef.current;
    if (delta > 8 && isAtTop()) {
      pullingRef.current = true;
      setIsDragging(true);
      preventDefault?.();
      const damped = Math.min(MAX_PULL_PX, Math.pow(delta, 0.85) * 1.4);
      pullYRef.current = damped;
      setPullY(damped);
    } else if (delta <= 0 && pullingRef.current) {
      pullingRef.current = false;
      setIsDragging(false);
      pullYRef.current = 0;
      setPullY(0);
    }
  };

  const endPull = async () => {
    const wasPulling = pullingRef.current;
    const distance = pullYRef.current;
    startYRef.current = null;
    pullingRef.current = false;
    setIsDragging(false);

    if (!wasPulling || refreshingRef.current) {
      pullYRef.current = 0;
      setPullY(0);
      return;
    }

    if (distance >= THRESHOLD_PX) {
      setRefreshing(true);
      pullYRef.current = 56;
      setPullY(56);
      try {
        await onRefresh();
      } finally {
        window.setTimeout(() => {
          setRefreshing(false);
          pullYRef.current = 0;
          setPullY(0);
        }, 450);
      }
    } else {
      pullYRef.current = 0;
      setPullY(0);
    }
  };

  // Global mouse move/up listeners so dragging works smoothly even if cursor leaves container
  useEffect(() => {
    const onWindowMouseMove = (e: MouseEvent) => {
      if (startYRef.current === null) return;
      if (e.buttons !== 1) {
        void endPull();
        return;
      }
      movePull(e.clientY, () => {
        e.preventDefault();
        window.getSelection()?.removeAllRanges();
      });
    };
    const onWindowMouseUp = () => {
      if (startYRef.current === null) return;
      void endPull();
    };
    window.addEventListener('mousemove', onWindowMouseMove);
    window.addEventListener('mouseup', onWindowMouseUp);
    return () => {
      window.removeEventListener('mousemove', onWindowMouseMove);
      window.removeEventListener('mouseup', onWindowMouseUp);
    };
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, []);

  const progress = Math.min(1, pullY / THRESHOLD_PX);

  return (
    <div
      onTouchStart={(e) => startPull(e.touches[0]?.clientY ?? 0, e.target)}
      onTouchMove={(e) => movePull(e.touches[0]?.clientY ?? 0)}
      onTouchEnd={() => void endPull()}
      onMouseDown={(e) => {
        if (e.button !== 0) return;
        startPull(e.clientY, e.target);
      }}
      className={`relative ${isDragging ? 'select-none' : ''}`}
    >
      {/* Pull Indicator */}
      <div
        className="pointer-events-none flex items-center justify-center overflow-hidden transition-[height,opacity] duration-150"
        style={{
          height: `${pullY}px`,
          opacity: pullY > 6 || refreshing ? 1 : 0,
        }}
      >
        <div className="flex h-9 w-9 items-center justify-center rounded-full border border-[#DFE104]/45 bg-[#141418] shadow-lg">
          <RefreshCw
            className={`h-4 w-4 text-[#DFE104] ${refreshing ? 'animate-spin' : ''}`}
            style={
              refreshing
                ? undefined
                : {
                    transform: `rotate(${Math.round(progress * 360)}deg)`,
                  }
            }
          />
        </div>
      </div>
      {children}
    </div>
  );
}
