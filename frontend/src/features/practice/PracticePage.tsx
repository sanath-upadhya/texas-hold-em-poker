import { useMutation, useQuery } from '@tanstack/react-query';
import { useState, type ReactNode } from 'react';
import { Link, useNavigate } from 'react-router';
import { useServices } from '../../app/services';
import type {
  BotDifficulty,
  PracticeBotRequest,
  PracticeOptionsResponse,
} from '../../core/api/types';
import { BALANCED_STYLE, BOT_LINEUP, mixBots, styleName } from '../../core/practice/setup';
import { Alert } from '../../ui/Alert';
import { Avatar } from '../../ui/Avatar';
import { Button } from '../../ui/Button';
import { formatChips } from '../../ui/format';

/** The Practice tab: set up a table against bots and start it. */
export function PracticePage() {
  const { api } = useServices();
  const options = useQuery({
    queryKey: ['practice-options'],
    queryFn: api.practiceOptions,
    staleTime: Infinity,
  });
  // A practice table still running (404 when there's none).
  const current = useQuery({
    queryKey: ['practice-table'],
    queryFn: api.practiceTable,
    retry: false,
  });

  return (
    <main className="mx-auto flex w-full max-w-5xl flex-col gap-7 px-4 py-6 md:px-14 md:py-9">
      <div className="flex flex-col gap-1.5">
        <h1 className="text-3xl font-bold tracking-tight">Practice</h1>
        <p className="text-[15px] text-muted">
          Play against bots with free practice chips. Your real chip balance is never touched.
        </p>
      </div>

      {current.data && (
        <div
          role="status"
          className="flex flex-wrap items-center justify-between gap-3 rounded-2xl border border-accent/50 bg-accent/10 px-4 py-3"
        >
          <span className="text-[15px]">Your practice table is still running.</span>
          <Link
            to={`/tables/${current.data.tableId}`}
            className="inline-flex min-h-11 items-center rounded-[10px] bg-accent px-4 text-[15px] font-bold text-on-accent hover:bg-accent-hover"
          >
            Back to your table
          </Link>
        </div>
      )}

      {options.isPending && <p className="text-muted">Loading…</p>}
      {options.isError && (
        <Alert tone="error">Couldn't load the practice settings. {options.error.message}</Alert>
      )}
      {options.data && <Setup options={options.data} replacing={!!current.data} />}
    </main>
  );
}

function Setup({ options, replacing }: { options: PracticeOptionsResponse; replacing: boolean }) {
  const { api, queryClient } = useServices();
  const navigate = useNavigate();
  const available = options.difficulties.filter((d) => d.available).map((d) => d.id);

  const [count, setCount] = useState(Math.min(5, options.maxBots));
  const [difficulty, setDifficulty] = useState<BotDifficulty>(available[0] ?? 'EASY');
  const [style, setStyle] = useState(BALANCED_STYLE);
  /** Set by Mix em up: each bot's own difficulty and style. */
  const [mixed, setMixed] = useState<PracticeBotRequest[] | null>(null);
  const [levelId, setLevelId] = useState((options.blinds[1] ?? options.blinds[0])?.levelId ?? '');
  const [speed, setSpeed] = useState(options.speeds[0]?.id ?? '');

  const bots: PracticeBotRequest[] = Array.from(
    { length: count },
    (_, i) => mixed?.[i] ?? { difficulty, style },
  );
  const blinds = options.blinds.find((b) => b.levelId === levelId);
  const clock = options.speeds.find((s) => s.id === speed);

  const changeCount = (n: number) => {
    setCount(n);
    // Bots joining a mixed table get their own random settings too.
    if (mixed && n > mixed.length) setMixed([...mixed, ...mixBots(n - mixed.length, available)]);
  };

  const start = useMutation({
    mutationFn: () => api.startPractice({ levelId, speed, bots }),
    onSuccess: ({ tableId }) => {
      void queryClient.invalidateQueries({ queryKey: ['practice-table'] });
      void navigate(`/tables/${tableId}`);
    },
  });

  return (
    <>
      <div className="grid gap-6 md:grid-cols-[1fr_1.1fr]">
        <div className="flex flex-col gap-6">
          <Field label="Bots" hint={`Up to ${options.maxBots}, for a table of ${count + 1}`}>
            <div className="inline-flex items-center gap-2">
              <StepButton
                label="Fewer bots"
                disabled={count <= 1}
                onClick={() => changeCount(count - 1)}
              >
                −
              </StepButton>
              <output aria-live="polite" className="w-12 text-center text-2xl font-bold">
                {count}
              </output>
              <StepButton
                label="More bots"
                disabled={count >= options.maxBots}
                onClick={() => changeCount(count + 1)}
              >
                +
              </StepButton>
            </div>
          </Field>

          <Field label="Difficulty">
            <Segmented
              label="Difficulty"
              options={options.difficulties.map((d) => ({
                id: d.id,
                name: d.name,
                disabled: !d.available,
                note: d.available ? undefined : 'Soon',
              }))}
              value={mixed ? null : difficulty}
              onChange={(d) => {
                setDifficulty(d);
                setMixed(null);
              }}
            />
          </Field>

          <Field label="Style" hint="How often bots bet, raise and bluff">
            <StyleSlider
              value={style}
              mixed={!!mixed}
              onChange={(v) => {
                setStyle(v);
                setMixed(null);
              }}
            />
          </Field>

          <Field
            label="Blinds"
            hint={
              blinds &&
              `Everyone starts with ${formatChips(blinds.bigBlind * options.startingBigBlinds)} practice chips (${options.startingBigBlinds} big blinds)`
            }
          >
            <Segmented
              label="Blinds"
              options={options.blinds.map((b) => ({
                id: b.levelId,
                name: `${formatChips(b.smallBlind)}/${formatChips(b.bigBlind)}`,
              }))}
              value={levelId}
              onChange={setLevelId}
            />
          </Field>

          <Field
            label="Clock"
            hint={
              clock &&
              (clock.actionSeconds === 0
                ? 'No clock: take as long as you like'
                : `${clock.actionSeconds} s per move · ${clock.timeBankSeconds} s time bank`)
            }
          >
            <Segmented
              label="Clock"
              options={options.speeds.map((s) => ({ id: s.id, name: s.name }))}
              value={speed}
              onChange={setSpeed}
            />
          </Field>
        </div>

        <section
          aria-labelledby="lineup-heading"
          className="flex flex-col gap-3 self-start rounded-2xl border border-border bg-surface p-4"
        >
          <div className="flex items-center justify-between gap-3">
            <h2
              id="lineup-heading"
              className="text-[13px] font-semibold uppercase tracking-[.08em] text-muted"
            >
              Your opponents
            </h2>
            <Button
              variant="secondary"
              disabled={available.length === 0}
              onClick={() => setMixed(mixBots(count, available))}
            >
              <DiceIcon />
              Mix em up
            </Button>
          </div>
          <p className="text-[13px] text-muted">
            {mixed
              ? 'Each bot has its own difficulty and style. Press again for a new mix, or change the difficulty or style to make them all the same.'
              : 'Every bot plays the same way. Mix em up gives each one a random difficulty and style.'}
          </p>
          <ul className="flex flex-col gap-2" aria-label="Bots">
            {bots.map((bot, i) => {
              const who = BOT_LINEUP[i % BOT_LINEUP.length];
              const level = options.difficulties.find((d) => d.id === bot.difficulty)?.name;
              return (
                <li
                  key={i}
                  aria-label={`${who.name}: ${level}, ${styleName(bot.style)}`}
                  className="flex items-center gap-3 rounded-xl border border-border bg-surface-2 px-3 py-2"
                >
                  <Avatar avatar={who.avatar} username={who.name} className="size-8" />
                  <span className="w-20 truncate font-semibold">{who.name}</span>
                  <span className="rounded-full border border-border px-2 py-0.5 text-[12px] font-semibold text-text-2">
                    {level}
                  </span>
                  <StyleMeter value={bot.style} />
                </li>
              );
            })}
          </ul>
        </section>
      </div>

      {start.isError && <Alert tone="error">{start.error.message}</Alert>}
      <div className="flex flex-col items-center gap-2 md:items-end">
        <Button
          className="w-full px-8 text-base md:w-auto"
          loading={start.isPending}
          disabled={!blinds || !clock}
          onClick={() => start.mutate()}
        >
          {start.isPending ? 'Dealing…' : 'Start practice'}
        </Button>
        {replacing && (
          <p className="text-[12px] text-muted">This ends the practice table you have now.</p>
        )}
      </div>
    </>
  );
}

function Field({ label, hint, children }: { label: string; hint?: string; children: ReactNode }) {
  return (
    <div className="flex flex-col gap-2">
      <span className="text-[13px] font-semibold uppercase tracking-[.08em] text-muted">
        {label}
      </span>
      {children}
      {hint && <span className="text-[12px] text-muted">{hint}</span>}
    </div>
  );
}

function Segmented<T extends string>({
  label,
  options,
  value,
  onChange,
}: {
  label: string;
  options: { id: T; name: string; disabled?: boolean; note?: string }[];
  value: T | null;
  onChange: (id: T) => void;
}) {
  return (
    <div
      role="group"
      aria-label={label}
      className="flex w-full rounded-[12px] border border-border bg-surface p-1 sm:w-fit"
    >
      {options.map((o) => (
        <button
          key={o.id}
          type="button"
          aria-pressed={o.id === value}
          disabled={o.disabled}
          onClick={() => onChange(o.id)}
          className={`flex min-h-11 flex-1 flex-col items-center justify-center rounded-[9px] px-4 text-[15px] font-semibold disabled:cursor-not-allowed disabled:opacity-45 sm:min-w-24 ${
            o.id === value
              ? 'bg-accent text-on-accent'
              : 'text-text-2 enabled:hover:bg-surface-2 enabled:hover:text-text'
          }`}
        >
          {o.name}
          {o.note && (
            <span className="text-[10px] font-semibold uppercase leading-3 tracking-wider">
              {o.note}
            </span>
          )}
        </button>
      ))}
    </div>
  );
}

function StepButton({
  label,
  disabled,
  onClick,
  children,
}: {
  label: string;
  disabled: boolean;
  onClick: () => void;
  children: ReactNode;
}) {
  return (
    <button
      type="button"
      aria-label={label}
      disabled={disabled}
      onClick={onClick}
      className="grid size-11 place-items-center rounded-[10px] border border-border bg-surface text-xl font-bold hover:bg-surface-2 disabled:opacity-40"
    >
      {children}
    </button>
  );
}

/** Cautious (0) to aggressive (100) for every bot. While mixed, the thumb is hidden. */
function StyleSlider({
  value,
  mixed,
  onChange,
}: {
  value: number;
  mixed: boolean;
  onChange: (value: number) => void;
}) {
  return (
    <div className="flex w-full flex-col gap-1.5 sm:max-w-[400px]">
      <div className="flex items-baseline justify-between">
        <span className="text-[15px] font-semibold text-text">
          {mixed ? 'Mixed' : styleName(value)}
        </span>
        {!mixed && <span className="text-[12px] text-muted">{value} / 100</span>}
      </div>
      <input
        type="range"
        min={0}
        max={100}
        step={5}
        value={value}
        aria-label="Style, cautious to aggressive"
        aria-valuetext={mixed ? 'Mixed' : `${styleName(value)}, ${value}`}
        onChange={(e) => onChange(Number(e.target.value))}
        className={`style-slider h-11 w-full cursor-pointer ${mixed ? 'is-mixed' : ''}`}
      />
      <div className="flex justify-between text-[12px] text-muted" aria-hidden="true">
        <span>Cautious</span>
        <span>Aggressive</span>
      </div>
    </div>
  );
}

/** A bot's style as a short bar, green (cautious) to red (aggressive). */
function StyleMeter({ value }: { value: number }) {
  return (
    <span className="ml-auto flex items-center gap-2">
      <span className="hidden text-[12px] text-muted sm:inline">{styleName(value)}</span>
      <span className="relative h-1.5 w-16 rounded-full bg-black/40" aria-hidden="true">
        <span
          className="absolute inset-y-0 left-0 rounded-full bg-[linear-gradient(90deg,var(--color-success),var(--color-accent),var(--color-danger))]"
          style={{ width: `${Math.max(8, value)}%` }}
        />
      </span>
    </span>
  );
}

function DiceIcon() {
  return (
    <svg
      viewBox="0 0 24 24"
      className="size-4"
      fill="none"
      stroke="currentColor"
      strokeWidth="2"
      aria-hidden="true"
    >
      <rect x="3" y="3" width="18" height="18" rx="4" />
      <circle cx="8.5" cy="8.5" r="1.2" fill="currentColor" />
      <circle cx="15.5" cy="15.5" r="1.2" fill="currentColor" />
      <circle cx="12" cy="12" r="1.2" fill="currentColor" />
    </svg>
  );
}
