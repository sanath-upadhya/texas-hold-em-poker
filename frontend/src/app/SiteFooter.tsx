import { ShellFooter, type SocialLink } from '@sanath-upadhya/app-shell';
import type { FooterLink } from '@sanath-upadhya/app-shell/core';
import { SocialIcon } from '../ui/SocialIcons';

/** Facebook and Instagram open the networks' home pages; the rest are Sanath's profiles. */
const SOCIAL_LINKS: SocialLink[] = [
  { label: 'Facebook', href: 'https://www.facebook.com/', icon: <SocialIcon network="facebook" /> },
  {
    label: 'Instagram',
    href: 'https://www.instagram.com/',
    icon: <SocialIcon network="instagram" />,
  },
  { label: 'X', href: 'https://x.com/sanathupadhya', icon: <SocialIcon network="x" /> },
  {
    label: 'LinkedIn',
    href: 'https://www.linkedin.com/in/sanath-upadhya',
    icon: <SocialIcon network="linkedin" />,
  },
  {
    label: 'GitHub',
    href: 'https://github.com/sanath-upadhya',
    icon: <SocialIcon network="github" />,
  },
];

const LINKS: FooterLink[] = [
  // Phones have no room for a Rules tab in the header.
  { to: '/rules', label: 'Rules', only: 'phone', tour: 'footer-rules' },
  { to: '/terms', label: 'Terms and Conditions' },
  { to: '/privacy', label: 'Privacy policy' },
];

/** Read once at load: the copyright year doesn't need to update mid-session. */
const YEAR = new Date().getFullYear();

/** Footer on every page: social links, Terms and Conditions, Privacy policy, copyright. */
export function SiteFooter() {
  return (
    <ShellFooter social={SOCIAL_LINKS} links={LINKS} note={`© ${YEAR} Hold'em · Play chips only`} />
  );
}
