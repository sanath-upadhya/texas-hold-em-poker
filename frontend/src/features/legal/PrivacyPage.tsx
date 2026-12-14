import { MINIMUM_AGE, OPERATOR_NAME } from '../../core/legal/legal';
import { ContactEmail, LegalPage, List, PageLink, Section } from './LegalPage';

/** Privacy policy (GDPR notice). Public, so signed-out visitors can read it from the footer. */
export function PrivacyPage() {
  return (
    <LegalPage title="Privacy policy">
      <p className="leading-relaxed text-text-2">
        This policy explains what personal data Hold'em collects, why, how long it's kept, and the
        rights you have. Hold'em is a free play-chips poker site; there's no real money, no
        advertising, and we don't sell or share your data for marketing.
      </p>
      <Section id="privacy-controller" title="1. Who is responsible">
        <p>
          Hold'em is run by {OPERATOR_NAME}, a private individual, who is the controller of your
          personal data under the EU General Data Protection Regulation (GDPR). For anything about
          your data, email <ContactEmail />.
        </p>
      </Section>
      <Section id="privacy-collect" title="2. What we collect">
        <List>
          <li>
            <strong>Account:</strong> your username, email address, password (stored only as a
            one-way hash, never readable), avatar choice, settings (such as "Appear offline" and
            table chat on or off), when you joined, and when you accepted these terms.
          </li>
          <li>
            <strong>Play:</strong> your chip balance and chip history (sign-up chips, top-ups,
            buy-ins and cash-outs), the tables you sit at, and the hands you play, including your
            actions, cards and results. This includes your hands at practice tables against the
            bots.
          </li>
          <li>
            <strong>Social:</strong> friend requests and friends, private table invitations and
            memberships, who invited you or whom you invited, table chat messages you write, and the
            players you mute.
          </li>
          <li>
            <strong>Activity:</strong> when you were last active (to show friends whether you're
            online), and technical logs of requests to the site: time, address requested, your
            username, and your IP address.
          </li>
          <li>
            <strong>Emails:</strong> the 6-digit codes we send to confirm your address or reset your
            password (stored only as a hash).
          </li>
        </List>
        <p>
          We don't ask for your real name, address, phone number or payment details, and you
          shouldn't put them in your username or chat.
        </p>
      </Section>
      <Section id="privacy-why" title="3. Why we use it, and on what legal basis">
        <List>
          <li>
            <strong>To run the game you signed up for</strong> (contract, GDPR Art. 6(1)(b)): your
            account, sign-in, tables, chips, hand history, friends, private tables and chat, the
            Coach (how you play and what to work on, worked out from your own hands, practice hands
            included), and emails with your codes.
          </li>
          <li>
            <strong>To keep the site secure, fair and working</strong> (our legitimate interests,
            Art. 6(1)(f)): request logs, limits on failed sign-ins by account and IP address,
            spotting cheating and abuse (for invite bonuses we compare scrambled copies of the IP
            address you signed up from and last signed in from, never the address itself),
            moderation, backups, and fixing errors.
          </li>
          <li>
            <strong>To improve the computer players</strong> (our legitimate interests): records of
            hands are used to train and tune the bots. They're stripped of usernames and account ids
            first.
          </li>
          <li>
            <strong>To meet legal obligations</strong> (Art. 6(1)(c)), if any apply.
          </li>
        </List>
        <p>
          We don't use your data for advertising, and we don't make automated decisions about you.
        </p>
      </Section>
      <Section id="privacy-others" title="4. What other players see">
        <p>
          Other players see your username, avatar, seat and stack at a table, your actions, your
          chat messages, and cards you show at showdown. Your username and results appear on the
          leaderboard (public tables only) and in the hand history of players who were in the same
          hand. Friends see whether you're online or playing, unless you turn on "Appear offline".
          Your email address and your Coach page are never shown to other players.
        </p>
      </Section>
      <Section id="privacy-processors" title="5. Who processes data for us">
        <p>We use a few service providers, all of which keep the data in the European Union:</p>
        <List>
          <li>
            <strong>netcup GmbH</strong> (Germany): the server that runs Hold'em, with its database
            and logs.
          </li>
          <li>
            <strong>Brevo</strong> (France): sends our emails (your email address and the email's
            content).
          </li>
          <li>
            <strong>Backblaze</strong> (B2 storage in its EU region): stores encrypted database
            backups. The backups are encrypted before they leave our server.
          </li>
        </List>
        <p>
          They only process data on our instructions. We don't otherwise share your data, except if
          the law requires it.
        </p>
      </Section>
      <Section id="privacy-retention" title="6. How long we keep it">
        <List>
          <li>
            <strong>Your account:</strong> until you delete it. When you do, your username, email
            address and password are erased at once, and your friends, mutes, invitations and
            practice hands are removed. Hands you played stay in other players' history and in chip
            records, shown as "Deleted player".
          </li>
          <li>
            <strong>Table chat:</strong> 7 days.
          </li>
          <li>
            <strong>Request logs:</strong> about 14 days.
          </li>
          <li>
            <strong>Scrambled IP addresses for invite bonuses:</strong> 90 days.
          </li>
          <li>
            <strong>Your practice hands:</strong> 90 days, so the Coach can show you how you play.
          </li>
          <li>
            <strong>Anonymised hand records for the bots:</strong> 90 days for practice hands.
          </li>
          <li>
            <strong>Unfinished sign-ups and password resets:</strong> deleted soon after the code
            expires.
          </li>
          <li>
            <strong>Backups:</strong> up to about 6 months (daily, weekly and monthly copies), after
            which they're deleted. Data you deleted leaves the backups as old copies expire.
          </li>
          <li>
            <strong>Moderation records:</strong> notes of actions taken on accounts (such as locks
            or chip adjustments) are kept to keep the site fair.
          </li>
        </List>
      </Section>
      <Section id="privacy-browser" title="7. Cookies and storage in your browser">
        <p>
          Hold'em doesn't use cookies, trackers or third-party analytics. Your browser stores your
          sign-in session, your progress through sign-up or a password reset, and a few display
          choices (such as the lobby's table speed). These are needed for the site to work, and you
          can clear them by signing out or clearing your browser's site data.
        </p>
      </Section>
      <Section id="privacy-security" title="8. Security">
        <p>
          Connections use HTTPS, passwords are hashed, secrets are kept in a separate secrets store,
          backups are encrypted, and access to the server is restricted. No system is perfectly
          secure, so please use a password you don't use elsewhere.
        </p>
      </Section>
      <Section id="privacy-rights" title="9. Your rights">
        <p>Under the GDPR you have the right to:</p>
        <List>
          <li>see a copy of the personal data we hold about you (access);</li>
          <li>have it corrected (rectification);</li>
          <li>
            have it deleted (erasure): you can delete your account yourself from your{' '}
            <PageLink to="/profile">profile</PageLink>;
          </li>
          <li>limit or object to how we use it (restriction and objection);</li>
          <li>get it in a portable format (portability).</li>
        </List>
        <p>
          To use these rights, email <ContactEmail /> from the address on your account. We'll answer
          within one month. You can also complain to a data protection supervisory authority, for
          example in the EU country where you live.
        </p>
      </Section>
      <Section id="privacy-age" title="10. Age">
        <p>
          Hold'em is only for people aged {MINIMUM_AGE} or older (see the{' '}
          <PageLink to="/terms">Terms</PageLink>). We don't knowingly collect data from anyone
          younger, and we delete such accounts when we learn of them.
        </p>
      </Section>
      <Section id="privacy-changes" title="11. Changes to this policy">
        <p>
          We'll change the date at the top of this page when we update this policy, and if the
          change matters, we'll ask you to accept it the next time you sign in.
        </p>
      </Section>
    </LegalPage>
  );
}
