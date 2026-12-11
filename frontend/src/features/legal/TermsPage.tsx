import { MINIMUM_AGE, OPERATOR_NAME } from '../../core/legal/legal';
import { ContactEmail, LegalPage, List, PageLink, Section } from './LegalPage';

/** Terms and Conditions. Public, so signed-out visitors can read it from the footer. */
export function TermsPage() {
  return (
    <LegalPage title="Terms and Conditions">
      <p className="leading-relaxed text-text-2">
        Hold'em is a free website for playing no-limit Texas Hold'em with play chips. It's run by{' '}
        {OPERATOR_NAME}, a private individual, as a hobby project ("we", "us"). These terms explain
        the rules for using it. Please read them together with our{' '}
        <PageLink to="/privacy">Privacy policy</PageLink>.
      </p>
      <Section id="terms-acceptance" title="1. Accepting these terms">
        <p>
          By creating an account or using Hold'em, you agree to these terms. If you don't agree,
          please don't use the site.
        </p>
      </Section>
      <Section id="terms-age" title={`2. You must be ${MINIMUM_AGE} or older`}>
        <p>
          Hold'em is a poker game, so it's only for adults. You must be at least {MINIMUM_AGE} years
          old, and old enough to play poker games where you live. If we learn that an account
          belongs to someone younger, we'll delete it.
        </p>
      </Section>
      <Section id="terms-play-chips" title="3. Play chips only, no real money">
        <List>
          <li>
            Hold'em uses play chips only. Chips have no cash value. They can't be bought, sold,
            transferred for money, or exchanged for money, prizes or anything else of value.
          </li>
          <li>
            You get free chips when you sign up, and a free top-up when you run low (see the lobby
            for the current amounts and how often). There's nothing to buy.
          </li>
          <li>
            When someone you invited signs up and plays a few hands, you may get bonus chips (see
            your profile for the current amount and limits). One bonus per real new player: inviting
            yourself, or making accounts to collect bonuses, isn't allowed. We may hold, refuse or
            take back bonuses we think are abused.
          </li>
          <li>
            Selling or buying chips or accounts, or offering anything of value for them, isn't
            allowed.
          </li>
          <li>
            Winning at Hold'em doesn't mean you'd win at real-money poker. If gambling is causing
            you problems, please look for a support service in your country.
          </li>
          <li>
            We may change chip amounts, blinds, top-ups and other game settings, and we may adjust
            or reset chip balances, for example to fix a bug or undo cheating.
          </li>
        </List>
      </Section>
      <Section id="terms-account" title="4. Your account">
        <List>
          <li>One account per person. Give a real email address that you can read.</li>
          <li>
            Keep your password private. You're responsible for what happens on your account. Tell us
            if you think someone else is using it.
          </li>
          <li>
            Your username is shown to other players (at tables, in chat, in hand history and on the
            leaderboard), so don't use one that is offensive, impersonates someone, or includes
            personal details like your email or phone number.
          </li>
          <li>
            You can delete your account at any time from your profile. Your chips are lost when you
            do.
          </li>
        </List>
      </Section>
      <Section id="terms-conduct" title="5. Fair play and conduct">
        <p>You agree not to:</p>
        <List>
          <li>
            Cheat, collude with other players, share your cards with others at the table, or play
            more than one seat at a table.
          </li>
          <li>Use bots, scripts or other software that plays or decides for you.</li>
          <li>
            Exploit bugs, attack or overload the site, or try to reach data or accounts that aren't
            yours. If you find a bug or a security problem, please tell us instead.
          </li>
          <li>
            Harass, threaten or insult others, or post hateful, sexual, illegal or spam content in
            table chat, usernames or anywhere else.
          </li>
        </List>
      </Section>
      <Section id="terms-moderation" title="6. Moderation">
        <p>
          To keep the game fair and friendly, we may remove chat messages, adjust chip balances,
          lock accounts, or delete accounts that break these terms, without warning when needed. Any
          player can mute another player's chat for themselves.
        </p>
      </Section>
      <Section id="terms-private" title="7. Private tables">
        <p>
          A player who opens a private table decides who's invited, and can close the table. These
          terms apply at private tables too.
        </p>
      </Section>
      <Section id="terms-computer-players" title="8. Computer players">
        <p>
          Practice tables are played against computer players (bots). They learn from anonymised
          records of hands (see the <PageLink to="/privacy">Privacy policy</PageLink>). Bots never
          sit at public or private tables with real players.
        </p>
      </Section>
      <Section id="terms-availability" title="9. Availability">
        <p>
          Hold'em is free and provided as it is. We'll try to keep it running well, but we can't
          promise it will always be available or free of errors. We may change features, take the
          site down for maintenance, or stop running it. A hand in progress may be lost if a server
          fails.
        </p>
      </Section>
      <Section id="terms-content" title="10. Content">
        <p>
          The site's design, code, artwork and text belong to us or their owners. You keep ownership
          of what you write in chat, but you allow us to store and show it to other players as the
          site works.
        </p>
      </Section>
      <Section id="terms-liability" title="11. Liability">
        <p>
          Because Hold'em is free and uses play chips only, we aren't responsible for lost chips,
          interrupted games or other losses from using the site, as far as the law allows. Nothing
          in these terms limits liability that can't be limited by law, or your rights as a consumer
          where you live.
        </p>
      </Section>
      <Section id="terms-ending" title="12. Ending your use">
        <p>
          You can stop using Hold'em and delete your account at any time. We may suspend or end your
          access if you break these terms.
        </p>
      </Section>
      <Section id="terms-changes" title="13. Changes to these terms">
        <p>
          We may update these terms. When we do, we'll change the date at the top of this page, and
          if the change matters, we'll ask you to accept the new terms the next time you sign in.
        </p>
      </Section>
      <Section id="terms-contact" title="14. Contact">
        <p>
          Questions about these terms? Email <ContactEmail />.
        </p>
      </Section>
    </LegalPage>
  );
}
