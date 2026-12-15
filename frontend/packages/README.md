# Frontend packages

Reusable pieces of the frontend, one folder per npm package (`@sanath-upadhya/<name>`), set up as
npm workspaces of the app in `frontend/`. The app depends on them like any other package, and
`npm ci` in `frontend/` links them in.

Each package keeps a React-free `core` entry next to its React parts, so the planned mobile app
(Capacitor) can use the same code, and a `theme.css` for Tailwind 4 that the app imports after
Tailwind (it also tells Tailwind to scan the package for class names).

| Package                                            | What                                                                                                            |
| -------------------------------------------------- | --------------------------------------------------------------------------------------------------------------- |
| `ui/` (`@sanath-upadhya/ui`)                       | Design tokens and base styles, `Button`, `TextField`, `CodeInput`, `Alert`, form controls, `useNow`, formatting |
| `playing-cards/` (`@sanath-upadhya/playing-cards`) | `PlayingCard`, court-card art, `ChipIcon`, suit colours, card names                                             |

For now the packages export their TypeScript source (`exports` point at `src/`), which Vite and
`tsc` read directly; a build step for publishing comes with the publishing workflow.

The plan for which pieces move here, and in what order: `docs/architecture.md` ("Modules").
