# Hold'em frontend

React + TypeScript single-page app, built with Vite. Styling: Tailwind CSS with the design tokens in
`src/index.css`.

## Layout

| Folder          | Contents                                                                                                               |
| --------------- | ---------------------------------------------------------------------------------------------------------------------- |
| `src/core/`     | Plain TypeScript, no React: API client, generated API types, login state, validation. Reusable by a future mobile app. |
| `src/ui/`       | Shared components: `Button`, `TextField`, `Alert`, `PlayingCard`, `Logo`.                                              |
| `src/features/` | Screens: `auth/` (sign in, register), `lobby/`.                                                                        |
| `src/app/`      | Wiring: services, routes, route guards.                                                                                |

## Commands

Requires Node 26 (`brew install node@26`, or use the Docker commands in the root README).

```bash
npm ci               # install dependencies
npm run dev          # http://localhost:5173, /api forwarded to the backend on :8080
npm test             # unit and component tests (Vitest)
npm run lint         # oxlint
npm run typecheck    # TypeScript
npm run format       # Prettier
npm run build        # production build into dist/
npm run gen:api      # regenerate src/core/api/schema.ts from the running backend's /v3/api-docs
```

Run `npm run gen:api` whenever the backend's API changes, and commit the regenerated file.
