import { render, screen, within } from '@testing-library/react';
import { MemoryRouter } from 'react-router';
import { describe, expect, it } from 'vitest';
import { ProfileLink } from './ProfileLink.tsx';
import { ShellFooter } from './ShellFooter.tsx';
import { ShellHeader } from './ShellHeader.tsx';

describe('ShellHeader', () => {
  const tabs = [
    { to: '/home', label: 'Home', badge: { count: 2, label: '2 messages' } },
    { to: '/rules', label: 'Rules', showFrom: 'sm' as const },
    { to: '/admin', label: 'Admin', showFrom: 'lg' as const },
  ];

  it('shows every tab in the header row and only "always" tabs in the phone row', () => {
    render(
      <MemoryRouter initialEntries={['/home']}>
        <ShellHeader
          logo={<span>Logo</span>}
          tabs={tabs}
          end={<button type="button">Out</button>}
        />
      </MemoryRouter>,
    );
    const [wide, phone] = screen.getAllByRole('navigation', { name: 'Main' });
    expect(
      within(wide)
        .getAllByRole('link')
        .map((a) => a.getAttribute('href')),
    ).toEqual(['/home', '/rules', '/admin']);
    expect(
      within(phone)
        .getAllByRole('link')
        .map((a) => a.getAttribute('href')),
    ).toEqual(['/home']);
    expect(within(wide).getByRole('link', { name: 'Rules' }).closest('li')).toHaveClass(
      'hidden',
      'sm:block',
    );
    expect(within(wide).getByRole('link', { name: 'Admin' }).closest('li')).toHaveClass(
      'hidden',
      'lg:block',
    );
    expect(within(wide).getByRole('link', { name: /^Home.*2 messages$/ })).toHaveAttribute(
      'data-tour',
      'tab-home',
    );
    expect(screen.getByRole('button', { name: 'Out' })).toBeInTheDocument();
  });

  it('shows no badge for a zero count', () => {
    render(
      <MemoryRouter>
        <ShellHeader
          logo={null}
          tabs={[{ to: '/home', label: 'Home', badge: { count: 0, label: '0 x' } }]}
        />
      </MemoryRouter>,
    );
    expect(screen.getAllByRole('link', { name: 'Home' })).toHaveLength(2);
  });
});

describe('ProfileLink', () => {
  it('names waiting items for screen readers', () => {
    render(
      <MemoryRouter>
        <ProfileLink
          to="/me"
          name="dana"
          picture={<span />}
          badge={{ count: 1, label: '1 request' }}
        />
      </MemoryRouter>,
    );
    expect(screen.getByRole('link', { name: 'Your profile, 1 request' })).toHaveAttribute(
      'href',
      '/me',
    );
  });
});

describe('ShellFooter', () => {
  it('opens social links in a new tab and hides phone-only links from sm up', () => {
    render(
      <MemoryRouter>
        <ShellFooter
          social={[{ label: 'GitHub', href: 'https://github.com/x', icon: <svg /> }]}
          links={[
            { to: '/rules', label: 'Rules', only: 'phone', tour: 'footer-rules' },
            { to: '/terms', label: 'Terms' },
          ]}
          note="© 2026"
        />
      </MemoryRouter>,
    );
    const social = within(screen.getByRole('list', { name: 'Social media' })).getByRole('link');
    expect(social).toHaveAttribute('target', '_blank');
    expect(social).toHaveAccessibleName('GitHub (opens in a new tab)');
    expect(screen.getByRole('link', { name: 'Rules' })).toHaveClass('sm:hidden');
    expect(screen.getByRole('link', { name: 'Rules' })).toHaveAttribute(
      'data-tour',
      'footer-rules',
    );
    expect(screen.getByRole('link', { name: 'Terms' })).not.toHaveClass('sm:hidden');
    expect(screen.getByText('© 2026')).toBeInTheDocument();
  });
});
