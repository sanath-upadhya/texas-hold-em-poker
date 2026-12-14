import { Link } from 'react-router';
import { SocialIcon, type SocialNetwork } from '../ui/SocialIcons';

/** For now each link opens the network's home page; swap in the real profile URLs later. */
const SOCIAL_LINKS: { network: SocialNetwork; label: string; href: string }[] = [
  { network: 'facebook', label: 'Facebook', href: 'https://www.facebook.com/' },
  { network: 'instagram', label: 'Instagram', href: 'https://www.instagram.com/' },
  { network: 'x', label: 'X', href: 'https://x.com/sanathupadhya' },
  { network: 'linkedin', label: 'LinkedIn', href: 'https://www.linkedin.com/in/sanath-upadhya' },
  { network: 'github', label: 'GitHub', href: 'https://github.com/sanath-upadhya' },
];

/** Read once at load: the copyright year doesn't need to update mid-session. */
const YEAR = new Date().getFullYear();

/** Footer on every page: social links, Terms and Conditions, Privacy policy, copyright. */
export function SiteFooter() {
  return (
    <footer className="border-t border-border px-4 py-5 md:px-7">
      <div className="flex flex-col items-center gap-3 sm:flex-row sm:justify-between">
        <ul aria-label="Social media" className="flex items-center gap-1">
          {SOCIAL_LINKS.map((link) => (
            <li key={link.network}>
              <a
                href={link.href}
                target="_blank"
                rel="noopener noreferrer"
                aria-label={`${link.label} (opens in a new tab)`}
                title={link.label}
                className="grid size-11 place-items-center rounded-lg text-muted transition-colors hover:bg-surface hover:text-text"
              >
                <SocialIcon network={link.network} />
              </a>
            </li>
          ))}
        </ul>
        <div className="flex flex-wrap items-center justify-center gap-x-4 text-sm text-muted">
          {/* Phones have no room for a Rules tab in the header. */}
          <Link
            to="/rules"
            data-tour="footer-rules"
            className="inline-flex min-h-11 items-center underline-offset-4 hover:text-text hover:underline sm:hidden"
          >
            Rules
          </Link>
          <Link
            to="/terms"
            className="inline-flex min-h-11 items-center underline-offset-4 hover:text-text hover:underline"
          >
            Terms and Conditions
          </Link>
          <Link
            to="/privacy"
            className="inline-flex min-h-11 items-center underline-offset-4 hover:text-text hover:underline"
          >
            Privacy policy
          </Link>
          <span>© {YEAR} Hold'em · Play chips only</span>
        </div>
      </div>
    </footer>
  );
}
