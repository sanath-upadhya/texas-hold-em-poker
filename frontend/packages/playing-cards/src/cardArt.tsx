/**
 * Artwork for the court cards and aces ("Royal crest"): a gold-framed panel with a crown (king),
 * tiara (queen) or plumed cap (jack) over the suit, and an ace's suit inside a gold ring. Drawn in
 * a 100x140 box that stretches over the card; the rank and suit index stays in the top-left corner
 * (x < 40), so the art only fills the rest.
 */
import type { ReactNode } from 'react';
import type { Suit } from './core/cards.ts';

const GOLD = '#b8891c';
const GOLD_LIGHT = '#e9c55c';
const CREAM = '#fcf6e6';

/** A suit symbol drawn in a 20x20 box, scaled to `size` and centred on (cx, cy). */
function SuitShape({
  suit,
  cx,
  cy,
  size,
  fill = 'currentColor',
  stroke,
  strokeWidth,
}: {
  suit: Suit;
  cx: number;
  cy: number;
  size: number;
  fill?: string;
  stroke?: string;
  strokeWidth?: number;
}) {
  const k = size / 20;
  const sw = strokeWidth ? strokeWidth / k : undefined;
  const common = { fill, stroke, strokeWidth: sw, strokeLinejoin: 'round' as const };
  let shape: ReactNode;
  if (suit === 'h')
    shape = (
      <path
        {...common}
        d="M10 18.5C10 18.5 1 12.6 1 6.6 1 3.6 3.3 1.5 6 1.5c1.8 0 3.2 1.1 4 2.5.8-1.4 2.2-2.5 4-2.5 2.7 0 5 2.1 5 5.1 0 6-9 11.9-9 11.9Z"
      />
    );
  else if (suit === 'd') shape = <path {...common} d="M10 1 17.5 10 10 19 2.5 10Z" />;
  else if (suit === 's')
    shape = (
      <path
        {...common}
        d="M10 1S1 7.8 1 12.4c0 2.6 2 4.4 4.4 4.4 1.6 0 3-.8 3.8-2-.2 2-1 3.4-2.7 4.2h7c-1.7-.8-2.5-2.2-2.7-4.2.8 1.2 2.2 2 3.8 2 2.4 0 4.4-1.8 4.4-4.4C19 7.8 10 1 10 1Z"
      />
    );
  else
    shape = (
      <path
        {...common}
        d="M10 1.2a4.3 4.3 0 0 0-3.9 6.1A4.3 4.3 0 1 0 8.9 15c-.2 1.8-1 3-2.4 3.8h7c-1.4-.8-2.2-2-2.4-3.8a4.3 4.3 0 1 0 2.8-7.7A4.3 4.3 0 0 0 10 1.2Z"
      />
    );
  return <g transform={`translate(${cx - size / 2} ${cy - size / 2}) scale(${k})`}>{shape}</g>;
}

// Emblems, drawn in a 60-wide box centred on x = 30.

function Crown({ fill, detail }: { fill: string; detail: string }) {
  return (
    <g>
      <path
        d="M12 58 8 34l11 11 11-17 11 17 11-11-4 24Z"
        fill={fill}
        stroke={detail}
        strokeWidth="1.2"
        strokeLinejoin="round"
      />
      <circle cx="8" cy="33" r="3" fill={fill} stroke={detail} strokeWidth="1" />
      <circle cx="30" cy="26.5" r="3.2" fill={fill} stroke={detail} strokeWidth="1" />
      <circle cx="52" cy="33" r="3" fill={fill} stroke={detail} strokeWidth="1" />
      <rect x="11" y="58" width="38" height="8" rx="1.5" fill={detail} />
      <circle cx="21" cy="62" r="1.8" fill={fill} />
      <circle cx="30" cy="62" r="2.2" fill={fill} />
      <circle cx="39" cy="62" r="1.8" fill={fill} />
    </g>
  );
}

function Tiara({ fill, detail }: { fill: string; detail: string }) {
  // A sunburst tiara: graduated spikes with pearls on a curved band.
  const spikes = [-3, -2, -1, 0, 1, 2, 3];
  return (
    <g>
      {spikes.map((i) => {
        const h = 26 - Math.abs(i) * 5.5;
        const bx = 30 + i * 6.2;
        const by = 56 - (9 - Math.abs(i) * Math.abs(i)) * 0.9;
        const tx = 30 + i * 7.4;
        const ty = by - h;
        return (
          <g key={i}>
            <path
              d={`M${bx - 2.6} ${by}L${tx} ${ty}L${bx + 2.6} ${by}Z`}
              fill={fill}
              stroke={detail}
              strokeWidth="1"
              strokeLinejoin="round"
            />
            <circle
              cx={tx}
              cy={ty - 1.5}
              r={i === 0 ? 4 : 2.4}
              fill={i === 0 ? detail : fill}
              stroke={detail}
              strokeWidth="1"
            />
          </g>
        );
      })}
      <path
        d="M7 64Q30 50 53 64L53 57Q30 43 7 57Z"
        fill={fill}
        stroke={detail}
        strokeWidth="1.2"
        strokeLinejoin="round"
      />
      <circle cx="30" cy="54" r="2.4" fill={detail} />
      <circle cx="20" cy="56.5" r="1.5" fill={detail} />
      <circle cx="40" cy="56.5" r="1.5" fill={detail} />
    </g>
  );
}

function Cap({ fill, detail }: { fill: string; detail: string }) {
  return (
    <g>
      {/* feather */}
      <path
        d="M36 44Q40 24 54 16 48 30 44 46Z"
        fill={detail}
        stroke={fill}
        strokeWidth="1"
        strokeLinejoin="round"
      />
      <path d="M38 44Q43 30 52 19" fill="none" stroke={fill} strokeWidth="0.8" />
      {/* cap */}
      <path
        d="M9 60Q9 40 30 38 51 40 51 60Z"
        fill={fill}
        stroke={detail}
        strokeWidth="1.2"
        strokeLinejoin="round"
      />
      <rect x="6" y="58" width="48" height="7" rx="3.5" fill={detail} />
      <circle cx="30" cy="48" r="3" fill={detail} />
    </g>
  );
}

function Emblem({ rank, fill, detail }: { rank: string; fill: string; detail: string }) {
  if (rank === 'K') return <Crown fill={fill} detail={detail} />;
  if (rank === 'Q') return <Tiara fill={fill} detail={detail} />;
  return <Cap fill={fill} detail={detail} />;
}

// ---- Portraits (half figure in a 60x60 box, mirrored) --------------------------------------
/** The panel for J, Q and K: right of the index, nearly the card's full height. */
const FRAME = { x: 40, y: 9, w: 53, h: 122 };

function Frame() {
  const { x, y, w, h } = FRAME;
  return (
    <>
      <rect x={x} y={y} width={w} height={h} rx="5" fill={CREAM} stroke={GOLD} strokeWidth="2" />
      <rect
        x={x + 3}
        y={y + 3}
        width={w - 6}
        height={h - 6}
        rx="3"
        fill="none"
        stroke={GOLD}
        strokeWidth="0.7"
      />
    </>
  );
}

function CrestArt({ rank, suit }: { rank: string; suit: Suit }) {
  if (rank === 'A')
    return (
      <>
        <circle cx="60" cy="83" r="31" fill="none" stroke={GOLD} strokeWidth="2" />
        <circle cx="60" cy="83" r="27" fill={CREAM} stroke={GOLD} strokeWidth="0.7" />
        {[0, 90, 180, 270].map((a) => (
          <path key={a} d="M60 48l3 4-3 4-3-4Z" fill={GOLD} transform={`rotate(${a} 60 83)`} />
        ))}
        <SuitShape suit={suit} cx={60} cy={83} size={38} />
      </>
    );
  return (
    <>
      <Frame />
      <g transform={`translate(${FRAME.x} ${FRAME.y + 12}) scale(${FRAME.w / 60})`}>
        <Emblem rank={rank} fill={GOLD_LIGHT} detail="currentColor" />
      </g>
      <SuitShape suit={suit} cx={FRAME.x + FRAME.w / 2} cy={100} size={22} />
    </>
  );
}

/** The artwork for J, Q, K and A; null for other ranks. */
export function CardArt({ rank, suit }: { rank: string; suit: Suit }) {
  if (!'JQKA'.includes(rank)) return null;
  return (
    <svg
      aria-hidden="true"
      viewBox="0 0 100 140"
      preserveAspectRatio="none"
      className="pointer-events-none absolute inset-0 size-full"
    >
      <CrestArt rank={rank} suit={suit} />
    </svg>
  );
}
