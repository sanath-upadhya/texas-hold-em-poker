import { screen, within } from '@testing-library/react';
import { describe, expect, it } from 'vitest';
import { alice, json, mockFetch, renderApp, validSession, withLobby } from '../test/helpers';

const EXPECTED_LINKS = [
  ['Facebook', 'https://www.facebook.com/'],
  ['Instagram', 'https://www.instagram.com/'],
  ['X', 'https://x.com/sanathupadhya'],
  ['LinkedIn', 'https://www.linkedin.com/in/sanath-upadhya'],
  ['GitHub', 'https://github.com/sanath-upadhya'],
];

function footer() {
  return screen.getByRole('contentinfo');
}

describe('Site footer', () => {
  it.each(['/login', '/register', '/register/verify', '/terms', '/privacy'])(
    'is on the public page %s',
    (path) => {
      renderApp(path);
      expect(footer()).toBeInTheDocument();
    },
  );

  it.each(['/lobby', '/rules'])('is on the signed-in page %s', (path) => {
    mockFetch(withLobby(() => json(200, alice)));
    renderApp(path, validSession());
    expect(footer()).toBeInTheDocument();
  });

  it('links to each social network in a new tab', () => {
    renderApp('/login');
    const list = within(footer()).getByRole('list', { name: 'Social media' });
    const links = within(list).getAllByRole('link');
    expect(links.map((a) => [a.getAttribute('title'), a.getAttribute('href')])).toEqual(
      EXPECTED_LINKS,
    );
    for (const link of links) {
      expect(link).toHaveAttribute('target', '_blank');
      expect(link).toHaveAttribute('rel', 'noopener noreferrer');
      expect(link).toHaveAccessibleName(/\(opens in a new tab\)$/);
    }
  });

  it('opens the Terms and Conditions page when signed out', async () => {
    const { user, router } = renderApp('/login');
    await user.click(within(footer()).getByRole('link', { name: 'Terms and Conditions' }));
    expect(router.state.location.pathname).toBe('/terms');
    expect(
      screen.getByRole('heading', { level: 1, name: 'Terms and Conditions' }),
    ).toBeInTheDocument();
  });

  it('opens the Terms and Conditions page when signed in', async () => {
    mockFetch(withLobby(() => json(200, alice)));
    const { user, router } = renderApp('/lobby', validSession());
    await user.click(within(footer()).getByRole('link', { name: 'Terms and Conditions' }));
    expect(router.state.location.pathname).toBe('/terms');
    expect(
      screen.getByRole('heading', { level: 1, name: 'Terms and Conditions' }),
    ).toBeInTheDocument();
  });

  it('opens the Privacy policy when signed out', async () => {
    const { user, router } = renderApp('/login');
    await user.click(within(footer()).getByRole('link', { name: 'Privacy policy' }));
    expect(router.state.location.pathname).toBe('/privacy');
    expect(screen.getByRole('heading', { level: 1, name: 'Privacy policy' })).toBeInTheDocument();
  });
});
