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
| `app-shell/` (`@sanath-upadhya/app-shell`)         | Page frame: header with tabs and count badges, profile link, footer with social and page links                  |
| `friends/` (`@sanath-upadhya/friends`)             | Friends card, friends online, requests notice, presence avatar; talks to `friends-starter`                      |
| `auth/` (`@sanath-upadhya/auth`)                   | Sign in, sign-up with an emailed code, forgot password, route guards, session store; talks to `auth-starter`    |
| `chat/` (`@sanath-upadhya/chat`)                   | Chat panel, phone sheet and strip, speech bubbles, mutes card; talks to `chat-starter`                          |

The packages are published to npmjs.com by `libs-v*` tags (how-to, setup and how they are built:
`docs/libraries.md`). The app reads their TypeScript source through the `@sanath-upadhya/source`
export condition; `npm run build` in a package makes the `dist/` everyone else gets. Inside a
package, relative imports name the file with its extension (`./Button.tsx`).

The plan for which pieces move here, and in what order: `docs/architecture.md` ("Modules").
