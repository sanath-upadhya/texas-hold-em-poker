import { useQuery } from '@tanstack/react-query';
import { useState, type ReactNode } from 'react';
import { Link, useSearchParams } from 'react-router';
import { useServices } from '../../app/services';
import type {
  CoachLeakResponse,
  CoachNumberResponse,
  CoachPeriod,
  CoachReportResponse,
  CoachSource,
  CoachWeekResponse,
} from '../../core/api/types';
import {
  compareSummary,
  exampleText,
  formatBb100,
  formatRange,
  formatValue,
  inRange,
  leaksSummary,
  leakText,
  metricInfo,
  numbersSummary,
  SEAT_NAMES,
  seatsSummary,
  strengthText,
  styleText,
  trendSummary,
  weekLabel,
} from '../../core/coach/report';
import { signedChips } from '../../core/history/handHistory';
import { Alert } from '../../ui/Alert';
import { formatChips } from '../../ui/format';
import { PlayingCard } from '../../ui/PlayingCard';

const card = 'flex flex-col gap-3 rounded-2xl border border-border bg-surface p-4 md:p-5';
const heading = 'text-[13px] font-semibold uppercase tracking-[.08em] text-muted';

const SOURCES: [CoachSource, string][] = [
  ['real', 'Real tables'],
  ['practice', 'Practice'],
  ['both', 'Both'],
];
const PERIODS: [CoachPeriod, string][] = [
  ['30', 'Last 30 days'],
  ['90', 'Last 90 days'],
  ['all', 'All time'],
];

function tone(n: CoachNumberResponse): string {
  if (!n.enough || n.value === null) return 'text-muted';
  return inRange(n) ? 'text-success' : 'text-accent';
}

function SourceSwitch({
  value,
  onChange,
}: {
  value: CoachSource;
  onChange: (s: CoachSource) => void;
}) {
  return (
    <div
      role="radiogroup"
      aria-label="Which hands"
      data-tour="coach-source"
      className="flex rounded-[12px] border border-border bg-surface p-1 sm:self-start"
    >
      {SOURCES.map(([id, label]) => (
        <button
          key={id}
          type="button"
          role="radio"
          aria-checked={value === id}
          onClick={() => onChange(id)}
          className={`min-h-10 flex-1 rounded-[9px] px-3 text-[14px] font-semibold sm:flex-none sm:px-4 ${
            value === id ? 'bg-accent text-on-accent' : 'text-text-2 hover:bg-surface-2'
          }`}
        >
          {label}
        </button>
      ))}
    </div>
  );
}

function Chevron({ open }: { open: boolean }) {
  return (
    <svg
      viewBox="0 0 24 24"
      className={`size-5 shrink-0 text-muted transition-transform ${open ? 'rotate-180' : ''}`}
      fill="none"
      stroke="currentColor"
      strokeWidth="2"
      aria-hidden="true"
    >
      <path d="M6 9l6 6 6-6" />
    </svg>
  );
}

/** A section that shows only its title and one line until it's clicked open. */
function Section({
  id,
  title,
  summary,
  summaryTone = 'text-text-2',
  children,
}: {
  id: string;
  title: string;
  summary: string;
  summaryTone?: string;
  children: ReactNode;
}) {
  const [open, setOpen] = useState(false);
  return (
    <section className="rounded-2xl border border-border bg-surface" data-tour={`coach-${id}`}>
      <h2>
        <button
          type="button"
          aria-expanded={open}
          aria-controls={`coach-${id}-body`}
          onClick={() => setOpen((o) => !o)}
          className="flex min-h-16 w-full items-center gap-3 rounded-2xl px-4 py-3 text-left hover:bg-surface-2 md:px-5"
        >
          <span className="flex min-w-0 flex-1 flex-col gap-0.5">
            <span className="text-[16px] font-bold">{title}</span>
            <span className={`text-[14px] font-normal ${summaryTone}`}>{summary}</span>
          </span>
          <Chevron open={open} />
        </button>
      </h2>
      {open && (
        <div id={`coach-${id}-body`} className="border-t border-border px-4 pb-4 pt-3 md:px-5">
          {children}
        </div>
      )}
    </section>
  );
}

function Tile({
  label,
  value,
  aim,
  valueTone,
}: {
  label: string;
  value: string;
  aim: string;
  valueTone: string;
}) {
  return (
    <div className="flex min-w-0 flex-1 flex-col gap-0.5 rounded-xl bg-surface-2 p-3">
      <dt className="text-[12px] font-semibold text-muted">{label}</dt>
      <dd className={`text-xl font-bold ${valueTone}`}>{value}</dd>
      <dd className="text-[12px] text-muted">{aim}</dd>
    </div>
  );
}

function Summary({ report }: { report: CoachReportResponse }) {
  const style = styleText(report.style);
  const vpip = report.numbers.find((n) => n.key === 'VPIP')!;
  const pfr = report.numbers.find((n) => n.key === 'PFR')!;
  const good = strengthText(report);
  return (
    <section className={card} aria-labelledby="coach-style-h" data-tour="coach-summary">
      <div className="flex flex-col gap-1">
        <h2 id="coach-style-h" className={heading}>
          Your style
        </h2>
        {style && <p className="text-xl font-bold">{style.label}</p>}
        {style && <p className="text-[15px] text-text-2">{style.sentence}</p>}
      </div>
      <dl className="flex gap-2">
        <Tile
          label="Hands you play"
          value={formatValue(vpip.value)}
          aim={`aim ${formatRange(vpip)}`}
          valueTone={tone(vpip)}
        />
        <Tile
          label="Hands you raise"
          value={formatValue(pfr.value)}
          aim={`aim ${formatRange(pfr)}`}
          valueTone={tone(pfr)}
        />
        <Tile
          label="Result"
          value={formatBb100(report.bb100)}
          aim="big blinds / 100 hands"
          valueTone={
            report.bb100 === null
              ? 'text-muted'
              : report.bb100 >= 0
                ? 'text-success'
                : 'text-danger-text'
          }
        />
      </dl>
      {good && (
        <p className="text-[14px] text-text-2">
          <span className="font-semibold text-success">Doing well: </span>
          {good}
        </p>
      )}
    </section>
  );
}

function NotEnough({ report }: { report: CoachReportResponse }) {
  const pctDone = Math.min(100, Math.round((report.hands / report.minHands) * 100));
  return (
    <section className={card} data-tour="coach-summary">
      <h2 className={heading}>Your style</h2>
      <p className="text-xl font-bold">Play a few more hands</p>
      <p className="text-[15px] text-text-2">
        The Coach needs about {report.minHands} hands to say anything useful. You&apos;ve played{' '}
        {formatChips(report.hands)} {report.source === 'practice' ? 'practice hands' : 'hands'} in
        this period so far.
      </p>
      <div
        className="h-3 w-full rounded-full bg-surface-2"
        role="progressbar"
        aria-valuemin={0}
        aria-valuemax={report.minHands}
        aria-valuenow={report.hands}
        aria-label="Hands played"
      >
        <div className="h-3 rounded-full bg-accent" style={{ width: `${pctDone}%` }} />
      </div>
      <p className="text-[14px] text-muted">
        {formatChips(report.hands)} of {report.minHands} hands.
        {report.source === 'real' && ' Switch to Both to count practice hands too.'}
      </p>
      <div className="flex flex-wrap gap-2">
        <Link
          to="/practice"
          className="inline-flex min-h-11 items-center rounded-[10px] bg-accent px-5 text-[15px] font-bold text-on-accent hover:bg-accent-hover"
        >
          Practice against bots
        </Link>
        <Link
          to="/lobby"
          className="inline-flex min-h-11 items-center rounded-[10px] border border-border px-5 text-[15px] font-semibold text-text-2 hover:bg-surface-2"
        >
          Go to the lobby
        </Link>
      </div>
    </section>
  );
}

function LeakRow({ leak, n }: { leak: CoachLeakResponse; n: number }) {
  const [open, setOpen] = useState(false);
  const text = leakText(leak);
  return (
    <li className="rounded-xl bg-surface-2">
      <button
        type="button"
        aria-expanded={open}
        onClick={() => setOpen((o) => !o)}
        className="flex min-h-14 w-full items-center gap-3 rounded-xl px-3 py-2.5 text-left"
      >
        <span className="grid size-6 shrink-0 place-items-center rounded-full bg-accent text-[13px] font-bold text-on-accent">
          {n}
        </span>
        <span className="flex min-w-0 flex-1 flex-col">
          <span className="text-[15px] font-semibold leading-snug">{text.title}</span>
          {text.you && <span className="text-[13px] text-muted">{text.you}</span>}
        </span>
        <Chevron open={open} />
      </button>
      {open && (
        <div className="flex flex-col gap-3 px-3 pb-3 sm:pl-12">
          {text.aim && <p className="text-[14px] text-success">{text.aim}</p>}
          {text.tip && <p className="text-[15px] text-text-2">{text.tip}</p>}
          {leak.examples.length > 0 && (
            <>
              <p className="text-[13px] font-semibold text-muted">Hands where it happened</p>
              <ul className="flex flex-col gap-1.5">
                {leak.examples.map((e) => (
                  <li key={e.handId}>
                    <Link
                      to={`/history/hands/${e.handId}`}
                      className="flex min-h-11 items-center gap-3 rounded-lg border border-border bg-surface px-2.5 py-1.5 hover:bg-bg"
                    >
                      <span className="flex shrink-0 gap-0.5">
                        {e.cards.map((c) => (
                          <PlayingCard key={c} code={c} size="xs" />
                        ))}
                      </span>
                      <span className="min-w-0 flex-1 text-[13px] text-text-2">
                        {exampleText(e)}
                        {e.practice && <span className="text-muted"> · practice</span>}
                      </span>
                      <span
                        className={`shrink-0 text-[13px] font-bold ${e.net >= 0 ? 'text-success' : 'text-danger-text'}`}
                      >
                        {signedChips(e.net)}
                      </span>
                    </Link>
                  </li>
                ))}
              </ul>
            </>
          )}
        </div>
      )}
    </li>
  );
}

function RangeBar({ n, max, label }: { n: CoachNumberResponse; max: number; label: string }) {
  const pos = (v: number) => `${Math.min(100, Math.max(0, (v / max) * 100))}%`;
  return (
    <div className="relative h-3 w-full rounded-full bg-surface-2" role="img" aria-label={label}>
      <div
        className="absolute inset-y-0 rounded-full bg-success/35"
        style={{ left: pos(n.low), width: `calc(${pos(n.high)} - ${pos(n.low)})` }}
      />
      {n.value !== null && (
        <div
          className={`absolute top-1/2 size-4 -translate-x-1/2 -translate-y-1/2 rounded-full border-2 border-bg ${
            !n.enough ? 'bg-muted' : inRange(n) ? 'bg-success' : 'bg-accent'
          }`}
          style={{ left: pos(n.value) }}
        />
      )}
    </div>
  );
}

function Numbers({ numbers }: { numbers: CoachNumberResponse[] }) {
  return (
    <ul className="flex flex-col gap-4">
      {numbers.map((n) => {
        const m = metricInfo(n.key);
        const value = formatValue(n.value, m.unit);
        const aim = formatRange(n, m.unit);
        return (
          <li key={n.key} className="grid grid-cols-[1fr_auto] items-center gap-x-3 gap-y-1.5">
            <p className="text-[14px] font-semibold">
              {m.name} <span className="font-normal text-muted">· {m.term}</span>
            </p>
            <p className={`text-right text-[15px] font-bold ${tone(n)}`}>{value}</p>
            <RangeBar n={n} max={m.max} label={`${m.name}: ${value}, aim ${aim}`} />
            <p className="text-right text-[12px] text-muted">aim {aim}</p>
            <p className="col-span-2 text-[13px] text-muted">
              {m.explain}
              {!n.enough &&
                (n.sample === 0
                  ? ' No chances for this yet.'
                  : ` Only ${formatChips(n.sample)} chances so far, so this may change.`)}
            </p>
          </li>
        );
      })}
    </ul>
  );
}

function Seats({ seats }: { seats: CoachNumberResponse[] }) {
  return (
    <div className="flex flex-col gap-3">
      <p className="text-[14px] text-text-2">
        How many hands you play from each seat. The later you act, the more hands you can play.
      </p>
      <ul className="grid grid-cols-2 gap-2 sm:grid-cols-4">
        {seats.map((s) => (
          <li key={s.key} className="flex flex-col gap-0.5 rounded-xl bg-surface-2 p-3">
            <p className="text-[13px] font-semibold text-muted">{SEAT_NAMES[s.key] ?? s.key}</p>
            <p className={`text-xl font-bold ${tone(s)}`}>{formatValue(s.value)}</p>
            <p className="text-[12px] text-muted">aim {formatRange(s)}</p>
            <p className="text-[12px] text-muted">{formatChips(s.sample)} hands</p>
          </li>
        ))}
      </ul>
    </div>
  );
}

function Compare({ report }: { report: CoachReportResponse }) {
  const { real, practice } = report.compare;
  const rows = real.numbers.slice(0, 6);
  return (
    <table className="w-full text-left text-[14px]">
      <thead>
        <tr className="text-[12px] uppercase tracking-[.06em] text-muted">
          <th className="py-1.5 font-semibold">
            <span className="sr-only">Number</span>
          </th>
          <th className="py-1.5 text-right font-semibold">Real</th>
          <th className="py-1.5 text-right font-semibold">Practice</th>
        </tr>
      </thead>
      <tbody className="divide-y divide-border">
        <tr>
          <td className="py-2 pr-2">Hands</td>
          <td className="py-2 text-right font-bold">{formatChips(real.hands)}</td>
          <td className="py-2 text-right font-bold">{formatChips(practice.hands)}</td>
        </tr>
        {rows.map((r, i) => {
          const p = practice.numbers[i];
          const m = metricInfo(r.key);
          return (
            <tr key={r.key}>
              <td className="py-2 pr-2">{m.name}</td>
              {[r, p].map((n, j) => (
                <td key={j} className={`py-2 text-right font-bold ${tone(n)}`}>
                  {formatValue(n.value, m.unit)}
                </td>
              ))}
            </tr>
          );
        })}
        <tr>
          <td className="py-2 pr-2">Result per 100 hands</td>
          {[real.bb100, practice.bb100].map((v, j) => (
            <td
              key={j}
              className={`py-2 text-right font-bold ${
                v === null ? 'text-muted' : v >= 0 ? 'text-success' : 'text-danger-text'
              }`}
            >
              {formatBb100(v)}
            </td>
          ))}
        </tr>
      </tbody>
    </table>
  );
}

const RAISE_COLOR = '#5aa9e6';

/** The last 12 weeks: hands played and raised, with the winning ranges shaded. Always shown. */
function TrendCard({
  weeks,
  vpip,
  pfr,
}: {
  weeks: CoachWeekResponse[];
  vpip?: CoachNumberResponse;
  pfr?: CoachNumberResponse;
}) {
  const narrow = typeof window !== 'undefined' && window.innerWidth < 640;
  const W = narrow ? 340 : 600;
  const H = narrow ? 200 : 180;
  const pad = { l: 34, r: 12, t: 12, b: 26 };
  const top = Math.max(
    50,
    Math.ceil(Math.max(0, ...weeks.map((w) => Math.max(w.vpip ?? 0, w.pfr ?? 0))) / 10) * 10,
  );
  const n = Math.max(1, weeks.length - 1);
  const x = (i: number) => pad.l + (i / n) * (W - pad.l - pad.r);
  const y = (v: number) => pad.t + (1 - v / top) * (H - pad.t - pad.b);
  // Weeks without hands leave a gap in the line.
  const path = (vals: (number | null)[]) => {
    let d = '';
    let pen = false;
    vals.forEach((v, i) => {
      if (v === null) {
        pen = false;
        return;
      }
      d += `${pen ? 'L' : 'M'}${x(i).toFixed(1)},${y(v).toFixed(1)} `;
      pen = true;
    });
    return d.trim();
  };
  const dots = (vals: (number | null)[], color: string) =>
    vals.map((v, i) =>
      v === null ? null : <circle key={i} cx={x(i)} cy={y(v)} r="3" fill={color} />,
    );
  const vpips = weeks.map((w) => (w.hands > 0 ? w.vpip : null));
  const pfrs = weeks.map((w) => (w.hands > 0 ? w.pfr : null));
  const ticks = Array.from({ length: top / 10 + 1 }, (_, i) => i * 10).filter(
    (t) => top <= 60 || t % 20 === 0,
  );
  const summary = trendSummary(weeks);
  return (
    <section className={card} aria-labelledby="coach-trend-h" data-tour="coach-trend">
      <h2 id="coach-trend-h" className={heading}>
        Last 12 weeks
      </h2>
      <p className="flex flex-wrap gap-4 text-[13px] text-text-2">
        <span className="flex items-center gap-1.5">
          <span className="inline-block h-0.5 w-5 bg-accent" /> Hands you play
        </span>
        <span className="flex items-center gap-1.5">
          <span className="inline-block h-0.5 w-5" style={{ background: RAISE_COLOR }} /> Hands you
          raise
        </span>
        <span className="flex items-center gap-1.5">
          <span className="inline-block h-2.5 w-5 rounded-sm bg-success/25" /> winning range
        </span>
      </p>
      <svg viewBox={`0 0 ${W} ${H}`} className="w-full" role="img" aria-label={summary}>
        {vpip && (
          <rect
            x={pad.l}
            y={y(vpip.high)}
            width={W - pad.l - pad.r}
            height={y(vpip.low) - y(vpip.high)}
            fill="var(--color-success)"
            opacity="0.12"
          />
        )}
        {pfr && (
          <rect
            x={pad.l}
            y={y(pfr.high)}
            width={W - pad.l - pad.r}
            height={y(pfr.low) - y(pfr.high)}
            fill={RAISE_COLOR}
            opacity="0.08"
          />
        )}
        {ticks.map((t) => (
          <g key={t}>
            <line
              x1={pad.l}
              x2={W - pad.r}
              y1={y(t)}
              y2={y(t)}
              stroke="var(--color-border)"
              strokeWidth="1"
            />
            <text
              x={pad.l - 6}
              y={y(t) + 4}
              textAnchor="end"
              fontSize="11"
              fill="var(--color-muted)"
            >
              {t}%
            </text>
          </g>
        ))}
        {weeks.map((w, i) =>
          (narrow ? i % 4 === 0 : i % 3 === 0) || i === weeks.length - 1 ? (
            <text
              key={w.weekStart}
              x={x(i)}
              y={H - 6}
              textAnchor={i === weeks.length - 1 ? 'end' : i === 0 ? 'start' : 'middle'}
              fontSize="11"
              fill="var(--color-muted)"
            >
              {weekLabel(w.weekStart)}
            </text>
          ) : null,
        )}
        <path d={path(vpips)} fill="none" stroke="var(--color-accent)" strokeWidth="2.5" />
        <path d={path(pfrs)} fill="none" stroke={RAISE_COLOR} strokeWidth="2.5" />
        {dots(vpips, 'var(--color-accent)')}
        {dots(pfrs, RAISE_COLOR)}
      </svg>
      <p className="text-[14px] text-text-2">{summary}</p>
    </section>
  );
}

function Report({ report }: { report: CoachReportResponse }) {
  const vpip = report.numbers.find((n) => n.key === 'VPIP');
  const pfr = report.numbers.find((n) => n.key === 'PFR');
  const enough = report.hands >= report.minHands;
  return (
    <>
      {enough ? <Summary report={report} /> : <NotEnough report={report} />}
      {enough && (
        <>
          <Section
            id="leaks"
            title="Things to work on"
            summary={leaksSummary(report.leaks.length)}
            summaryTone={report.leaks.length ? 'text-accent' : 'text-success'}
          >
            {report.leaks.length ? (
              <ol className="flex flex-col gap-2">
                {report.leaks.map((l, i) => (
                  <LeakRow key={l.code} leak={l} n={i + 1} />
                ))}
              </ol>
            ) : (
              <p className="text-[15px] text-text-2">
                None of your numbers is far from where winning players are. Keep it up, and check
                back after more hands.
              </p>
            )}
          </Section>
          <Section id="numbers" title="All your numbers" summary={numbersSummary(report.numbers)}>
            <Numbers numbers={report.numbers} />
          </Section>
          <Section id="seats" title="By seat" summary={seatsSummary(report.seats)}>
            <Seats seats={report.seats} />
          </Section>
        </>
      )}
      {report.source !== 'practice' && (
        <Section id="compare" title="Practice vs real tables" summary={compareSummary(report)}>
          <Compare report={report} />
        </Section>
      )}
      <TrendCard weeks={report.trend} vpip={vpip} pfr={pfr} />
    </>
  );
}

function pick<T extends string>(value: string | null, options: [T, string][], fallback: T): T {
  return options.some(([id]) => id === value) ? (value as T) : fallback;
}

/** The Coach tab: how you play and what to work on, from your own hands. Only you see it. */
export function CoachPage() {
  const { api } = useServices();
  const [params, setParams] = useSearchParams();
  const source = pick(params.get('source'), SOURCES, 'real');
  const period = pick(params.get('period'), PERIODS, '90');
  const set = (key: string, value: string, fallback: string) =>
    setParams(
      (p) => {
        const next = new URLSearchParams(p);
        if (value === fallback) next.delete(key);
        else next.set(key, value);
        return next;
      },
      { replace: true },
    );
  const report = useQuery({
    queryKey: ['coach', source, period],
    queryFn: () => api.coach(source, period),
  });

  return (
    <main className="mx-auto flex w-full max-w-[760px] flex-1 flex-col gap-4 px-4 py-6 md:py-8">
      <div className="flex flex-col gap-3 sm:flex-row sm:items-end sm:justify-between">
        <div className="flex flex-col gap-1">
          <h1 className="text-2xl font-bold">Coach</h1>
          <p className="text-[14px] text-muted">
            {report.data && report.data.hands > 0
              ? `From ${formatChips(report.data.hands)} hands. Only you can see this.`
              : 'How you play, and what to work on next. Only you can see this.'}
          </p>
        </div>
        <label className="flex items-center" data-tour="coach-period">
          <span className="sr-only">Period</span>
          <select
            value={period}
            onChange={(e) => set('period', e.target.value, '90')}
            className="min-h-11 w-full rounded-[10px] border border-border bg-surface px-3 text-[15px] text-text sm:w-auto"
          >
            {PERIODS.map(([id, label]) => (
              <option key={id} value={id}>
                {label}
              </option>
            ))}
          </select>
        </label>
      </div>
      <SourceSwitch value={source} onChange={(s) => set('source', s, 'real')} />
      {source !== 'real' && period === 'all' && (
        <p className="text-[13px] text-muted">Practice hands are kept for 90 days.</p>
      )}

      {report.isError && <Alert tone="error">{report.error.message}</Alert>}
      {report.isPending && <p className="text-muted">Looking at your hands…</p>}
      {report.data && <Report report={report.data} />}
    </main>
  );
}
