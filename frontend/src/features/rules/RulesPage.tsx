import type { ReactNode } from 'react';
import { PlayingCard } from '@sanath-upadhya/playing-cards';

interface HandRanking {
  name: string;
  description: string;
  example: string[];
}

/** Strongest first. Card codes use the backend's format: rank + suit (s, h, d, c). */
const HAND_RANKINGS: HandRanking[] = [
  {
    name: 'Royal flush',
    description: 'A, K, Q, J and 10, all of the same suit.',
    example: ['As', 'Ks', 'Qs', 'Js', 'Ts'],
  },
  {
    name: 'Straight flush',
    description: 'Five cards in a row, all of the same suit.',
    example: ['9h', '8h', '7h', '6h', '5h'],
  },
  {
    name: 'Four of a kind',
    description: 'Four cards of the same rank.',
    example: ['Qs', 'Qh', 'Qd', 'Qc', '4s'],
  },
  {
    name: 'Full house',
    description: 'Three of a kind plus a pair.',
    example: ['Kh', 'Kd', 'Kc', '7s', '7h'],
  },
  {
    name: 'Flush',
    description: 'Any five cards of the same suit, not in a row.',
    example: ['Ad', 'Jd', '8d', '6d', '2d'],
  },
  {
    name: 'Straight',
    description: 'Five cards in a row, of mixed suits.',
    example: ['Tc', '9d', '8s', '7h', '6c'],
  },
  {
    name: 'Three of a kind',
    description: 'Three cards of the same rank.',
    example: ['7c', '7d', '7s', 'Kh', '2d'],
  },
  {
    name: 'Two pair',
    description: 'Two different pairs.',
    example: ['Jh', 'Js', '4c', '4d', 'Ah'],
  },
  {
    name: 'One pair',
    description: 'Two cards of the same rank.',
    example: ['Td', 'Tc', 'As', '8h', '5c'],
  },
  {
    name: 'High card',
    description: 'None of the above: the highest card plays.',
    example: ['Ah', 'Qd', '9c', '6s', '3h'],
  },
];

const SECTIONS = [
  { id: 'goal', title: 'The goal' },
  { id: 'cards', title: 'Your cards' },
  { id: 'blinds', title: 'Dealer button and blinds' },
  { id: 'rounds', title: 'The four betting rounds' },
  { id: 'actions', title: 'Your options' },
  { id: 'no-limit', title: 'No-limit betting' },
  { id: 'showdown', title: 'Showdown' },
  { id: 'rankings', title: 'Hand rankings' },
  { id: 'ties', title: 'Ties and kickers' },
  { id: 'all-in', title: 'All-in and side pots' },
];

function Section({ id, children }: { id: string; children: ReactNode }) {
  const title = SECTIONS.find((s) => s.id === id)?.title;
  return (
    <section id={id} aria-labelledby={`${id}-heading`} className="scroll-mt-6">
      <h2 id={`${id}-heading`} className="mb-3 text-xl font-bold tracking-tight">
        {title}
      </h2>
      <div className="flex flex-col gap-3 text-[15px] leading-relaxed text-text-2">{children}</div>
    </section>
  );
}

function Term({ children }: { children: ReactNode }) {
  return <strong className="font-semibold text-text">{children}</strong>;
}

export function RulesPage() {
  return (
    <main className="mx-auto flex w-full max-w-5xl gap-10 px-4 py-6 md:px-14 md:py-9">
      {/* On wide screens, a table of contents beside the text. */}
      <nav aria-label="On this page" className="hidden w-52 shrink-0 lg:block">
        <ul className="sticky top-6 flex flex-col gap-1 border-l border-border text-sm">
          {SECTIONS.map((s) => (
            <li key={s.id}>
              <a
                href={`#${s.id}`}
                className="-ml-px block border-l-2 border-transparent py-1 pl-3 text-muted hover:border-accent hover:text-text"
              >
                {s.title}
              </a>
            </li>
          ))}
        </ul>
      </nav>

      <article className="flex min-w-0 flex-1 flex-col gap-10">
        <header className="flex flex-col gap-2">
          <h1 className="text-3xl font-bold tracking-tight">How to play Texas Hold'em</h1>
          <p className="text-[15px] text-muted">
            The rules of No-limit Texas Hold'em, the game played here. All chips are play chips.
          </p>
        </header>

        <Section id="goal">
          <p>
            Win chips by winning <Term>pots</Term>, the chips bet during a hand. You win a pot
            either by having the best five-card hand at the end, or by making a bet that every other
            player declines to match, so they <Term>fold</Term> and drop out.
          </p>
        </Section>

        <Section id="cards">
          <p>
            Each player is dealt two private cards, face down: your <Term>hole cards</Term>. Over
            the hand, five shared <Term>community cards</Term> are dealt face up in the middle of
            the table.
          </p>
          <p>
            Your hand is the <Term>best five cards out of the seven</Term> available to you: your
            two hole cards plus the five community cards. You can use both hole cards, one, or even
            none (then you're "playing the board").
          </p>
          <div className="flex flex-wrap items-end gap-6 rounded-2xl border border-border bg-surface p-4">
            <div className="flex flex-col gap-2">
              <span className="text-[13px] text-muted">Your hole cards</span>
              <div className="flex gap-1.5">
                <PlayingCard code="Qc" size="sm" />
                <PlayingCard code="Qd" size="sm" />
              </div>
            </div>
            <div className="flex flex-col gap-2">
              <span className="text-[13px] text-muted">Community cards</span>
              <div className="flex gap-1.5">
                {['As', 'Kd', '7h', 'Qs', '2c'].map((c) => (
                  <PlayingCard key={c} code={c} size="sm" />
                ))}
              </div>
            </div>
            <p className="basis-full text-sm text-muted">
              Best five cards: Q♣ Q♦ Q♠ A♠ K♦, three of a kind (Queens).
            </p>
          </div>
        </Section>

        <Section id="blinds">
          <p>
            A <Term>dealer button</Term> marks the dealer's seat. It decides who posts the blinds
            and who acts first, and from the flop onwards the player on the button acts last. It
            moves one seat to the left (clockwise) after every hand, so everyone takes turns.
          </p>
          <p>
            Before any cards are dealt, the two players to the left of the button put in forced bets
            called <Term>blinds</Term>: the <Term>small blind</Term> (first player to the left) and
            the <Term>big blind</Term> (next player, usually twice the small blind). Blinds make
            sure every hand has something to win. Each table shows its blinds, for example 20/40.
            Some tables also have an <Term>ante</Term>: a small amount every player puts in each
            hand.
          </p>
        </Section>

        <Section id="rounds">
          <p>Play goes clockwise. There are up to four rounds of betting:</p>
          <ol className="flex list-decimal flex-col gap-2 pl-5 marker:font-semibold marker:text-text">
            <li>
              <Term>Pre-flop.</Term> After the hole cards are dealt. The player to the left of the
              big blind acts first; the big blind acts last.
            </li>
            <li>
              <Term>Flop.</Term> Three community cards are dealt. From here on, the first player
              still in the hand to the left of the button acts first.
            </li>
            <li>
              <Term>Turn.</Term> A fourth community card is dealt, then another round of betting.
            </li>
            <li>
              <Term>River.</Term> The fifth and last community card, then the final round of
              betting.
            </li>
          </ol>
          <p>
            A round ends when every player still in the hand has acted and has put in the same
            amount (or is all-in). If everyone but one player folds at any point, that player wins
            the pot straight away and no more cards are dealt.
          </p>
        </Section>

        <Section id="actions">
          <p>When it's your turn, you can:</p>
          <dl className="grid gap-x-4 gap-y-2 sm:grid-cols-[8rem_1fr]">
            {[
              [
                'Fold',
                'Give up your cards and any claim on the pot. Chips you already bet stay in.',
              ],
              ['Check', 'Pass without betting. Only allowed if nobody has bet in this round.'],
              ['Call', 'Match the current bet.'],
              ['Bet', 'Be the first to put chips in during this round.'],
              ['Raise', 'Increase a bet that someone has already made.'],
              ['All-in', 'Bet every chip you have in front of you.'],
            ].map(([term, text]) => (
              <div key={term} className="contents">
                <dt className="font-semibold text-text">{term}</dt>
                <dd>{text}</dd>
              </div>
            ))}
          </dl>
        </Section>

        <Section id="no-limit">
          <p>
            In <Term>No-limit</Term> Hold'em you can bet or raise any amount, up to all the chips
            you have on the table, at any time. Two minimums apply:
          </p>
          <ul className="flex list-disc flex-col gap-1 pl-5">
            <li>A bet must be at least the size of the big blind.</li>
            <li>
              A raise must increase the bet by at least as much as the previous bet or raise in that
              round. Example: with blinds 20/40, if someone raises to 100 (60 more than the big
              blind), the next raise must be to at least 160 (100 + 60).
            </li>
          </ul>
          <p>
            You only ever bet the chips you brought to the table, never chips from your account
            balance during a hand.
          </p>
        </Section>

        <Section id="showdown">
          <p>
            If more than one player is left after the river betting, there's a <Term>showdown</Term>
            : the remaining players show their hole cards, and the best five-card hand wins the pot.
          </p>
        </Section>

        <Section id="rankings">
          <p>From strongest to weakest:</p>
          <ol className="flex flex-col gap-3">
            {HAND_RANKINGS.map((hand, i) => (
              <li
                key={hand.name}
                className="flex flex-col gap-3 rounded-2xl border border-border bg-surface p-4 sm:flex-row sm:items-center sm:justify-between"
              >
                <div className="flex items-start gap-3">
                  <span
                    className="grid size-7 shrink-0 place-items-center rounded-full bg-surface-2 text-sm font-bold text-accent"
                    aria-hidden="true"
                  >
                    {i + 1}
                  </span>
                  <div>
                    <h3 className="font-semibold text-text">{hand.name}</h3>
                    <p className="text-sm text-muted">{hand.description}</p>
                  </div>
                </div>
                <div className="flex shrink-0 gap-1.5">
                  {hand.example.map((code) => (
                    <PlayingCard key={code} code={code} size="sm" />
                  ))}
                </div>
              </li>
            ))}
          </ol>
          <ul className="flex list-disc flex-col gap-1 pl-5">
            <li>Suits are all equal: no suit beats another.</li>
            <li>
              An ace can be high (10-J-Q-K-A) or low (A-2-3-4-5, the lowest straight), but a
              straight can't wrap around (Q-K-A-2-3 is not a straight).
            </li>
          </ul>
        </Section>

        <Section id="ties">
          <p>
            When two hands are the same type, compare the cards that make the hand first, then the
            remaining cards, called <Term>kickers</Term>, from highest to lowest.
          </p>
          <ul className="flex list-disc flex-col gap-1 pl-5">
            <li>A pair of Kings beats a pair of Queens.</li>
            <li>
              Two players both have a pair of Aces: the one with the higher third card (kicker)
              wins, then the fourth, then the fifth.
            </li>
            <li>Two pair: compare the higher pair, then the lower pair, then the kicker.</li>
            <li>Full house: the three of a kind decides first, then the pair.</li>
          </ul>
          <p>
            Only five cards count. If the best five cards are exactly equal in rank, the hands tie
            and the pot is <Term>split</Term> equally. Any chip that can't be split evenly goes to
            the first winner to the left of the button.
          </p>
        </Section>

        <Section id="all-in">
          <p>
            You can never be forced out of a hand for not having enough chips: you can always go
            all-in. But you can only win, from each other player, as much as you put in yourself.
          </p>
          <p>
            Any extra chips bet by the others go into a separate <Term>side pot</Term>, which only
            they can win. Example: you go all-in for 500; two others each bet 1,500. The main pot
            (1,500: 500 from each player) can be won by anyone; the side pot (2,000: the extra 1,000
            from each of the other two) can only be won by one of them.
          </p>
        </Section>
      </article>
    </main>
  );
}
