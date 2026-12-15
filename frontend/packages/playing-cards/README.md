# @sanath-upadhya/playing-cards

Playing cards for React and Tailwind 4: `PlayingCard` (two-character codes such as `As`, `Td`; sizes
`xs` to `lg`, optional four-colour deck, face-down backs, court-card art) and `ChipIcon`.

```css
@import 'tailwindcss';
@import '@sanath-upadhya/playing-cards/theme.css'; /* suit colours */
```

```tsx
import { PlayingCard } from '@sanath-upadhya/playing-cards';

<PlayingCard code="Qh" size="sm" fourColor />;
```

`@sanath-upadhya/playing-cards/core` has the React-free helpers (`cardName`, `SUIT_SYMBOL`,
`SUIT_NAME`, `Suit`). Needs React 19 and Tailwind 4.
