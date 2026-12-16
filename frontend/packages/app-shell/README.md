# @sanath-upadhya/app-shell

The frame around every page of a React Router app on Tailwind 4: a header with tabs (each shown
from a screen size up, with an optional count badge), a profile link with a dot, a footer with
social icons and page links, and the page frame that puts them around the current route. Your logo,
tabs, links and the right side of the header come in as props, so it carries nothing of the app it
came from. It uses the design tokens of `@sanath-upadhya/ui`.

```bash
npm install @sanath-upadhya/app-shell @sanath-upadhya/ui
```

```css
/* src/index.css, after Tailwind */
@import '@sanath-upadhya/ui/theme.css';
@import '@sanath-upadhya/app-shell/theme.css';
```

```tsx
import {
  ProfileLink,
  ShellFooter,
  ShellFrame,
  ShellHeader,
  countLabel,
} from '@sanath-upadhya/app-shell';

const tabs = [
  { to: '/', label: 'Home', badge: { count: 2, label: countLabel(2, 'message', 'messages') } },
  { to: '/reports', label: 'Reports', showFrom: 'sm' }, // hidden on phones
];

function Header() {
  return (
    <ShellHeader
      logo={<MyLogo />}
      tabs={tabs}
      end={<ProfileLink to="/profile" name="Ada" picture={<MyAvatar />} />}
    />
  );
}

// Route element of the layout route; children render in its <Outlet />.
<ShellFrame
  footer={<ShellFooter social={[]} links={[{ to: '/terms', label: 'Terms' }]} note="© 2026" />}
/>;
```

Tabs carry `data-tour="tab-<path>"` (from `tabTourName`) for guided tours. `/core` has the types
and helpers without React.
