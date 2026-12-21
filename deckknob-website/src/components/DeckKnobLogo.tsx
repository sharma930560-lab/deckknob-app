export function DeckKnobLogo({ size = 28 }: { size?: number }) {
  return (
    <div className="inline-flex items-center gap-2.5 select-none">
      <img
        src="/icons/deckknob-logo.png"
        alt="DECKKNOB"
        width={size}
        height={size}
        className="shrink-0 rounded-full object-contain"
        draggable={false}
      />
      <span className="text-lg font-black tracking-widest text-[#F0F0F5]">
        DECKKNOB
      </span>
    </div>
  );
}
