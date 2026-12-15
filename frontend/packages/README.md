# Frontend packages

Reusable pieces of the frontend, one folder per npm package (`@sanath-upadhya/<name>`), set up as
npm workspaces of the app in `frontend/`. The app depends on them like any other package, and
`npm ci` in `frontend/` links them in.

Each package keeps a React-free `core` entry next to its React parts, so the planned mobile app
(Capacitor) can use the same code. The plan for which pieces move here, and in what order:
`docs/architecture.md` ("Modules").
