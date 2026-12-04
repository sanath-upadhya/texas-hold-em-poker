import type { ReactNode } from 'react';
import type { Avatar } from '../core/api/types';

/*
 * Artwork for the preset avatars. The list itself comes from the backend (the generated `Avatar`
 * type), so a new avatar there fails the type check here until it has artwork.
 * Each one is drawn on a 64×64 canvas; the Avatar component clips it to a circle.
 */

export interface AvatarArt {
  label: string;
  /** Background colour behind the artwork. */
  bg: string;
  art: ReactNode;
}

const HEART = 'M32 50C18 40 12 33 12 25a9.5 9.5 0 0 1 20-4a9.5 9.5 0 0 1 20 4c0 8-6 15-20 25Z';
const SPADE = 'M32 12C18 22 12 29 12 35a9.5 9.5 0 0 0 20 4a9.5 9.5 0 0 0 20-4c0-6-6-13-20-23Z';
const STEM = 'M32 36L25.5 52h13Z';

const CARD_BG = '#eef2f6';
const FELT = 'radial-gradient(circle at 50% 40%, var(--color-felt-light), var(--color-felt-dark))';
const INK = '#111827';

const poker = {
  SPADE: {
    label: 'Spade',
    bg: CARD_BG,
    art: (
      <g fill="var(--color-suit-black)">
        <path d={SPADE} />
        <path d={STEM} />
      </g>
    ),
  },
  HEART: {
    label: 'Heart',
    bg: CARD_BG,
    art: <path d={HEART} fill="var(--color-suit-red)" />,
  },
  DIAMOND: {
    label: 'Diamond',
    bg: CARD_BG,
    art: <path d="M32 10L49 32L32 54L15 32Z" fill="var(--color-suit-blue)" />,
  },
  CLUB: {
    label: 'Club',
    bg: CARD_BG,
    art: (
      <g fill="var(--color-suit-green)">
        <circle cx="32" cy="21" r="8.5" />
        <circle cx="21.5" cy="34" r="8.5" />
        <circle cx="42.5" cy="34" r="8.5" />
        <circle cx="32" cy="31" r="6" />
        <path d={STEM} />
      </g>
    ),
  },
  CHIP: {
    label: 'Chip',
    bg: FELT,
    art: (
      <g>
        <circle cx="32" cy="32" r="20" fill="var(--color-suit-red)" />
        <circle
          cx="32"
          cy="32"
          r="17.5"
          fill="none"
          stroke="#fff"
          strokeWidth="5"
          strokeDasharray="6.87 6.87"
        />
        <circle cx="32" cy="32" r="11" fill="#b91c1c" stroke="#fff" strokeWidth="1.5" />
        <path d={HEART} fill="#fff" transform="translate(24.3 24.6) scale(0.24)" />
      </g>
    ),
  },
  ACE: {
    label: 'Ace',
    bg: FELT,
    art: (
      <g>
        <rect
          x="17"
          y="11"
          width="30"
          height="42"
          rx="4"
          fill="#fff"
          transform="rotate(-8 32 32)"
        />
        <g transform="rotate(-8 32 32)" fill="var(--color-suit-black)">
          <text x="21" y="23" fontSize="10" fontWeight="800" fontFamily="var(--font-sans)">
            A
          </text>
          <path d={SPADE} transform="translate(21.6 21.6) scale(0.34)" />
          <path d={STEM} transform="translate(21.6 21.6) scale(0.34)" />
        </g>
      </g>
    ),
  },
  DEALER: {
    label: 'Dealer button',
    bg: '#243041',
    art: (
      <g>
        <circle cx="32" cy="34" r="19" fill="#9aa4b1" />
        <circle cx="32" cy="32" r="19" fill="#fff" />
        <circle cx="32" cy="32" r="15" fill="none" stroke="#d1d5db" strokeWidth="1.5" />
        <text
          x="32"
          y="40"
          textAnchor="middle"
          fontSize="22"
          fontWeight="800"
          fontFamily="var(--font-sans)"
          fill={INK}
        >
          D
        </text>
      </g>
    ),
  },
  CROWN: {
    label: 'Crown',
    bg: '#2e2346',
    art: (
      <g>
        <path d="M14 22L22 33L32 17L42 33L50 22L47 44H17Z" fill="var(--color-accent)" />
        <rect x="16" y="44" width="32" height="6" rx="1.5" fill="#b8892a" />
        <circle cx="14" cy="22" r="3" fill="var(--color-accent)" />
        <circle cx="32" cy="17" r="3" fill="var(--color-accent)" />
        <circle cx="50" cy="22" r="3" fill="var(--color-accent)" />
        <circle cx="32" cy="36" r="3" fill="var(--color-suit-red)" />
        <circle cx="23" cy="39" r="2" fill="var(--color-suit-blue)" />
        <circle cx="41" cy="39" r="2" fill="var(--color-suit-blue)" />
      </g>
    ),
  },
} satisfies Record<string, AvatarArt>;

const animals = {
  FOX: {
    label: 'Fox',
    bg: '#134e4a',
    art: (
      <g>
        <path d="M12 12L27 24H37L52 12L51 34L32 54L13 34Z" fill="#f97316" />
        <path d="M16 18L24 25L19 29Z M48 18L40 25L45 29Z" fill="#c2410c" />
        <path d="M13 34L32 54L25 37Z M51 34L32 54L39 37Z" fill="#fff7ed" />
        <circle cx="25" cy="33" r="2.6" fill={INK} />
        <circle cx="39" cy="33" r="2.6" fill={INK} />
        <circle cx="32" cy="50.5" r="2.6" fill={INK} />
      </g>
    ),
  },
  OWL: {
    label: 'Owl',
    bg: '#1e3a5f',
    art: (
      <g>
        <path d="M13 13L25 21L17 27Z M51 13L39 21L47 27Z" fill="#6b4226" />
        <ellipse cx="32" cy="38" rx="20" ry="20" fill="#8b5e3c" />
        <ellipse cx="32" cy="46" rx="11" ry="10" fill="#d6b48a" />
        <circle cx="24" cy="31" r="8" fill="#fff" />
        <circle cx="40" cy="31" r="8" fill="#fff" />
        <circle cx="24" cy="31" r="4" fill={INK} />
        <circle cx="40" cy="31" r="4" fill={INK} />
        <path d="M29 37H35L32 43Z" fill="#f59e0b" />
      </g>
    ),
  },
  CAT: {
    label: 'Cat',
    bg: '#3b2f4a',
    art: (
      <g>
        <path d="M14 32L16 12L30 22Z M50 32L48 12L34 22Z" fill="#9ca3af" />
        <path d="M18 24L19 17L25 22Z M46 24L45 17L39 22Z" fill="#f9a8d4" />
        <circle cx="32" cy="36" r="18" fill="#9ca3af" />
        <ellipse cx="25.5" cy="34" rx="2.6" ry="3.6" fill="#4ade80" />
        <ellipse cx="38.5" cy="34" rx="2.6" ry="3.6" fill="#4ade80" />
        <ellipse cx="25.5" cy="34" rx="1" ry="3" fill={INK} />
        <ellipse cx="38.5" cy="34" rx="1" ry="3" fill={INK} />
        <path d="M29.5 40H34.5L32 43Z" fill="#f472b6" />
        <path
          d="M30 45Q32 47 34 45 M12 39L24 41 M12 45L24 43 M52 39L40 41 M52 45L40 43"
          fill="none"
          stroke="#374151"
          strokeWidth="1.2"
          strokeLinecap="round"
        />
      </g>
    ),
  },
  BEAR: {
    label: 'Bear',
    bg: '#3f4a2a',
    art: (
      <g>
        <circle cx="17" cy="20" r="7.5" fill="#7c4a24" />
        <circle cx="47" cy="20" r="7.5" fill="#7c4a24" />
        <circle cx="17" cy="20" r="3.5" fill="#c08457" />
        <circle cx="47" cy="20" r="3.5" fill="#c08457" />
        <circle cx="32" cy="36" r="19" fill="#7c4a24" />
        <ellipse cx="32" cy="43" rx="9" ry="7" fill="#d4a373" />
        <ellipse cx="32" cy="40" rx="3.5" ry="2.5" fill={INK} />
        <path
          d="M32 42.5V45 M29 46Q32 48 35 46"
          fill="none"
          stroke={INK}
          strokeWidth="1.3"
          strokeLinecap="round"
        />
        <circle cx="25" cy="32" r="2.2" fill={INK} />
        <circle cx="39" cy="32" r="2.2" fill={INK} />
      </g>
    ),
  },
  PANDA: {
    label: 'Panda',
    bg: '#14532d',
    art: (
      <g>
        <circle cx="16" cy="20" r="7.5" fill={INK} />
        <circle cx="48" cy="20" r="7.5" fill={INK} />
        <circle cx="32" cy="36" r="19" fill="#f8fafc" />
        <ellipse cx="24" cy="34" rx="5" ry="6.5" fill={INK} transform="rotate(30 24 34)" />
        <ellipse cx="40" cy="34" rx="5" ry="6.5" fill={INK} transform="rotate(-30 40 34)" />
        <circle cx="24.5" cy="33" r="1.8" fill="#fff" />
        <circle cx="39.5" cy="33" r="1.8" fill="#fff" />
        <ellipse cx="32" cy="42" rx="3.2" ry="2.3" fill={INK} />
        <path
          d="M29 46.5Q32 48.5 35 46.5"
          fill="none"
          stroke={INK}
          strokeWidth="1.3"
          strokeLinecap="round"
        />
      </g>
    ),
  },
  SHARK: {
    label: 'Shark',
    bg: '#0c4a6e',
    art: (
      <g>
        <path d="M26 27L34 11L41 28Z" fill="#475569" />
        <path
          d="M5 36C17 22 40 22 50 31L60 22L57 36L60 50L50 41C40 50 17 50 5 36Z"
          fill="#64748b"
        />
        <path d="M7 37C17 46 36 48 48 41C36 43 20 43 7 37Z" fill="#e2e8f0" />
        <circle cx="15" cy="33" r="2.2" fill={INK} />
        <path
          d="M25 30V37 M28 29.5V37 M31 29.5V37"
          stroke="#334155"
          strokeWidth="1.3"
          strokeLinecap="round"
        />
        <path
          d="M8 39L11 41.5L13 39.5L15.5 42L17.5 40"
          fill="none"
          stroke="#fff"
          strokeWidth="1.2"
        />
      </g>
    ),
  },
  FROG: {
    label: 'Frog',
    bg: '#1f2a52',
    art: (
      <g>
        <circle cx="21" cy="25" r="8" fill="#4ade80" />
        <circle cx="43" cy="25" r="8" fill="#4ade80" />
        <ellipse cx="32" cy="39" rx="21" ry="14" fill="#4ade80" />
        <circle cx="21" cy="24" r="5" fill="#fff" />
        <circle cx="43" cy="24" r="5" fill="#fff" />
        <circle cx="21" cy="24.5" r="2.6" fill={INK} />
        <circle cx="43" cy="24.5" r="2.6" fill={INK} />
        <circle cx="17" cy="41" r="3" fill="#f9a8d4" opacity="0.8" />
        <circle cx="47" cy="41" r="3" fill="#f9a8d4" opacity="0.8" />
        <path
          d="M22 42Q32 50 42 42"
          fill="none"
          stroke="#166534"
          strokeWidth="2"
          strokeLinecap="round"
        />
      </g>
    ),
  },
  PENGUIN: {
    label: 'Penguin',
    bg: '#155e75',
    art: (
      <g>
        <circle cx="32" cy="34" r="20" fill="#1f2937" />
        <path
          d="M32 26C28 20 16 22 16 33C16 44 24 52 32 52C40 52 48 44 48 33C48 22 36 20 32 26Z"
          fill="#fff"
        />
        <circle cx="25.5" cy="33" r="2.4" fill={INK} />
        <circle cx="38.5" cy="33" r="2.4" fill={INK} />
        <path d="M27.5 38.5H36.5L32 45Z" fill="#f59e0b" />
        <circle cx="20.5" cy="41" r="2.5" fill="#fbcfe8" opacity="0.8" />
        <circle cx="43.5" cy="41" r="2.5" fill="#fbcfe8" opacity="0.8" />
      </g>
    ),
  },
} satisfies Record<string, AvatarArt>;

export const AVATAR_ART: Record<Avatar, AvatarArt> = { ...poker, ...animals };

/** The picker shows the presets in these groups. */
export const AVATAR_GROUPS: { label: string; avatars: Avatar[] }[] = [
  { label: 'Poker', avatars: Object.keys(poker) as Avatar[] },
  { label: 'Animals', avatars: Object.keys(animals) as Avatar[] },
];
