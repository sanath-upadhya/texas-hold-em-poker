import { useEffect, useRef, useState, type PointerEvent } from 'react';
import type { AnalyticsDayResponse } from '../../core/api/types';
import { axisMax, dayLabel, labelEvery } from '../../core/analytics/analytics';
import { formatChips } from '@sanath-upadhya/ui';

type Measure = 'signUps' | 'activePlayers' | 'handsPlayed' | 'deletions' | 'inviteSignUps';

const HEIGHT = 200;
const PAD = { left: 44, right: 8, top: 10, bottom: 24 };

/** The chart's width in pixels, following its box (a fixed guess where there's no layout). */
function useWidth() {
  const ref = useRef<HTMLDivElement>(null);
  const [width, setWidth] = useState(640);
  useEffect(() => {
    const el = ref.current;
    if (!el || typeof ResizeObserver === 'undefined') return;
    const observer = new ResizeObserver(() => {
      if (el.clientWidth > 0) setWidth(Math.round(el.clientWidth));
    });
    observer.observe(el);
    return () => observer.disconnect();
  }, []);
  return [ref, width] as const;
}

/**
 * One measure per day as bars or a line, with a tooltip for the day under the pointer and a
 * "Show table" switch to read the same numbers as a table. Bars can show a `part` of each day's
 * number in another colour (sign-ups from invites out of all sign-ups), with a key.
 */
export function DailyChart({
  title,
  note,
  days,
  measure,
  kind,
  part,
}: {
  title: string;
  note: string;
  days: AnalyticsDayResponse[];
  measure: Measure;
  kind: 'bar' | 'line';
  part?: { measure: Measure; label: string; restLabel: string };
}) {
  const [asTable, setAsTable] = useState(false);
  const [hover, setHover] = useState<number | null>(null);
  const [ref, width] = useWidth();
  const headingId = `chart-${measure}`;

  const values = days.map((d) => d[measure]);
  const top = axisMax(Math.max(0, ...values));
  const innerW = Math.max(1, width - PAD.left - PAD.right);
  const innerH = HEIGHT - PAD.top - PAD.bottom;
  const step = innerW / Math.max(1, days.length);
  const x = (i: number) => PAD.left + step * i + step / 2;
  const y = (v: number) => PAD.top + innerH - (v / top) * innerH;
  const every = labelEvery(days.length, Math.floor(innerW / 70));
  const barW = Math.max(2, Math.min(28, step - 2));
  const last = days.length - 1;

  function onPointer(e: PointerEvent<SVGSVGElement>) {
    const box = e.currentTarget.getBoundingClientRect();
    const px = ((e.clientX - box.left) / box.width) * width;
    const i = Math.floor((px - PAD.left) / step);
    setHover(i >= 0 && i <= last ? i : null);
  }

  const hovered = hover === null ? null : days[hover];

  return (
    <section
      aria-labelledby={headingId}
      className="flex min-w-0 flex-col gap-3 rounded-2xl border border-border bg-surface p-3.5 md:p-5"
    >
      <div className="flex items-start justify-between gap-3">
        <div className="min-w-0">
          <h2 id={headingId} className="text-[16px] font-semibold">
            {title}
          </h2>
          <p className="text-[13px] text-muted">{note}</p>
        </div>
        <button
          type="button"
          onClick={() => setAsTable(!asTable)}
          className="min-h-11 shrink-0 rounded-lg border border-border px-3 text-[13px] text-text-2 hover:bg-surface-2"
        >
          {asTable ? 'Show chart' : 'Show table'}
        </button>
      </div>
      {part && !asTable && (
        <ul className="flex flex-wrap gap-x-4 gap-y-1 text-[13px] text-text-2">
          <li className="flex items-center gap-1.5">
            <span aria-hidden="true" className="size-2.5 rounded-sm bg-accent" />
            {part.restLabel}
          </li>
          <li className="flex items-center gap-1.5">
            <span aria-hidden="true" className="size-2.5 rounded-sm bg-success" />
            {part.label}
          </li>
        </ul>
      )}

      {asTable ? (
        <div className="max-h-72 overflow-auto rounded-lg border border-border">
          <table className="w-full text-[14px]">
            <caption className="sr-only">{title}</caption>
            <thead className="sticky top-0 bg-surface-2 text-left text-[12px] uppercase tracking-[.06em] text-muted">
              <tr>
                <th scope="col" className="px-3 py-2 font-semibold">
                  Day
                </th>
                <th scope="col" className="px-3 py-2 text-right font-semibold">
                  {title.replace(/ per day$/, '')}
                </th>
                {part && (
                  <th scope="col" className="px-3 py-2 text-right font-semibold">
                    {part.label}
                  </th>
                )}
              </tr>
            </thead>
            <tbody>
              {[...days].reverse().map((d) => (
                <tr key={d.date} className="border-t border-border">
                  <td className="px-3 py-2 text-text-2">{dayLabel(d.date)}</td>
                  <td className="px-3 py-2 text-right tabular-nums">{formatChips(d[measure])}</td>
                  {part && (
                    <td className="px-3 py-2 text-right tabular-nums">
                      {formatChips(d[part.measure])}
                    </td>
                  )}
                </tr>
              ))}
            </tbody>
          </table>
        </div>
      ) : (
        <div ref={ref} className="relative">
          <svg
            viewBox={`0 0 ${width} ${HEIGHT}`}
            className="h-auto w-full touch-pan-y"
            role="img"
            aria-label={`${title}, ${days.length} days. Use Show table to read each day.`}
            onPointerMove={onPointer}
            onPointerDown={onPointer}
            onPointerLeave={() => setHover(null)}
          >
            {[0, top / 2, top].map((t) => (
              <g key={t}>
                <line
                  x1={PAD.left}
                  x2={width - PAD.right}
                  y1={y(t)}
                  y2={y(t)}
                  stroke="var(--color-border)"
                />
                <text
                  x={PAD.left - 6}
                  y={y(t) + 4}
                  textAnchor="end"
                  fontSize={11}
                  fill="var(--color-muted)"
                >
                  {formatChips(t)}
                </text>
              </g>
            ))}
            {days.map((d, i) =>
              (last - i) % every === 0 ? (
                <text
                  key={d.date}
                  // Kept clear of the right edge (the newest day sits there).
                  x={Math.min(x(i), width - PAD.right - 22)}
                  y={HEIGHT - 6}
                  textAnchor="middle"
                  fontSize={11}
                  fill="var(--color-muted)"
                >
                  {dayLabel(d.date)}
                </text>
              ) : null,
            )}
            {kind === 'bar' &&
              days.map((d, i) => {
                const h = (d[measure] / top) * innerH;
                if (h <= 0) return null;
                const r = Math.min(4, barW / 2, h);
                const bx = x(i) - barW / 2;
                const by = PAD.top + innerH - h;
                const ph = part ? (Math.min(d[part.measure], d[measure]) / top) * innerH : 0;
                return (
                  <g key={d.date} opacity={hover === null || hover === i ? 1 : 0.55}>
                    <path
                      d={`M${bx},${by + h}V${by + r}Q${bx},${by} ${bx + r},${by}H${bx + barW - r}Q${bx + barW},${by} ${bx + barW},${by + r}V${by + h}Z`}
                      fill="var(--color-accent)"
                    />
                    {ph > 0 && (
                      <rect
                        x={bx}
                        y={PAD.top + innerH - ph}
                        width={barW}
                        height={ph}
                        fill="var(--color-success)"
                      />
                    )}
                  </g>
                );
              })}
            {kind === 'line' && (
              <path
                d={values.map((v, i) => `${i ? 'L' : 'M'}${x(i)},${y(v)}`).join('')}
                fill="none"
                stroke="var(--color-accent)"
                strokeWidth={2}
                strokeLinejoin="round"
              />
            )}
            {kind === 'line' && hover !== null && hovered && (
              <>
                <line
                  x1={x(hover)}
                  x2={x(hover)}
                  y1={PAD.top}
                  y2={PAD.top + innerH}
                  stroke="var(--color-muted)"
                  strokeDasharray="3 3"
                />
                <circle
                  cx={x(hover)}
                  cy={y(hovered[measure])}
                  r={5}
                  fill="var(--color-accent)"
                  stroke="var(--color-surface)"
                  strokeWidth={2}
                />
              </>
            )}
          </svg>
          {hover !== null && hovered && (
            <div
              aria-hidden="true"
              className="pointer-events-none absolute top-0 rounded-lg border border-border bg-surface-2 px-2.5 py-1.5 text-[13px] shadow-lg"
              style={{
                left: `${(Math.min(Math.max(x(hover), 50), width - 50) / width) * 100}%`,
                transform: 'translateX(-50%)',
              }}
            >
              <p className="text-muted">{dayLabel(hovered.date)}</p>
              <p className="font-semibold tabular-nums">{formatChips(hovered[measure])}</p>
              {part && (
                <p className="tabular-nums text-text-2">
                  {formatChips(hovered[part.measure])} {part.label.toLowerCase()}
                </p>
              )}
            </div>
          )}
        </div>
      )}
    </section>
  );
}
