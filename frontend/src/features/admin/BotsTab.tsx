import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { useState } from 'react';
import { Link, useSearchParams } from 'react-router';
import { useServices } from '../../app/services';
import { formatWhen } from '../../core/admin/admin';
import {
  BRAIN_NAMES,
  BRAIN_NOTES,
  BRAINS,
  brainStatus,
  changeText,
  listNames,
  loadedOn,
  modelTitle,
  movesText,
  outcomeName,
  serversWithoutModel,
  signedBb,
  versionSource,
  weekLine,
} from '../../core/admin/bots';
import type {
  BotBrain,
  BotDifficulty,
  BotDifficultyResponse,
  BotsOverviewResponse,
  BotTuningResponse,
  BotVersionResponse,
} from '../../core/api/types';
import { Alert } from '../../ui/Alert';
import { Button } from '../../ui/Button';
import { Segmented } from '../../ui/FormControls';
import { TextField } from '../../ui/TextField';

const card = 'rounded-2xl border border-border bg-surface';
const RUN_POLL_MS = 5000;
const heading = 'text-[13px] font-semibold uppercase tracking-[.08em] text-muted';
const DIFFICULTIES: BotDifficulty[] = ['EASY', 'MEDIUM', 'HARD'];
const DIFFICULTY_NAMES: Record<BotDifficulty, string> = {
  EASY: 'Easy',
  MEDIUM: 'Medium',
  HARD: 'Hard',
};

/** The admin console's Bots tab: each difficulty's brain, the nightly tuning, and its history. */
export function BotsTab() {
  const [params] = useSearchParams();
  const history = params.get('history') as BotDifficulty | null;
  if (history && DIFFICULTIES.includes(history)) return <TuningHistory difficulty={history} />;
  return <Overview />;
}

function Overview() {
  const { api } = useServices();
  const bots = useQuery({
    queryKey: ['admin', 'bots'],
    queryFn: () => api.adminBots(),
    // While a tuning run is going, check every few seconds so its results show when it ends.
    refetchInterval: (q) => (q.state.data?.tuning.runningSince ? RUN_POLL_MS : false),
  });
  return (
    <section className="flex flex-col gap-5" aria-label="Bots">
      <p className="text-[13px] text-muted">
        Bots only play at practice tables. A change here applies from each table’s next hand, and
        every change is logged. bb/100 = big blinds won per 100 hands.
      </p>
      {bots.isError && <Alert tone="error">{bots.error.message}</Alert>}
      {bots.isPending && <p className="text-muted">Loading the bots…</p>}
      {bots.data && (
        <>
          <ModelWarning data={bots.data} />
          <BrainCard data={bots.data} />
          <div className="grid gap-5 md:grid-cols-2">
            <TuningCard tuning={bots.data.tuning} />
            <ModelCard data={bots.data} />
          </div>
        </>
      )}
    </section>
  );
}

const warning = 'text-[#ffcf70]';

/** Servers that don't have the newest model: their Model bots play Tuned until it loads. */
function ModelWarning({ data }: { data: BotsOverviewResponse }) {
  const missing = serversWithoutModel(data);
  if (missing.length === 0) return null;
  const onModel = data.difficulties.filter((d) => d.brain === 'MODEL').map((d) => d.name);
  const problem = missing.find((s) => s.error !== null);
  return (
    <div
      role="status"
      className="rounded-xl border border-[#7a5a1e] bg-[#3a2f17] px-4 py-3 text-[14px] text-[#ffe2a8]"
    >
      <strong className="font-semibold">
        The trained model isn’t loaded on {listNames(missing.map((s) => s.node))}.
      </strong>{' '}
      {onModel.length > 0
        ? `${listNames(onModel)} bots there are playing with Tuned until it loads.`
        : 'Bots there would play with Tuned until it loads.'}
      {problem?.error && (
        <>
          {' '}
          {problem.error}
          {problem.errorAt && ` (${formatWhen(problem.errorAt)})`}.
        </>
      )}
    </div>
  );
}

interface Pending {
  difficulties: BotDifficulty[];
  brain: BotBrain;
}

function BrainCard({ data }: { data: BotsOverviewResponse }) {
  const { api } = useServices();
  const queryClient = useQueryClient();
  const [pending, setPending] = useState<Pending | null>(null);
  const [reason, setReason] = useState('');
  const save = useMutation({
    mutationFn: (p: Pending) => api.adminSetBotBrain(p.difficulties, p.brain, reason),
    onSuccess: (overview) => {
      queryClient.setQueryData(['admin', 'bots'], overview);
      void queryClient.invalidateQueries({ queryKey: ['admin', 'actions'] });
      setPending(null);
      setReason('');
    },
  });
  const options = BRAINS.map((b) => ({
    id: b,
    name: BRAIN_NAMES[b],
    disabled: b === 'MODEL' && !data.modelAvailable,
  }));
  const allSame = data.difficulties.every((d) => d.brain === data.difficulties[0]?.brain);
  const choose = (difficulties: BotDifficulty[], brain: BotBrain) => {
    save.reset();
    const changing = difficulties.filter(
      (id) => data.difficulties.find((d) => d.difficulty === id)?.brain !== brain,
    );
    setPending(changing.length === 0 ? null : { difficulties: changing, brain });
  };
  const all = pending !== null && pending.difficulties.length > 1;

  return (
    <div className={`${card} flex flex-col`}>
      <div className="flex flex-col gap-3 border-b border-border p-5 md:flex-row md:items-center md:justify-between">
        <div className="flex flex-col gap-0.5">
          <h2 className={heading}>Bot brain</h2>
          <p className="text-[14px] text-text-2">How each difficulty decides its moves.</p>
        </div>
        <div className="flex flex-col gap-1.5 md:items-end">
          <span className="text-[13px] text-muted">Set every difficulty to</span>
          <Segmented<BotBrain>
            label="Set every difficulty to"
            options={options}
            value={all ? pending.brain : allSame ? (data.difficulties[0]?.brain ?? null) : null}
            onChange={(b) => choose(DIFFICULTIES, b)}
          />
        </div>
      </div>
      {all && (
        <div className="border-b border-border p-5">
          <Confirm
            pending={pending}
            reason={reason}
            setReason={setReason}
            saving={save.isPending}
            error={save.error}
            onCancel={() => setPending(null)}
            onSave={() => save.mutate(pending)}
          />
        </div>
      )}
      {data.difficulties.map((d) => (
        <DifficultyRow
          key={d.difficulty}
          d={d}
          status={brainStatus(d, data)}
          warn={d.brain === 'MODEL' && (!data.model || serversWithoutModel(data).length > 0)}
          options={options}
          shown={!all && pending?.difficulties[0] === d.difficulty ? pending.brain : d.brain}
          onChoose={(b) => choose([d.difficulty], b)}
        >
          {!all && pending?.difficulties[0] === d.difficulty && (
            <Confirm
              pending={pending}
              reason={reason}
              setReason={setReason}
              saving={save.isPending}
              error={save.error}
              onCancel={() => setPending(null)}
              onSave={() => save.mutate(pending)}
            />
          )}
        </DifficultyRow>
      ))}
      {!data.modelAvailable && (
        <p className="border-t border-border px-5 py-3 text-[13px] text-muted">
          Model can be picked once a trained model passes its tests.
        </p>
      )}
    </div>
  );
}

function DifficultyRow({
  d,
  status,
  warn,
  options,
  shown,
  onChoose,
  children,
}: {
  d: BotDifficultyResponse;
  status: string;
  warn: boolean;
  options: { id: BotBrain; name: string; disabled: boolean }[];
  shown: BotBrain;
  onChoose: (b: BotBrain) => void;
  children: React.ReactNode;
}) {
  const week = weekLine(d);
  const botsWin = d.peopleBbPer100 !== null && d.peopleBbPer100 < 0;
  return (
    <div className="flex flex-col gap-3 border-b border-border p-5 last:border-0">
      <div className="flex flex-col gap-3 md:flex-row md:items-start md:justify-between">
        <div className="flex min-w-0 flex-col gap-1">
          <h3 className="text-[17px] font-bold">{d.name}</h3>
          <p className="text-[13px] text-muted">Goal: {d.goal}.</p>
          <p className="text-[13px] text-text-2">
            {week.hands}
            {week.result && (
              <>
                {' · '}
                <span className={botsWin ? 'text-success' : ''}>{week.result}</span>
              </>
            )}
          </p>
        </div>
        <div className="flex flex-col gap-1.5 md:items-end">
          <Segmented<BotBrain>
            label={`${d.name} bots brain`}
            options={options}
            value={shown}
            onChange={onChoose}
          />
          <span className="text-[13px] text-muted">
            <span className={warn ? warning : ''}>{status}</span>
            {' · '}
            <Link
              to={`/admin?tab=bots&history=${d.difficulty}`}
              className="text-accent underline-offset-2 hover:underline"
            >
              History
            </Link>
          </span>
        </div>
      </div>
      {children}
    </div>
  );
}

function Confirm({
  pending,
  reason,
  setReason,
  saving,
  error,
  onCancel,
  onSave,
}: {
  pending: Pending;
  reason: string;
  setReason: (r: string) => void;
  saving: boolean;
  error: Error | null;
  onCancel: () => void;
  onSave: () => void;
}) {
  const who =
    pending.difficulties.length === DIFFICULTIES.length
      ? 'every difficulty'
      : pending.difficulties.map((d) => `${DIFFICULTY_NAMES[d]} bots`).join(' and ');
  const title = `Switch ${who} to ${BRAIN_NAMES[pending.brain]}?`;
  return (
    <form
      noValidate
      aria-label={title}
      onSubmit={(e) => {
        e.preventDefault();
        onSave();
      }}
      className="flex flex-col gap-3 rounded-xl border border-border bg-surface-2 p-4"
    >
      <p className="text-[15px] font-semibold">{title}</p>
      <p className="text-[14px] text-text-2">{BRAIN_NOTES[pending.brain]}</p>
      <p className="text-[13px] text-muted">Practice tables switch after their current hand.</p>
      <TextField
        label="Reason (optional)"
        value={reason}
        maxLength={200}
        onChange={(e) => setReason(e.target.value)}
      />
      {error && <Alert tone="error">{error.message}</Alert>}
      <div className="flex flex-col-reverse gap-2 sm:flex-row sm:justify-end">
        <Button type="button" variant="ghost" onClick={onCancel}>
          Cancel
        </Button>
        <Button type="submit" loading={saving}>
          Switch to {BRAIN_NAMES[pending.brain]}
        </Button>
      </div>
    </form>
  );
}

function TuningCard({ tuning }: { tuning: BotTuningResponse }) {
  const { api } = useServices();
  const queryClient = useQueryClient();
  const saved = (overview: BotsOverviewResponse) => {
    queryClient.setQueryData(['admin', 'bots'], overview);
    void queryClient.invalidateQueries({ queryKey: ['admin', 'actions'] });
  };
  const toggle = useMutation({
    mutationFn: (paused: boolean) => api.adminSetBotTuningPaused(paused),
    onSuccess: saved,
  });
  const run = useMutation({ mutationFn: () => api.adminRunBotTuning(), onSuccess: saved });
  const on = tuning.enabled && !tuning.paused;
  const running = tuning.runningSince !== null;
  return (
    <div className={`${card} flex flex-col gap-4 p-5`}>
      <div className="flex items-start justify-between gap-3">
        <div className="flex flex-col gap-0.5">
          <h2 className={heading}>Nightly tuning</h2>
          <p className="text-[14px] text-text-2">
            {!tuning.enabled
              ? 'Switched off on the server (app.bot-learning.tuning.enabled).'
              : tuning.paused
                ? 'Paused. Tuned bots keep their current numbers.'
                : `${tuning.schedule}.`}
          </p>
        </div>
        {tuning.enabled && (
          <label className="flex min-h-11 shrink-0 cursor-pointer items-center gap-2">
            <span className="text-[14px]">{on ? 'On' : 'Paused'}</span>
            <button
              type="button"
              role="switch"
              aria-checked={on}
              aria-label="Nightly tuning"
              disabled={toggle.isPending}
              onClick={() => toggle.mutate(on)}
              className={`relative h-7 w-12 rounded-full transition-colors disabled:opacity-70 ${on ? 'bg-accent' : 'bg-border'}`}
            >
              <span
                className={`absolute top-0.5 size-6 rounded-full bg-white shadow transition-all ${on ? 'left-[22px]' : 'left-0.5'}`}
              />
            </button>
          </label>
        )}
      </div>
      {toggle.isError && <Alert tone="error">{toggle.error.message}</Alert>}
      {tuning.enabled && (
        <div className="flex flex-col gap-2 rounded-xl border border-border bg-surface-2 p-4 sm:flex-row sm:items-center sm:justify-between">
          <p className="text-[14px] text-text-2" aria-live="polite">
            {running
              ? `Running now, started ${formatWhen(tuning.runningSince ?? '')}. It takes about a minute.`
              : tuning.paused
                ? 'Resume tuning to run it now.'
                : 'Tune with the last 7 days of hands now, instead of waiting for tonight.'}
          </p>
          <Button
            variant="ghost"
            className="shrink-0"
            disabled={running || tuning.paused}
            loading={run.isPending}
            onClick={() => run.mutate()}
          >
            {running ? 'Running…' : 'Run tuning now'}
          </Button>
        </div>
      )}
      {run.isError && <Alert tone="error">{run.error.message}</Alert>}
      {tuning.lastRunAt === null ? (
        <p className="text-[14px] text-muted">It hasn’t run yet.</p>
      ) : (
        <div className="flex flex-col gap-2">
          <span className="text-[13px] text-muted">
            Last run: {formatWhen(tuning.lastRunAt)} · used the last 7 days of hands
          </span>
          <ul className="flex flex-col gap-2 text-[14px]">
            {tuning.lastRun.map((r) => (
              <li key={r.difficulty} className="flex gap-2">
                <span className="w-16 shrink-0 font-semibold">
                  {DIFFICULTY_NAMES[r.difficulty]}
                </span>
                <span className="text-text-2">
                  <span className="sr-only">{outcomeName(r.outcome)}: </span>
                  {r.detail}
                </span>
              </li>
            ))}
          </ul>
        </div>
      )}
    </div>
  );
}

function ModelCard({ data }: { data: BotsOverviewResponse }) {
  const model = data.model;
  const problem = data.modelServers.find((s) => s.error !== null);
  if (!model) {
    return (
      <div className={`${card} flex flex-col gap-2 p-5`}>
        <h2 className={heading}>Trained model</h2>
        <p className="text-[14px] text-text-2">No trained model yet.</p>
        <p className="text-[13px] text-muted">
          A model is only offered here after it beats the Hard bots in testing. Until then, bots
          play with Rules or Tuned.
        </p>
        {problem?.error && (
          <p className="text-[13px] text-muted">
            Last problem on {problem.node}: {problem.error}
            {problem.errorAt && ` (${formatWhen(problem.errorAt)})`}
          </p>
        )}
      </div>
    );
  }
  const partly = serversWithoutModel(data).length > 0;
  return (
    <div className={`${card} flex flex-col gap-4 p-5`}>
      <div className="flex flex-col gap-0.5">
        <h2 className={heading}>Trained model</h2>
        <p className="text-[14px] text-text-2">{modelTitle(model)}</p>
      </div>
      <dl className="grid grid-cols-2 gap-x-4 gap-y-3 text-[14px]">
        <BbFact label="Against Hard, heads-up" value={model.headsUpBbPer100} />
        <BbFact label="Against 5 Hard bots" value={model.sixHandedBbPer100} />
        <div className="flex flex-col">
          <dt className="text-[13px] text-muted">Test hands</dt>
          <dd className="font-semibold">
            {model.testHands === null ? 'Unknown' : model.testHands.toLocaleString('en-US')}
          </dd>
        </div>
        <div className="flex flex-col">
          <dt className="text-[13px] text-muted">Loaded on</dt>
          <dd className={`font-semibold ${partly ? warning : ''}`}>{loadedOn(data)}</dd>
        </div>
        <div className="col-span-2 flex flex-col">
          <dt className="text-[13px] text-muted">Fell back to Tuned (24 h)</dt>
          <dd className="font-semibold">{movesText(model.fallbacks24h)}</dd>
        </div>
      </dl>
      <p className="text-[13px] text-muted">
        A new model is only offered here after it passes the tests. Servers look for one at startup
        and every 6 hours.
      </p>
    </div>
  );
}

function BbFact({ label, value }: { label: string; value: number | null }) {
  return (
    <div className="flex flex-col">
      <dt className="text-[13px] text-muted">{label}</dt>
      <dd className={`font-semibold ${value !== null && value > 0 ? 'text-success' : ''}`}>
        {value === null ? 'Unknown' : `${signedBb(value)} bb/100`}
      </dd>
    </div>
  );
}

function TuningHistory({ difficulty }: { difficulty: BotDifficulty }) {
  const { api } = useServices();
  const history = useQuery({
    queryKey: ['admin', 'bots', 'history', difficulty],
    queryFn: () => api.adminBotHistory(difficulty),
  });
  const name = DIFFICULTY_NAMES[difficulty];
  return (
    <section className="flex flex-col gap-4" aria-label="Tuning history">
      <div className="flex flex-col gap-1">
        <Link to="/admin?tab=bots" className="flex min-h-11 items-center text-[14px] text-accent">
          ← Bots
        </Link>
        <h2 className="text-xl font-bold">{name} bots: tuning history</h2>
        <p className="text-[13px] text-muted">
          Each version’s numbers, newest first. A number moves at most 10% a night and never leaves
          its safe range. Rolling back makes a new version with the older numbers.
          {history.data && history.data.brain !== 'TUNED' && (
            <>
              {' '}
              {name} bots are on {BRAIN_NAMES[history.data.brain]} now, so these aren’t in play.
            </>
          )}
        </p>
      </div>
      {history.isError && <Alert tone="error">{history.error.message}</Alert>}
      {history.isPending && <p className="text-muted">Loading the history…</p>}
      {history.data && (
        <ul className={`${card} flex flex-col`}>
          {history.data.versions.map((v) => (
            <VersionRow key={v.version} difficulty={difficulty} v={v} />
          ))}
        </ul>
      )}
    </section>
  );
}

function VersionRow({ difficulty, v }: { difficulty: BotDifficulty; v: BotVersionResponse }) {
  const { api } = useServices();
  const queryClient = useQueryClient();
  const [open, setOpen] = useState(false);
  const [reason, setReason] = useState('');
  const rollback = useMutation({
    mutationFn: () => api.adminBotRollback(difficulty, v.version, reason),
    onSuccess: (h) => {
      queryClient.setQueryData(['admin', 'bots', 'history', difficulty], h);
      void queryClient.invalidateQueries({ queryKey: ['admin', 'bots'], exact: true });
      void queryClient.invalidateQueries({ queryKey: ['admin', 'actions'] });
      setOpen(false);
      setReason('');
    },
  });
  return (
    <li className="flex flex-col gap-3 border-b border-border p-5 last:border-0">
      <div className="flex flex-col gap-2 md:flex-row md:gap-5">
        <div className="flex shrink-0 flex-col gap-0.5 md:w-48">
          <span className="flex items-center gap-2">
            <span className="text-[17px] font-bold">v{v.version}</span>
            {v.latest && (
              <span className="rounded-full border border-accent/40 bg-accent/10 px-2 py-0.5 text-[12px] font-semibold text-accent">
                Newest
              </span>
            )}
          </span>
          {v.createdAt && <span className="text-[13px] text-muted">{formatWhen(v.createdAt)}</span>}
        </div>
        <div className="flex min-w-0 flex-1 flex-col gap-1">
          <span className="text-[13px] text-text-2">{versionSource(v)}</span>
          {v.note && <span className="break-words text-[13px] text-text-2">“{v.note}”</span>}
          {v.changes.length > 0 && (
            <ul className="flex list-disc flex-col gap-0.5 pl-5 text-[14px]">
              {v.changes.map((c) => (
                <li key={c.param}>{changeText(c)}</li>
              ))}
            </ul>
          )}
          {v.testResult && <span className="text-[13px] text-success">{v.testResult}</span>}
        </div>
        {!v.latest && !open && (
          <Button variant="ghost" className="self-start" onClick={() => setOpen(true)}>
            Roll back to v{v.version}
          </Button>
        )}
      </div>
      {open && (
        <form
          noValidate
          aria-label={`Roll back to v${v.version}?`}
          onSubmit={(e) => {
            e.preventDefault();
            rollback.mutate();
          }}
          className="flex flex-col gap-3 rounded-xl border border-border bg-surface-2 p-4"
        >
          <p className="text-[15px] font-semibold">Roll back to v{v.version}?</p>
          <p className="text-[14px] text-text-2">
            Tuned bots play v{v.version}’s numbers from their next hand, as a new version. Nightly
            tuning carries on from there unless you pause it.
          </p>
          <TextField
            label="Reason (optional)"
            value={reason}
            maxLength={200}
            onChange={(e) => setReason(e.target.value)}
          />
          {rollback.isError && <Alert tone="error">{rollback.error.message}</Alert>}
          <div className="flex flex-col-reverse gap-2 sm:flex-row sm:justify-end">
            <Button type="button" variant="ghost" onClick={() => setOpen(false)}>
              Cancel
            </Button>
            <Button type="submit" loading={rollback.isPending}>
              Roll back
            </Button>
          </div>
        </form>
      )}
    </li>
  );
}
