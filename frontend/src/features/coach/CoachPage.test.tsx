import { screen } from '@testing-library/react';
import { beforeEach, describe, expect, it } from 'vitest';
import { alice, json, mockFetch, renderApp, validSession, withLobby } from '../../test/helpers';
import { report } from '../../test/coachFixtures';

describe('Coach page', () => {
  beforeEach(() => localStorage.clear());

  it('has its own tab, shows the summary and opens sections on click', async () => {
    const fetch = mockFetch(
      withLobby((url) => {
        if (url.startsWith('/api/coach')) return json(200, report());
        return json(200, alice);
      }),
    );
    const { user, router } = renderApp('/lobby', validSession());

    await user.click((await screen.findAllByRole('link', { name: 'Coach' }))[0]);

    expect(await screen.findByText('Loose and passive')).toBeInTheDocument();
    expect(screen.getByText('From 1,284 hands. Only you can see this.')).toBeInTheDocument();
    expect(screen.getByText('−6.2')).toBeInTheDocument();
    expect(fetch.mock.calls.map((c) => c[0])).toContain('/api/coach?source=real&period=90');
    // The trend is always there; sections stay shut until clicked.
    expect(screen.getByRole('heading', { name: 'Last 12 weeks' })).toBeInTheDocument();
    const leaks = screen.getByRole('button', { name: /Things to work on/ });
    expect(leaks).toHaveAttribute('aria-expanded', 'false');
    expect(screen.queryByText(/raise only 9%/)).not.toBeInTheDocument();

    await user.click(leaks);
    const leak = screen.getByRole('button', { name: /You call before the flop far more/ });
    expect(leak).toHaveTextContent('You play 38% of hands but raise only 9%');
    await user.click(leak);
    const example = screen.getByRole('link', { name: /Early seat · folded on the turn/ });
    expect(example).toHaveTextContent('−140');
    await user.click(example);
    expect(router.state.location.pathname).toBe('/history/hands/-91');
  });

  it('switches hands and period', async () => {
    const fetch = mockFetch((url) => {
      if (url.startsWith('/api/coach')) return json(200, report());
      return json(200, alice);
    });
    const { user, router } = renderApp('/coach', validSession());

    await user.click(await screen.findByRole('radio', { name: 'Both' }));
    await user.selectOptions(screen.getByRole('combobox', { name: 'Period' }), 'all');

    expect(fetch.mock.calls.map((c) => c[0])).toContain('/api/coach?source=both&period=all');
    expect(router.state.location.search).toBe('?source=both&period=all');
  });

  it('asks for more hands below the minimum', async () => {
    mockFetch((url) => {
      if (url.startsWith('/api/coach'))
        return json(200, report({ hands: 12, style: null, leaks: [], strengths: [] }));
      return json(200, alice);
    });
    renderApp('/coach', validSession());

    expect(await screen.findByText('Play a few more hands')).toBeInTheDocument();
    expect(screen.getByRole('progressbar', { name: 'Hands played' })).toHaveAttribute(
      'aria-valuenow',
      '12',
    );
    expect(screen.queryByRole('button', { name: /Things to work on/ })).not.toBeInTheDocument();
    expect(screen.getByRole('heading', { name: 'Last 12 weeks' })).toBeInTheDocument();
  });
});
