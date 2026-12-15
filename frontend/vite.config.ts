/// <reference types="vitest/config" />
import tailwindcss from '@tailwindcss/vite';
import react from '@vitejs/plugin-react';
import { defaultClientConditions, defaultServerConditions, defineConfig } from 'vite';

// During `npm run dev`, /api is forwarded to the backend so the browser sees one origin
// (same as nginx does in the container). Override with API_PROXY_TARGET if needed.
const apiTarget = process.env.API_PROXY_TARGET ?? 'http://localhost:8080';

// The packages in packages/* export their TypeScript source under this condition, so the app,
// its tests and the Docker build use src/ directly; only npm publish builds their dist/.
const sourceCondition = '@sanath-upadhya/source';

export default defineConfig({
  plugins: [react(), tailwindcss()],
  resolve: { conditions: [sourceCondition, ...defaultClientConditions] },
  ssr: { resolve: { conditions: [sourceCondition, ...defaultServerConditions] } },
  server: {
    port: 5173,
    proxy: {
      '/api': { target: apiTarget, changeOrigin: true },
      '/ws': { target: apiTarget, changeOrigin: true, ws: true },
    },
  },
  test: {
    environment: 'jsdom',
    setupFiles: ['./src/test/setup.ts'],
    restoreMocks: true,
    unstubGlobals: true,
  },
});
