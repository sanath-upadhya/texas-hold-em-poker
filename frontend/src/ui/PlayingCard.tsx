import { CardArt } from './cardArt';

export type Suit = 's' | 'h' | 'd' | 'c';

const SYMBOL: Record<Suit, string> = { s: '♠', h: '♥', d: '♦', c: '♣' };
const NAME: Record<Suit, string> = { s: 'spades', h: 'hearts', d: 'diamonds', c: 'clubs' };
const RANK_NAME: Record<string, string> = { A: 'Ace', K: 'King', Q: 'Queen', J: 'Jack', T: 'Ten' };

function suitColor(suit: Suit, fourColor: boolean) {
  if (suit === 'h') return 'text-suit-red';
  if (suit === 'd') return fourColor ? 'text-suit-blue' : 'text-suit-red';
  if (suit === 'c') return fourColor ? 'text-suit-green' : 'text-suit-black';
  return 'text-suit-black';
}

const sizes = {
  xs: {
    box: 'w-[26px] h-[36px] rounded md:w-[30px] md:h-[42px]',
    rank: 'text-[12px] md:text-sm',
    corner: 'hidden',
    pip: 'text-[13px] md:text-base',
    // Thin stripes, so the pattern still shows at this size.
    back: 'border-2 bg-[repeating-linear-gradient(45deg,#3a4c63_0_3px,#202b37_3px_6px)]',
  },
  sm: {
    box: 'w-11 h-[62px] rounded-md',
    rank: 'text-base',
    corner: 'text-sm',
    pip: 'text-2xl',
    back: 'border-4 bg-[repeating-linear-gradient(45deg,#1a222c_0_6px,#202b37_6px_12px)]',
  },
  md: {
    box: 'w-[66px] h-[92px] rounded-lg',
    rank: 'text-xl',
    corner: 'text-base',
    pip: 'text-4xl',
    back: 'border-4 bg-[repeating-linear-gradient(45deg,#1a222c_0_6px,#202b37_6px_12px)]',
  },
  lg: {
    box: 'w-[120px] h-[168px] rounded-xl',
    rank: 'text-3xl',
    corner: 'text-2xl',
    pip: 'text-6xl',
    back: 'border-4 bg-[repeating-linear-gradient(45deg,#1a222c_0_6px,#202b37_6px_12px)]',
  },
};

/**
 * A playing card. `code` uses the backend's two-character format, e.g. "As" or "Td".
 * Omit `code` (or set `faceDown`) for a card back.
 */
export function PlayingCard({
  code,
  faceDown = false,
  size = 'md',
  fourColor = false,
  className = '',
}: {
  code?: string;
  faceDown?: boolean;
  size?: keyof typeof sizes;
  fourColor?: boolean;
  className?: string;
}) {
  const s = sizes[size];
  if (faceDown || !code) {
    return (
      <div
        role="img"
        aria-label="Face-down card"
        className={`${s.box} border-white shadow-lg ${s.back} ${className}`}
      />
    );
  }
  const rank = code[0];
  const suit = code[1] as Suit;
  const label = `${RANK_NAME[rank] ?? rank} of ${NAME[suit]}`;
  // Court cards and aces get artwork in place of the big suit; on the smallest cards, where
  // there's no room for it, a gold rim marks them instead.
  const court = 'JQKA'.includes(rank);
  const tiny = size === 'xs';
  return (
    <div
      role="img"
      aria-label={label}
      className={`relative ${s.box} bg-white font-extrabold leading-none shadow-lg ${suitColor(suit, fourColor)} ${className}`}
    >
      {court && !tiny && <CardArt rank={rank} suit={suit} />}
      {court && tiny && (
        <span
          aria-hidden="true"
          className="absolute inset-0 rounded-[inherit] shadow-[inset_0_0_0_1.5px_#b8891c]"
        />
      )}
      <span
        aria-hidden="true"
        // "10" is two characters wide: tighten it so it doesn't crowd the suit below.
        className={`absolute left-[10%] top-[6%] ${s.rank} ${rank === 'T' ? '-ml-[3%] tracking-[-0.08em]' : ''}`}
      >
        {rank === 'T' ? '10' : rank}
      </span>
      <span aria-hidden="true" className={`absolute left-[10%] top-[28%] ${s.corner}`}>
        {SYMBOL[suit]}
      </span>
      {(!court || tiny) && (
        <span aria-hidden="true" className={`absolute bottom-[6%] right-[10%] ${s.pip}`}>
          {SYMBOL[suit]}
        </span>
      )}
    </div>
  );
}
