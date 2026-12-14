import { useMutation, useQuery } from '@tanstack/react-query';
import { useCallback, useEffect, useRef, useState, type ReactNode } from 'react';
import {
  Link,
  NavigationType,
  useBlocker,
  useLocation,
  useNavigate,
  useParams,
} from 'react-router';
import { useAuth, useServices, useTour } from '../../app/services';
import { ApiError } from '../../core/api/errors';
import type { ActionRequest, TableStateResponse } from '../../core/api/types';
import { isBot } from '../../core/practice/setup';
import { clockLeft, handRankName, type TableView } from '../../core/table/tableView';
import { seatPositions } from '../../core/table/seatLayout';
import { Alert } from '../../ui/Alert';
import { Button } from '../../ui/Button';
import { ChipIcon } from '../../ui/ChipIcon';
import { formatChips } from '../../ui/format';
import { PlayingCard } from '../../ui/PlayingCard';
import { formatCountdown, useNow } from '../../ui/useNow';
import { ActionPanel } from './ActionPanel';
import { CoachHint, CoachNote, CoachSwitch } from '../coach/CoachHints';
import { BustedPanel } from '../topup/TopUp';
import { useTopUp } from '../topup/useTopUp';
import { BuyInForm } from './BuyInForm';
import { LeaveTableDialog } from './LeaveTableDialog';
import { InviteButton, InviteDialog } from '../private/InviteDialog';
import { PrivateBadge } from '../private/parts';
import { SeatPod } from './SeatPod';
import { useLiveTable } from './useLiveTable';
import { bubbles, isMuted, unreadCount, type ChatState } from '../../core/table/chat';
import { ChatPanel, ChatSheet, ChatStrip, SeatBubble } from '../chat/TableChat';
import { useChatMutes } from '../chat/useChatMutes';
import { hasSeen } from '../../core/tour/tours';
import { TourOverlay } from '../tour/TourOverlay';

const STREET_LABEL: Record<string, string> = {
  WAITING: 'Waiting for the next hand',
  PRE_FLOP: 'Pre-flop',
  FLOP: 'Flop',
  TURN: 'Turn',
  RIVER: 'River',
  SHOWDOWN: 'Showdown',
};

/** A live table: watch it, take a seat, and play. */
export function TablePage() {
  const tableId = Number(useParams().tableId);
  // Keyed so another table starts from scratch.
  return <LiveTable key={tableId} tableId={tableId} />;
}

function LiveTable({ tableId }: { tableId: number }) {
  const { api, queryClient } = useServices();
  const cachedUser = useAuth((s) => s.user);
  const me = useQuery({ queryKey: ['me'], queryFn: api.me });
  const user = me.data ?? cachedUser;
  const tables = useQuery({ queryKey: ['tables'], queryFn: api.tables });
  const summary = tables.data?.find((t) => t.id === tableId);
  // The first state comes over REST (and tells us if the table doesn't exist); then the socket.
  const initial = useQuery({
    queryKey: ['table', tableId],
    queryFn: () => api.table(tableId),
    enabled: Number.isInteger(tableId),
    staleTime: 0,
  });
  const { view, status, socketError, chat, sendChat, chatError } = useLiveTable(tableId);
  const state = view.state ?? initial.data ?? null;

  // Private tables: the invite (and whether the host is closing it), kept fresh for members.
  const isPrivate = state?.privateTable === true;
  const privateInfo = useQuery({
    queryKey: ['private-table', tableId],
    queryFn: () => api.privateTable(tableId),
    enabled: isPrivate,
    refetchInterval: 5000,
    retry: false,
  });
  const privateClosed =
    isPrivate && privateInfo.error instanceof ApiError && privateInfo.error.status === 404;
  useEffect(() => {
    // Closed with chips on the table: they went back to the balance.
    if (privateClosed) void queryClient.invalidateQueries({ queryKey: ['me'] });
  }, [privateClosed, queryClient]);
  // Just created: the invite opens straight away so the host can share it.
  const location = useLocation();
  const [inviteOpen, setInviteOpen] = useState(
    () => (location.state as { invite?: boolean } | null)?.invite === true,
  );

  const [pickedSeat, setPickedSeat] = useState<number | null>(null);
  const [error, setError] = useState<string | null>(null);
  /** Asked to leave during a hand they're dealt into: the server only allows it between hands. */
  const [leaving, setLeaving] = useState(false);
  const topUp = useTopUp();

  const refreshBalance = () => {
    void queryClient.invalidateQueries({ queryKey: ['me'] });
    void queryClient.invalidateQueries({ queryKey: ['tables'] });
  };
  const onError = (e: Error) => setError(e.message);
  const sitDown = useMutation({
    mutationFn: ({ seat, buyIn }: { seat: number; buyIn: number }) =>
      api.sitDown(tableId, { seat, buyIn }),
    onSuccess: () => {
      setPickedSeat(null);
      setError(null);
      refreshBalance();
    },
    onError,
  });
  const standUp = useMutation({
    mutationFn: () => api.standUp(tableId),
    onSuccess: () => {
      setError(null);
      refreshBalance();
    },
    onError,
    onSettled: () => setLeaving(false),
  });
  const sitOutIn = useMutation({
    mutationFn: (out: boolean) => (out ? api.sitOut(tableId) : api.sitIn(tableId)),
    onSuccess: () => setError(null),
    onError,
  });
  /**
   * Out of chips: optionally claim the free top-up, then leave the seat and sit straight back
   * down in it with the most the balance allows (up to the table's maximum buy-in).
   */
  const rebuy = useMutation({
    mutationFn: async ({ seat, topUpFirst }: { seat: number; topUpFirst: boolean }) => {
      let balance = user?.chipBalance ?? 0;
      if (topUpFirst) balance = (await topUp.claim.mutateAsync()).chipBalance;
      await api.standUp(tableId);
      const maxBuyIn = summary?.maxBuyIn ?? state!.bigBlind * 100;
      await api.sitDown(tableId, { seat, buyIn: Math.min(maxBuyIn, balance) });
    },
    onSuccess: () => setError(null),
    onError,
    onSettled: refreshBalance,
  });
  const act = useMutation({
    mutationFn: (action: ActionRequest) => api.act(tableId, action),
    onSuccess: () => setError(null),
    onError,
  });
  const showCards = useMutation({
    mutationFn: () => api.showCards(tableId),
    onSuccess: () => setError(null),
    onError,
  });

  // Practice tables: free practice chips against bots, ended rather than left.
  const practice = state?.practice === true;
  // Table chat: not at practice tables, and not for players who turned it off.
  const chatOn = !!state && !practice && tableId > 0 && user?.showTableChat !== false;
  const mutes = useChatMutes(chatOn);
  const [chatOpen, setChatOpen] = useState(false);
  const [chatSeenAt, setChatSeenAt] = useState(() => Date.now());
  const closeChat = useCallback(() => {
    setChatOpen(false);
    setChatSeenAt(Date.now());
  }, []);
  const practiceOptions = useQuery({
    queryKey: ['practice-options'],
    queryFn: api.practiceOptions,
    staleTime: Infinity,
    enabled: practice,
  });
  const endPractice = useMutation({
    mutationFn: api.endPractice,
    onSuccess: () => {
      queryClient.removeQueries({ queryKey: ['practice-table'] });
      void navigate('/practice');
    },
    onError,
  });
  const practiceRebuy = useMutation({
    mutationFn: api.practiceRebuy,
    onSuccess: () => setError(null),
    onError,
  });
  // The practice coach: the table's own switch, saved for next time too (the table comes back
  // over the socket with the change).
  const [coachChoice, setCoachChoice] = useState<boolean | null>(null);
  const coachSwitch = useMutation({
    mutationFn: api.setPracticeCoach,
    onSuccess: (r) => {
      setError(null);
      setCoachChoice(r.on);
      queryClient.setQueryData(['me'], (old: typeof me.data) =>
        old ? { ...old, coachHints: r.on } : old,
      );
    },
    onError,
  });
  const coachOn = coachSwitch.isPending
    ? coachSwitch.variables
    : (coachChoice ?? state?.coach?.on ?? user?.coachHints ?? true);
  const coachHint =
    practice &&
    coachOn &&
    state?.legalActions.yourTurn &&
    state.coach?.hint?.handNumber === state.handNumber
      ? state.coach.hint
      : null;
  const coachNote =
    practice && coachOn && !state?.legalActions.yourTurn ? (state?.coach?.note ?? null) : null;

  const mine = state?.seats.find((s) => s.seat === state.yourSeat);
  const dealtIn = !!mine && state?.street !== 'WAITING' && mine.status !== 'NOT_IN_HAND';
  const seated = (state?.yourSeat ?? -1) >= 0;

  // The browser's Back (and Forward) button while seated asks first, so nobody leaves a seat
  // behind by accident. Links in the page (like the lobby arrow) aren't asked about.
  const navigate = useNavigate();
  // Leaving a practice table keeps it running (it can be ended on the page), so Back doesn't ask.
  const seatedRef = useRef(seated && !practice);
  const goingBack = useRef(false);
  useEffect(() => {
    seatedRef.current = seated && !practice;
  }, [seated, practice]);
  const blocker = useBlocker(
    ({ historyAction }) =>
      historyAction === NavigationType.Pop && seatedRef.current && !goingBack.current,
  );
  /** Chose "Leave after this hand" from the Back dialog: go back once the seat is given up. */
  const [backWhenLeft, setBackWhenLeft] = useState(false);
  const goBack = useCallback(() => {
    goingBack.current = true;
    void navigate(-1);
  }, [navigate]);

  const { mutate: leaveSeat, isPending: leavePending } = standUp;
  useEffect(() => {
    if (leaving && mine && !dealtIn && !leavePending) {
      leaveSeat(undefined, { onSuccess: () => backWhenLeft && goBack() });
    }
  }, [leaving, mine, dealtIn, leavePending, leaveSeat, backWhenLeft, goBack]);

  // Closing or reloading the tab mid-hand gets the browser's own "Leave site?" warning.
  useEffect(() => {
    if (!dealtIn || practice) return;
    const warn = (event: BeforeUnloadEvent) => {
      event.preventDefault();
      // Older browsers only warn when this is set.
      event.returnValue = '';
    };
    window.addEventListener('beforeunload', warn);
    return () => window.removeEventListener('beforeunload', warn);
  }, [dealtIn, practice]);

  // The table tour: offered once, the first time at a table, while not in a hand (at a practice
  // table, from the start). It steps aside while it's the player's turn on the clock.
  const startTour = useTour((s) => s.start);
  const tourOffered = useRef(false);
  const tablePath = location.pathname;
  const yourTurnOnClock = !!state?.legalActions.yourTurn && (state?.actionSeconds ?? 0) > 0;
  useEffect(() => {
    if (!state || !me.data || tourOffered.current || hasSeen(me.data, 'table')) return;
    if (!practice && dealtIn) return;
    tourOffered.current = true;
    startTour('table', tablePath, { welcome: true });
  }, [state, me.data, practice, dealtIn, startTour, tablePath]);

  const { reset: stayAtTable } = blocker;
  const stay = useCallback(() => stayAtTable?.(), [stayAtTable]);
  const leaveFromDialog = () => {
    if (blocker.state !== 'blocked') return;
    if (dealtIn) {
      blocker.reset();
      setLeaving(true);
      setBackWhenLeft(true);
      return;
    }
    standUp.mutate(undefined, {
      onSuccess: () => {
        goingBack.current = true;
        blocker.proceed();
      },
      onError: () => blocker.reset(),
    });
  };

  if (
    !Number.isInteger(tableId) ||
    (initial.error instanceof ApiError && initial.error.status === 404)
  ) {
    if (tableId < 0) {
      return (
        <TableFrame title="Practice table" balance={user?.chipBalance} practice>
          <div className="mx-auto flex max-w-md flex-col items-center gap-4 px-4 py-16 text-center">
            <p className="text-muted">This practice table has ended.</p>
            <Link to="/practice" className="font-semibold text-accent hover:text-accent-hover">
              Start a new one
            </Link>
          </div>
        </TableFrame>
      );
    }
    return (
      <TableFrame title="Table not found" balance={user?.chipBalance}>
        <div className="mx-auto flex max-w-md flex-col items-center gap-4 px-4 py-16 text-center">
          <p className="text-muted">This table doesn't exist or has closed.</p>
          <Link to="/lobby" className="font-semibold text-accent hover:text-accent-hover">
            Back to the lobby
          </Link>
        </div>
      </TableFrame>
    );
  }

  if (!state) {
    return (
      <TableFrame title={summary?.name ?? 'Table'} balance={user?.chipBalance}>
        <div className="px-4 py-16 text-center">
          {initial.isError ? (
            <Alert tone="error">Couldn't load the table. {initial.error.message}</Alert>
          ) : (
            <p className="text-muted">Loading the table…</p>
          )}
        </div>
      </TableFrame>
    );
  }

  if (privateClosed) {
    return (
      <TableFrame title={state.name} balance={user?.chipBalance} privateTable>
        <div className="mx-auto flex max-w-md flex-col items-center gap-4 px-4 py-16 text-center">
          <p className="text-muted">
            This private table has closed. Any chips left on it went back to their players'
            balances.
          </p>
          <Link to="/lobby" className="font-semibold text-accent hover:text-accent-hover">
            Back to the lobby
          </Link>
        </div>
      </TableFrame>
    );
  }

  const mySeat = state.seats.find((s) => s.seat === state.yourSeat);
  const handRunning = state.street !== 'WAITING';
  const inHand =
    handRunning && !!mySeat && (mySeat.status === 'ACTIVE' || mySeat.status === 'ALL_IN');
  const minBuyIn = summary?.minBuyIn ?? state.bigBlind * 20;
  // Seated with nothing left after a hand: offer a rebuy (and the free top-up) instead.
  const busted = !!mySeat && mySeat.stack === 0 && !inHand;
  const clockLabel =
    state.actionSeconds === 0
      ? `${state.speedName}, no clock`
      : `${state.speedName} ${state.actionSeconds} s`;
  const subtitle = `Blinds ${formatChips(state.smallBlind)}/${formatChips(state.bigBlind)} · ${clockLabel} · ${
    STREET_LABEL[state.street] ?? state.street
  }`;

  const chatProps = {
    lines: chat.lines,
    me: user?.username,
    canChat: seated,
    maxLength: chat.maxLength,
    players: state.seats
      .filter((s) => s.seat !== state.yourSeat)
      .map((s) => ({ name: s.name, avatar: s.avatar })),
    mutes,
    onSend: sendChat,
    error: chatError,
  };
  const lastLine = chat.lines.findLast(
    (l) => l.kind === 'message' && !isMuted(mutes.names, l.username),
  ) as Extract<ChatState['lines'][number], { kind: 'message' }> | undefined;

  return (
    <TableFrame
      title={state.name}
      subtitle={subtitle}
      balance={user?.chipBalance}
      practice={practice}
      privateTable={isPrivate}
      onInvite={privateInfo.data ? () => setInviteOpen(true) : undefined}
      onTour={() => startTour('table', tablePath)}
      coach={
        practice
          ? { on: coachOn, busy: coachSwitch.isPending, onChange: (on) => coachSwitch.mutate(on) }
          : undefined
      }
    >
      <TourOverlay extra={{ table: { seated, practice } }} paused={yourTurnOnClock} />
      {inviteOpen && privateInfo.data && (
        <InviteDialog table={privateInfo.data} onClose={() => setInviteOpen(false)} />
      )}
      {blocker.state === 'blocked' && (
        <LeaveTableDialog
          dealtIn={dealtIn}
          busy={standUp.isPending}
          onStay={stay}
          onLeave={leaveFromDialog}
        />
      )}
      {chatOn && chatOpen && <ChatSheet {...chatProps} onClose={closeChat} />}
      <div
        className={`mx-auto flex w-full max-w-5xl gap-4 px-3 pb-6 pt-3 md:px-6 ${chatOn ? 'lg:max-w-7xl 2xl:max-w-[1600px]' : 'xl:max-w-7xl'}`}
      >
        <div className="flex min-w-0 flex-1 flex-col gap-3">
          {status === 'reconnecting' && (
            <p
              role="status"
              className="rounded-lg bg-surface px-3 py-2 text-center text-sm text-muted"
            >
              Connection lost. Reconnecting…
            </p>
          )}
          {privateInfo.data?.closing && (
            <p
              role="status"
              className="rounded-lg border border-border bg-surface px-3 py-2 text-center text-sm text-text-2"
            >
              The host is closing this table. It ends after this hand, and everyone's chips go back
              to their balance.
            </p>
          )}
          {(error ?? socketError) && (
            <Alert tone="error" onDismiss={() => setError(null)}>
              {error ?? socketError}
            </Alert>
          )}

          <Felt
            state={state}
            view={view}
            chat={chatOn ? chat : null}
            muted={mutes.names}
            canPickSeat={!seated}
            onPickSeat={(seat) => {
              setError(null);
              setPickedSeat(seat);
            }}
          />

          {chatOn ? (
            <ChatStrip
              last={lastLine ? { name: lastLine.username, text: lastLine.text } : null}
              unread={chatOpen ? 0 : unreadCount(chat, chatSeenAt, mutes.names, user?.username)}
              onOpen={() => setChatOpen(true)}
            />
          ) : (
            !practice &&
            user?.showTableChat === false && (
              <p className="text-center text-[13px] text-muted">
                Table chat is off.{' '}
                <Link
                  to="/profile#table-chat"
                  className="font-semibold text-accent hover:text-accent-hover"
                >
                  Turn it on
                </Link>
              </p>
            )
          )}

          {pickedSeat !== null && !seated && (
            <BuyInForm
              seat={pickedSeat}
              minBuyIn={minBuyIn}
              maxBuyIn={summary?.maxBuyIn ?? state.bigBlind * 100}
              balance={user?.chipBalance ?? 0}
              busy={sitDown.isPending}
              onConfirm={(buyIn) => sitDown.mutate({ seat: pickedSeat, buyIn })}
              onCancel={() => setPickedSeat(null)}
            />
          )}

          {!seated && pickedSeat === null && (
            <p className="text-center text-sm text-muted">
              {state.seats.length < state.maxSeats
                ? 'Pick an empty seat to join the game.'
                : 'The table is full. You can watch.'}
            </p>
          )}

          {seated && mySeat && (
            <section
              aria-label="Your hand"
              className={`flex flex-col gap-3 md:mx-auto md:grid md:w-full md:max-w-[760px] md:grid-cols-[auto_1fr] md:items-center md:gap-x-6 md:pt-8 ${practice && coachOn ? 'lg:max-w-[1120px] lg:grid-cols-[auto_1fr_320px]' : ''}`}
            >
              <div className="md:col-start-1 md:row-span-3 md:row-start-1">
                <HeroCards state={state} view={view} />
              </div>
              {state.canShowCards && (
                <div className="flex flex-col items-center gap-1 md:col-start-2">
                  <Button
                    variant="secondary"
                    loading={showCards.isPending}
                    onClick={() => showCards.mutate()}
                  >
                    Show my cards
                  </Button>
                  <span className="text-xs text-muted">
                    {view.result?.mucked.includes(state.yourSeat)
                      ? 'You mucked, so nobody saw your cards.'
                      : 'Nobody saw your cards. Show them before the next hand?'}
                  </span>
                </div>
              )}
              {!busted && (coachHint || coachNote) && (
                <div className="md:col-start-2 lg:col-start-3 lg:row-span-3 lg:row-start-1 lg:self-center">
                  {coachHint ? (
                    <CoachHint
                      key={`${coachHint.handNumber}-${coachHint.street}-${coachHint.pot}`}
                      hint={coachHint}
                      last={state.coach?.note}
                    />
                  ) : (
                    coachNote && <CoachNote note={coachNote} />
                  )}
                </div>
              )}
              <div data-tour="your-move" className="flex flex-col gap-3 md:col-start-2">
                {busted && practice ? (
                  <PracticeBustedPanel
                    amount={
                      practiceOptions.data
                        ? state.bigBlind * practiceOptions.data.startingBigBlinds
                        : undefined
                    }
                    busy={practiceRebuy.isPending}
                    ending={endPractice.isPending}
                    onRebuy={() => practiceRebuy.mutate()}
                    onEnd={() => endPractice.mutate()}
                  />
                ) : busted ? (
                  <BustedPanel
                    status={topUp.status}
                    canRebuy={(user?.chipBalance ?? 0) >= minBuyIn}
                    busy={rebuy.isPending}
                    onRebuy={(topUpFirst) => rebuy.mutate({ seat: mySeat.seat, topUpFirst })}
                    onLeave={() => standUp.mutate()}
                    leaving={standUp.isPending}
                  />
                ) : state.legalActions.yourTurn ? (
                  <>
                    <TurnClock view={view} />
                    <ActionPanel
                      key={`${state.handNumber}-${state.street}-${state.currentBet}`}
                      state={state}
                      busy={act.isPending}
                      onAct={(a) => act.mutate(a)}
                    />
                  </>
                ) : (
                  <p className="text-center text-sm text-muted">
                    {waitingText(state, inHand, mySeat.sittingOut)}
                  </p>
                )}
              </div>
              <div
                data-tour="seat-buttons"
                className={`flex justify-center gap-2 md:col-start-2 ${busted ? 'hidden' : ''}`}
              >
                <Button
                  variant="ghost"
                  loading={sitOutIn.isPending}
                  onClick={() => sitOutIn.mutate(!mySeat.sittingOut)}
                >
                  {mySeat.sittingOut ? "I'm back" : 'Sit out next hand'}
                </Button>
                {practice ? (
                  <Button
                    variant="ghost"
                    loading={endPractice.isPending}
                    onClick={() => endPractice.mutate()}
                  >
                    End practice
                  </Button>
                ) : dealtIn ? (
                  <Button
                    variant="ghost"
                    aria-pressed={leaving}
                    loading={standUp.isPending}
                    onClick={() => {
                      setLeaving((l) => !l);
                      setBackWhenLeft(false);
                    }}
                  >
                    {leaving ? 'Leaving after this hand' : 'Leave after this hand'}
                  </Button>
                ) : (
                  <Button
                    variant="ghost"
                    loading={standUp.isPending}
                    onClick={() => standUp.mutate()}
                  >
                    Leave seat
                  </Button>
                )}
              </div>
            </section>
          )}
        </div>
        {chatOn && (
          <aside
            data-tour="chat"
            className="sticky top-3 hidden h-[calc(100dvh-5.5rem)] w-[320px] shrink-0 self-start lg:block"
          >
            <ChatPanel {...chatProps} />
          </aside>
        )}
      </div>
    </TableFrame>
  );
}

function waitingText(state: TableStateResponse, inHand: boolean, sittingOut: boolean): string {
  if (sittingOut) return "You're sitting out. You'll be dealt in when you come back.";
  if (state.street === 'WAITING') {
    return state.seats.filter((s) => !s.sittingOut).length < 2
      ? 'Waiting for another player…'
      : 'Next hand starting soon…';
  }
  if (!inHand) return "You'll be dealt in next hand.";
  const toAct = state.seats.find((s) => s.seat === state.toActSeat);
  return toAct ? `Waiting for ${toAct.name}…` : '';
}

/** Header of the table page: back to the lobby, the table, and the balance. */
function TableFrame({
  title,
  subtitle,
  balance,
  practice = false,
  privateTable = false,
  onInvite,
  onTour,
  coach,
  children,
}: {
  title: string;
  subtitle?: string;
  balance?: number;
  /** A practice table: back goes to the Practice tab, and a badge stands in for the balance. */
  practice?: boolean;
  /** A private table: a lock next to the name. */
  privateTable?: boolean;
  /** Opens the invite (private tables, once it has loaded). */
  onInvite?: () => void;
  /** Starts the table tour (the ? button). */
  onTour?: () => void;
  /** At a practice table: the Coach switch. */
  coach?: { on: boolean; busy: boolean; onChange: (on: boolean) => void };
  children: ReactNode;
}) {
  return (
    <div className="flex flex-1 flex-col">
      <header className="flex h-14 items-center justify-between gap-3 border-b border-border px-3 md:px-6">
        <Link
          to={practice ? '/practice' : '/lobby'}
          data-tour="back"
          aria-label={practice ? 'Back to practice' : 'Back to the lobby'}
          className="grid size-11 place-items-center rounded-[10px] border border-border bg-surface hover:bg-surface-2"
        >
          <svg
            viewBox="0 0 24 24"
            className="size-5"
            fill="none"
            stroke="currentColor"
            strokeWidth="2"
            aria-hidden="true"
          >
            <path d="M15 6l-6 6 6 6" />
          </svg>
        </Link>
        <div className="flex min-w-0 flex-1 flex-col items-center">
          <div className="flex max-w-full items-center gap-2">
            <h1 className="truncate text-[15px] font-semibold">{title}</h1>
            {privateTable && <PrivateBadge />}
          </div>
          {subtitle && <span className="max-w-full truncate text-xs text-muted">{subtitle}</span>}
        </div>
        {onTour && (
          <button
            type="button"
            onClick={onTour}
            data-tour="tour-button"
            aria-label="Tour this page"
            title="Tour this page"
            className="grid size-11 shrink-0 place-items-center rounded-[10px] border border-border bg-surface text-[17px] font-bold text-text-2 hover:bg-surface-2 hover:text-text"
          >
            ?
          </button>
        )}
        {coach && <CoachSwitch {...coach} />}
        {practice ? (
          <span
            className="hidden h-8 shrink-0 items-center rounded-full border border-accent/60 bg-accent/10 px-3 text-[12px] font-bold uppercase tracking-[.08em] text-accent sm:flex"
            title="Practice chips only: your balance isn't used here"
          >
            Practice
          </span>
        ) : (
          <div className="flex shrink-0 items-center gap-2">
            {onInvite && <InviteButton onClick={onInvite} />}
            {/* A new tab, so looking back at a hand never leaves the seat. */}
            <a
              href="/history/latest"
              target="_blank"
              rel="noopener"
              data-tour="last-hand"
              aria-label="Last hand (opens in a new tab)"
              title="Last hand"
              className="grid size-11 place-items-center rounded-[10px] border border-border bg-surface text-text-2 hover:bg-surface-2 hover:text-text"
            >
              <svg
                viewBox="0 0 24 24"
                className="size-5"
                fill="none"
                stroke="currentColor"
                strokeWidth="2"
                strokeLinecap="round"
                strokeLinejoin="round"
                aria-hidden="true"
              >
                <path d="M3 12a9 9 0 1 0 3-6.7L3 8" />
                <path d="M3 3v5h5" />
                <path d="M12 7v5l3 2" />
              </svg>
            </a>
            <div
              className="flex h-8 items-center gap-1.5 rounded-full border border-border bg-surface px-2.5"
              title="Chip balance"
            >
              <ChipIcon className="size-3.5 text-accent" />
              <span className="text-[13px] font-semibold">
                <span className="sr-only">Balance </span>
                {balance === undefined ? '—' : formatChips(balance)}
              </span>
            </div>
          </div>
        )}
      </header>
      {children}
    </div>
  );
}

/** The oval table with the seats around it, the board and the pot in the middle. */
function Felt({
  state,
  view,
  chat,
  muted,
  canPickSeat,
  onPickSeat,
}: {
  state: TableStateResponse;
  view: TableView;
  /** Null when chat is off here: no speech bubbles. */
  chat: ChatState | null;
  muted: Set<string>;
  canPickSeat: boolean;
  onPickSeat: (seat: number) => void;
}) {
  const now = useNow(250);
  const handRunning = state.street !== 'WAITING';
  const result = !handRunning ? view.result : null;
  const board = handRunning ? state.board : (result?.board ?? []);
  const bySeat = new Map(state.seats.map((s) => [s.seat, s]));
  const positions = seatPositions(state.maxSeats, Math.max(0, state.yourSeat));

  const said = chat ? bubbles(chat, muted, now) : new Map<string, string>();

  const clock = clockLeft(view, now);
  const clockSeat = view.state?.actionClock.seat ?? -1;
  const clockTotal = view.state
    ? view.state.actionClock.actionMsLeft + view.state.actionClock.timeBankMsLeft
    : 0;

  // From md up the felt is sized by the window's height too, so your cards and the action
  // buttons (about 300 px with the header) stay on screen: never under 640 px wide (nine seats
  // fit), at most 1120 px. On phones the side seats of 8 and 9 seat tables would hang past the
  // screen edge, so below md a seat never sits closer to the edge than half its width
  // (--seat-inset; 0 from md up, where the page padding has room).
  return (
    <div
      data-tour="felt"
      className="relative mx-auto aspect-[3/4] w-full max-w-[480px] [--seat-inset:42px] md:aspect-[16/9] md:[--seat-inset:0px] md:w-[min(100%,max(640px,calc((100dvh_-_300px)*16/9)))] md:max-w-[1120px]"
    >
      <div
        className="absolute inset-[9%] rounded-[50%] border-[10px] border-[#0b1f14] bg-[radial-gradient(ellipse_at_50%_45%,var(--color-felt-light)_0%,var(--color-felt-dark)_72%)] shadow-[0_0_0_2px_var(--color-border),inset_0_0_30px_rgba(0,0,0,.45),0_20px_40px_rgba(0,0,0,.5)]"
        aria-hidden="true"
      />

      <div className="absolute inset-x-[8%] top-1/2 flex -translate-y-1/2 flex-col items-center gap-2">
        <div
          className={`flex items-center gap-1.5 rounded-full bg-black/35 px-3 py-1 ${
            handRunning ? '' : 'invisible'
          }`}
        >
          <ChipIcon className="size-4 text-accent" />
          <span className="text-sm font-bold">Pot {formatChips(state.potTotal)}</span>
        </div>
        <div className="flex gap-1" role="list" aria-label="Board">
          {Array.from({ length: 5 }, (_, i) =>
            board[i] ? (
              <div role="listitem" key={board[i]}>
                <PlayingCard code={board[i]} size="sm" />
              </div>
            ) : (
              <div
                key={`empty-${i}`}
                aria-hidden="true"
                className="h-[62px] w-11 rounded-md border-2 border-dashed border-white/20"
              />
            ),
          )}
        </div>
        {result && <ResultLine state={state} view={view} />}
      </div>

      {positions.map(({ seat, x, y }) => {
        const player = bySeat.get(seat);
        const betX = 50 + (x - 50) * 0.55;
        const betY = 50 + (y - 50) * 0.55;
        return (
          <div key={seat}>
            {player && player.streetBet > 0 && handRunning && (
              <span
                className="absolute flex -translate-x-1/2 -translate-y-1/2 items-center gap-1 rounded-full bg-black/45 px-2 py-0.5 text-xs font-semibold"
                style={{ left: `${betX}%`, top: `${betY}%` }}
              >
                <ChipIcon className="size-3 text-accent" />
                {formatChips(player.streetBet)}
              </span>
            )}
            <div
              className="absolute -translate-x-1/2 -translate-y-1/2"
              style={{
                left: `clamp(var(--seat-inset), ${x}%, calc(100% - var(--seat-inset)))`,
                top: `${y}%`,
              }}
            >
              {player && said.has(player.name) && (
                <SeatBubble x={x} text={said.get(player.name)!} />
              )}
              {player ? (
                <SeatPod
                  seat={player}
                  isYou={seat === state.yourSeat}
                  isButton={seat === state.buttonSeat && state.handNumber > 0}
                  toAct={handRunning && seat === state.toActSeat}
                  clockFraction={
                    handRunning && seat === clockSeat && clockTotal > 0
                      ? (clock.actionMs + clock.timeBankMs) / clockTotal
                      : null
                  }
                  inTimeBank={clock.actionMs === 0}
                  lastAction={view.lastActions[seat]}
                  shownCards={result?.shown[seat]?.cards}
                  won={result?.winnings[seat]}
                  mucked={result?.mucked.includes(seat)}
                  handRunning={handRunning}
                  bot={state.practice && isBot(player.playerId)}
                />
              ) : canPickSeat ? (
                <button
                  type="button"
                  onClick={() => onPickSeat(seat)}
                  aria-label={`Sit in seat ${seat + 1}`}
                  className="grid min-h-11 w-[84px] place-items-center rounded-xl border-2 border-dashed border-white/30 bg-black/25 text-xs font-semibold text-text-2 hover:border-accent hover:text-text md:w-[104px]"
                >
                  Sit here
                </button>
              ) : (
                <span
                  className="block h-11 w-[84px] rounded-xl border border-dashed border-white/10 md:w-[104px]"
                  aria-hidden="true"
                />
              )}
            </div>
          </div>
        );
      })}
    </div>
  );
}

/** "alice wins 120 with a flush" under the board after a hand. */
function ResultLine({ state, view }: { state: TableStateResponse; view: TableView }) {
  const result = view.result;
  if (!result) return null;
  const parts = Object.entries(result.winnings).map(([seat, won]) => {
    const n = Number(seat);
    const name =
      n === state.yourSeat
        ? 'You'
        : (state.seats.find((s) => s.seat === n)?.name ?? `Seat ${n + 1}`);
    const rank = result.shown[n]?.rank;
    return `${name} ${n === state.yourSeat ? 'win' : 'wins'} ${formatChips(won)}${rank ? ` with ${handRankName(rank).toLowerCase()}` : ''}`;
  });
  return (
    <p
      role="status"
      className="rounded-lg bg-black/45 px-3 py-1 text-center text-[13px] font-semibold text-accent"
    >
      {parts.join(' · ')}
    </p>
  );
}

/** The viewer's hole cards, large, under the table. */
function HeroCards({ state, view }: { state: TableStateResponse; view: TableView }) {
  const mine = state.seats.find((s) => s.seat === state.yourSeat);
  const cards =
    mine && mine.holeCards.length > 0
      ? mine.holeCards
      : state.street === 'WAITING'
        ? (view.result?.yourCards ?? [])
        : [];
  if (cards.length === 0) return null;
  const folded = mine?.status === 'FOLDED' || state.street === 'WAITING';
  return (
    <div
      data-tour="hero-cards"
      className={`flex justify-center gap-2 ${folded ? 'opacity-50' : ''}`}
      role="list"
      aria-label="Your cards"
    >
      {cards.map((c, i) => (
        <div role="listitem" key={c} className={i === 0 ? '-rotate-3' : 'rotate-3'}>
          <PlayingCard code={c} size="md" />
        </div>
      ))}
    </div>
  );
}

/** Time left to act: the action clock, then the time bank. */
function TurnClock({ view }: { view: TableView }) {
  const now = useNow(250);
  const { actionMs, timeBankMs } = clockLeft(view, now);
  if (!view.state || view.state.actionClock.seat < 0) return null;
  const inBank = actionMs === 0;
  return (
    <p
      className={`text-center text-sm font-semibold ${inBank ? 'text-danger-text' : 'text-text-2'}`}
    >
      Your turn · {inBank ? `time bank ${formatCountdown(timeBankMs)}` : formatCountdown(actionMs)}
    </p>
  );
}

/** Out of practice chips: a free rebuy, or end the practice table. */
function PracticeBustedPanel({
  amount,
  busy,
  ending,
  onRebuy,
  onEnd,
}: {
  /** The starting stack the rebuy refills to, once known. */
  amount: number | undefined;
  busy: boolean;
  ending: boolean;
  onRebuy: () => void;
  onEnd: () => void;
}) {
  return (
    <section
      aria-label="Out of practice chips"
      className="flex flex-col gap-3 rounded-2xl border border-border bg-surface p-4 text-center"
    >
      <h2 className="text-lg font-semibold">You're out of practice chips</h2>
      <p className="text-[14px] text-muted">
        Rebuy for free and keep playing. Practice chips never touch your balance.
      </p>
      <div className="grid grid-cols-2 gap-2">
        <Button variant="ghost" loading={ending} onClick={onEnd}>
          End practice
        </Button>
        <Button loading={busy} onClick={onRebuy}>
          {amount === undefined ? 'Rebuy' : `Rebuy ${formatChips(amount)}`}
        </Button>
      </div>
    </section>
  );
}
