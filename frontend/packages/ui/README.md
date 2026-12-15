# @sanath-upadhya/ui

Shared React UI kit for Tailwind 4 apps: design tokens, `Button`, `TextField`, `CodeInput`, `Alert`,
form controls (`Field`, `Segmented`, `StepButton`), `useNow`, and number/date formatting.

```css
@import 'tailwindcss';
@import '@sanath-upadhya/ui/theme.css'; /* tokens (bg-surface, text-muted, bg-accent, ...) + base styles */
```

```tsx
import { Button, TextField, formatChips } from '@sanath-upadhya/ui';
```

`@sanath-upadhya/ui/core` has the React-free helpers (`formatChips`, `formatDate`, `formatCountdown`).
Override any token in your own `@theme` block. Needs React 19 and Tailwind 4.
