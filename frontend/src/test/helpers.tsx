import { render } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { createMemoryRouter, RouterProvider } from 'react-router';
import { vi } from 'vitest';
import { AppProviders } from '../app/AppProviders';
import { routes } from '../app/routes';
import { createServices } from '../app/services';
import { memoryTokenStorage, type StoredSession } from '../core/auth/tokenStorage';

export const alice = {
  id: '3f2a9c1e-0000-4000-8000-000000000001',
  username: 'alice',
  email: 'alice@example.com',
  chipBalance: 50_000,
  avatar: 'FOX' as const,
  createdAt: '2026-11-02T15:00:00Z',
  role: 'PLAYER' as 'PLAYER' | 'ANALYTICS' | 'ADMIN',
  appearOffline: false,
  showTableChat: true,
  coachHints: true,
  // An account from before the tours: the lobby tour doesn't start by itself.
  toursSeen: ['lobby', 'table'] as string[],
  termsAccepted: true,
};

export function authResponse(user = alice) {
  return { accessToken: 'token-123', tokenType: 'Bearer', expiresIn: 14_400, user };
}

export function pendingResponse(overrides: Partial<Record<string, unknown>> = {}) {
  return {
    registrationId: '7b0c2d4e-0000-4000-8000-000000000002',
    email: 'a•••@example.com',
    expiresInSeconds: 600,
    resendInSeconds: 60,
    ...overrides,
  };
}

/** Puts a pending registration in sessionStorage, as the register page does. */
export function storePending(overrides: { expiresAt?: number; resendAt?: number } = {}) {
  sessionStorage.setItem(
    'holdem.pendingRegistration',
    JSON.stringify({
      registrationId: '7b0c2d4e-0000-4000-8000-000000000002',
      email: 'a•••@example.com',
      expiresAt: Date.now() + 600_000,
      resendAt: Date.now() + 60_000,
      ...overrides,
    }),
  );
}

export function json(status: number, body: unknown): Response {
  return new Response(JSON.stringify(body), {
    status,
    headers: { 'Content-Type': 'application/json' },
  });
}

type Handler = (url: string, init: RequestInit) => Response | Promise<Response>;

/**
 * What `GET /api/chat/mutes` answers in every test (the table and the profile load it). Reset to
 * nobody by each `mockFetch`; a test can set it after.
 */
export const chatMutes: { list: unknown[] } = { list: [] };

/**
 * What `GET /api/invites` answers in every test (the profile's Invite friends card loads it).
 * Reset by each `mockFetch`; a test can set it after.
 */
export const personalInvites: { response: Record<string, unknown>; notices: unknown[] } = {
  response: {},
  notices: [],
};

const RULES = { bonusChips: 2000, handsNeeded: 5 };
export function invitesResponse(overrides: Record<string, unknown> = {}) {
  return {
    code: 'K7QM42AB',
    joined: [],
    ...RULES,
    monthlyCap: 10,
    paidThisMonth: 0,
    earnedChips: 0,
    paused: false,
    ...overrides,
  };
}

/** Replaces fetch; each call is answered by `handler`. Returns the mock to inspect calls. */
export function mockFetch(handler: Handler) {
  chatMutes.list = [];
  personalInvites.response = invitesResponse();
  personalInvites.notices = [];
  const fn = vi.fn((input: RequestInfo | URL, init: RequestInit = {}) => {
    const get = (init.method ?? 'GET') === 'GET';
    return Promise.resolve(
      String(input) === '/api/chat/mutes' && get
        ? json(200, chatMutes.list)
        : String(input) === '/api/invites' && get
          ? json(200, personalInvites.response)
          : String(input) === '/api/invites/notices' && get
            ? json(200, { notices: personalInvites.notices, ...RULES })
            : handler(String(input), init),
    );
  });
  vi.stubGlobal('fetch', fn);
  return fn;
}

/** Answers the lobby's table lists with no tables, and everything else with `handler`. */
export function withLobby(handler: Handler): Handler {
  return (url, init) =>
    url === '/api/tables/levels' || url === '/api/tables/speeds' || url === '/api/private-tables'
      ? json(200, [])
      : url === '/api/private-tables/invitations'
        ? json(200, { pollSeconds: 30, invites: [] })
        : handler(url, init);
}

/**
 * Renders the real app (routes, guards, services) at `path`, with in-memory token storage. Pass
 * several paths to start with a browser history: the app opens at the last one.
 */
export function renderApp(path: string | string[], session: StoredSession | null = null) {
  const services = createServices(memoryTokenStorage(session));
  const initialEntries = typeof path === 'string' ? [path] : path;
  const router = createMemoryRouter(routes, {
    initialEntries,
    initialIndex: initialEntries.length - 1,
  });
  const user = userEvent.setup();
  const view = render(
    <AppProviders services={services}>
      <RouterProvider router={router} />
    </AppProviders>,
  );
  return { ...view, user, router, services };
}

export const validSession = (): StoredSession => ({
  token: 'saved-token',
  expiresAt: Date.now() + 60 * 60 * 1000,
});
