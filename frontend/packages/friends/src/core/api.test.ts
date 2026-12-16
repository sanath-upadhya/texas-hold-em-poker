import { describe, expect, it } from 'vitest';
import { createFriendsApi, type JsonFetch } from './api.ts';

describe('createFriendsApi', () => {
  it("calls friends-starter's endpoints through your request function", async () => {
    const calls: [string, unknown][] = [];
    const fetchJson = (async (path: string, init?: unknown) => {
      calls.push([path, init]);
      return undefined;
    }) as JsonFetch;
    const api = createFriendsApi(fetchJson);

    await api.list();
    await api.search('a b');
    await api.request('bob');
    await api.accept(7);
    await api.decline(8);
    await api.cancel(9);
    await api.remove('a/b');

    expect(calls).toEqual([
      ['/api/friends', undefined],
      ['/api/friends/search?q=a%20b', undefined],
      ['/api/friends/requests', { method: 'POST', json: { username: 'bob' } }],
      ['/api/friends/requests/7/accept', { method: 'POST' }],
      ['/api/friends/requests/8/decline', { method: 'POST' }],
      ['/api/friends/requests/9', { method: 'DELETE' }],
      ['/api/friends/a%2Fb', { method: 'DELETE' }],
    ]);
  });

  it('can live under another path', async () => {
    const paths: string[] = [];
    const api = createFriendsApi(
      (async (path: string) => {
        paths.push(path);
      }) as JsonFetch,
      '/social/friends',
    );
    await api.list();
    expect(paths).toEqual(['/social/friends']);
  });
});
