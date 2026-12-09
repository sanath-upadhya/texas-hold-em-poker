"""Training the model in two stages.

1. Head start: copy the moves in recorded hands (imitation), so the model starts out playing
   roughly like the bots and people it learned from instead of at random.
2. Self-play: play millions of hands against itself, earlier versions of itself and (with
   Config.hard_bot) the backend's real Hard bots, and nudge the model towards the moves that won
   chips (PPO, a standard way to do this safely in small steps). With the Hard bots, every
   eval_every rounds it also plays them heads-up and six-handed, and the version that did best
   is the one train() returns.

Progress is saved to a checkpoint after every round, so a run that stops (a 6-hour limit, a
cancelled job) carries on where it left off with --resume.
"""

from __future__ import annotations

import copy
import json
import multiprocessing as mp
import random
import time
from dataclasses import asdict, dataclass, field
from pathlib import Path

import numpy as np
import torch
import torch.nn.functional as F

from .features import ACTIONS, FEATURE_VERSION, FEATURES, action_for, features, legal_mask
from .hard_bots import STYLES, HardBots
from .model import VALUE_SCALE, PolicyNet, masked_logits
from .records import Replay
from .selfplay import BIG_BLIND, TABLE_SIZES, duplicate_deals, play, training_deals

# How much each kind of player's moves count when copying recorded hands.
IMITATION_WEIGHTS = {"HARD": 1.0, "MEDIUM": 0.5, "EASY": 0.2, None: 1.0}  # None = a person


@dataclass
class Config:
    hours: float = 5.0  # stop starting new rounds after this long
    hands_per_round: int = 20_000
    workers: int = 4
    tables: int = 64
    lr: float = 3e-4
    ppo_epochs: int = 4
    minibatch: int = 4096
    clip: float = 0.2
    entropy: float = 0.01
    value_weight: float = 0.5
    imitation_epochs: int = 8
    pool_size: int = 8  # earlier versions kept as opponents
    snapshot_every: int = 10  # rounds
    eval_every: int = 10  # rounds
    eval_deals: int = 2_000
    seed: int = 1
    max_rounds: int | None = None  # for tests
    # The command that starts the backend's HardBotServer; None = no Hard bots (self-play only).
    hard_bot: str | None = None
    hard_share: float = 0.5  # of the opponent seats, when hard_bot is set
    hard_table_sizes: tuple[int, ...] = (2, 2, 2, 2, 3, 4, 5, 6, 6, 6)  # 40% heads-up, like the exam's half
    eval_six_deals: int = 300  # six-handed deals (each played 6 times) per check against Hard
    confirm_scale: int = 10  # a version that beats the best is checked again on this many times the deals


@dataclass
class State:
    rounds: int = 0
    hands: int = 0
    seconds: float = 0.0
    history: list[dict] = field(default_factory=list)
    best: dict | None = None  # which round train() kept, and its results against Hard


# ----------------------------------------------------------------------------------------------
# Head start: imitation
# ----------------------------------------------------------------------------------------------


Tensors = tuple[torch.Tensor, torch.Tensor, torch.Tensor, torch.Tensor, torch.Tensor]


def imitation_data(replays: list[Replay]) -> Tensors:
    """Feature rows, legal masks, the action taken, its weight, and the hand's result in big blinds
    for every recorded decision."""
    xs, ms, ys, ws, rs = [], [], [], [], []
    for r in replays:
        for d in r.decisions:
            o = d.observation
            info = d.player
            weight = IMITATION_WEIGHTS.get(None if info.human else info.difficulty, 0.5)
            xs.append(features(o))
            ms.append(legal_mask(o))
            ys.append(action_for(o, d.action, d.raise_to))
            ws.append(weight)
            rs.append((info.ending_stack - info.starting_stack) / r.hand.big_blind / VALUE_SCALE)
    return (
        torch.tensor(xs, dtype=torch.float32).reshape(-1, FEATURES),
        torch.tensor(ms, dtype=torch.bool).reshape(-1, len(ACTIONS)),
        torch.tensor(ys, dtype=torch.long),
        torch.tensor(ws, dtype=torch.float32),
        torch.tensor(rs, dtype=torch.float32),
    )


def imitate(net: PolicyNet, replays: list[Replay], epochs: int, lr: float, seed: int, log=print) -> dict:
    """Teaches the net to make the recorded moves. Returns how often it now picks the same move."""
    x, m, y, w, r = imitation_data(replays)
    if len(y) == 0:
        return {"decisions": 0}
    g = torch.Generator().manual_seed(seed)
    opt = torch.optim.Adam(net.parameters(), lr=lr)
    for epoch in range(epochs):
        order = torch.randperm(len(y), generator=g)
        total = 0.0
        for i in range(0, len(y), 1024):
            idx = order[i : i + 1024]
            logits, value = net(x[idx])
            ce = F.cross_entropy(masked_logits(logits, m[idx]), y[idx], reduction="none")
            loss = (ce * w[idx]).sum() / w[idx].sum() + 0.1 * F.smooth_l1_loss(value, r[idx])
            opt.zero_grad()
            loss.backward()
            opt.step()
            total += loss.item() * len(idx)
        log(f"  head start epoch {epoch + 1}/{epochs}: loss {total / len(y):.3f}")
    with torch.no_grad():
        logits, _ = net(x)
        agree = (masked_logits(logits, m).argmax(-1) == y).float().mean().item()
    return {"decisions": len(y), "agreement": round(agree, 3)}


# ----------------------------------------------------------------------------------------------
# Self-play
# ----------------------------------------------------------------------------------------------


def _rollout(args) -> dict:
    """One worker's share of a round (runs in a separate process)."""
    states, hands, tables, seed, cfg = args
    torch.set_num_threads(1)
    nets = []
    for s in states:
        n = PolicyNet(s["hidden"])
        n.load_state_dict(s["state"])
        n.eval()
        nets.append(n)
    rng = random.Random(seed)
    if cfg.hard_bot:
        brains = [*nets, _hard_bots(cfg.hard_bot, seed)]
        deals = training_deals(
            hands, len(nets) - 1, rng, hard=len(nets), hard_share=cfg.hard_share, sizes=cfg.hard_table_sizes
        )
    else:
        brains, deals = nets, training_deals(hands, len(nets) - 1, rng, sizes=TABLE_SIZES)
    result = play(brains, deals, rng, record=0, tables=tables)
    steps = result.steps
    return {
        "x": np.array([s.features for s in steps], dtype=np.float32).reshape(-1, FEATURES),
        "m": np.array([s.mask for s in steps], dtype=bool).reshape(-1, len(ACTIONS)),
        "a": np.array([s.action for s in steps], dtype=np.int64),
        "logp": np.array([s.logp for s in steps], dtype=np.float32),
        "v": np.array([s.value for s in steps], dtype=np.float32),
        "ret": np.array([s.ret for s in steps], dtype=np.float32),
        "won": result.won[0],
        "hands": result.hands[0],
    }


_HARD: HardBots | None = None


def _hard_bots(command: str, seed: int) -> HardBots:
    """This process's Hard bot server, started on first use and kept for later rounds."""
    global _HARD
    if _HARD is None or _HARD.command != command:
        _HARD = HardBots(command, seed)
    return _HARD


def _merge(parts: list[dict]) -> dict:
    out = {k: np.concatenate([p[k] for p in parts]) for k in ("x", "m", "a", "logp", "v", "ret")}
    out["won"] = sum(p["won"] for p in parts)
    out["hands"] = sum(p["hands"] for p in parts)
    return out


def ppo_update(net: PolicyNet, opt: torch.optim.Optimizer, data: dict, cfg: Config, g: torch.Generator) -> dict:
    x = torch.from_numpy(data["x"])
    m = torch.from_numpy(data["m"])
    a = torch.from_numpy(data["a"])
    old_logp = torch.from_numpy(data["logp"])
    ret = torch.from_numpy(data["ret"]) / VALUE_SCALE
    adv = ret - torch.from_numpy(data["v"])
    adv = (adv - adv.mean()) / (adv.std() + 1e-6)
    n = len(a)
    stats = {"policy_loss": 0.0, "value_loss": 0.0, "entropy": 0.0}
    batches = 0
    for _ in range(cfg.ppo_epochs):
        order = torch.randperm(n, generator=g)
        for i in range(0, n, cfg.minibatch):
            idx = order[i : i + cfg.minibatch]
            logits, value = net(x[idx])
            logp_all = torch.log_softmax(masked_logits(logits, m[idx]), dim=-1)
            logp = logp_all.gather(1, a[idx].unsqueeze(1)).squeeze(1)
            ratio = torch.exp(logp - old_logp[idx])
            surr = torch.min(ratio * adv[idx], ratio.clamp(1 - cfg.clip, 1 + cfg.clip) * adv[idx])
            policy_loss = -surr.mean()
            value_loss = F.smooth_l1_loss(value, ret[idx])
            probs = logp_all.exp()
            entropy = -(probs * logp_all.masked_fill(~m[idx], 0.0)).sum(-1).mean()
            loss = policy_loss + cfg.value_weight * value_loss - cfg.entropy * entropy
            opt.zero_grad()
            loss.backward()
            torch.nn.utils.clip_grad_norm_(net.parameters(), 1.0)
            opt.step()
            stats["policy_loss"] += policy_loss.item()
            stats["value_loss"] += value_loss.item()
            stats["entropy"] += entropy.item()
            batches += 1
    return {k: round(v / max(batches, 1), 4) for k, v in stats.items()}


def evaluate(net: PolicyNet, opponent: PolicyNet, deals: int, seed: int, tables: int = 64) -> float:
    """The net's big blinds per 100 hands heads-up against the opponent, in duplicate hands."""
    rng = random.Random(seed)
    result = play([net, opponent], duplicate_deals(deals, [0, 1], rng), rng, record=None, tables=tables)
    return round(result.bb_per_100(0), 2)


def evaluate_hard(net: PolicyNet, hard: HardBots, cfg: Config, seed: int, scale: int = 1, tables: int = 64) -> dict:
    """The net's big blinds per 100 hands against the Hard bots, as in the acceptance match:
    heads-up against style 50, and six-handed against five of mixed styles. The same seed deals
    the same cards, so versions checked with one seed are compared on the same luck."""
    rng = random.Random(seed)
    hu = play([net, hard], duplicate_deals(cfg.eval_deals * scale, [0, 1], rng, styles=[50, 50]), rng, None, tables)
    six = play(
        [net, hard],
        duplicate_deals(cfg.eval_six_deals * scale, [0, 1, 1, 1, 1, 1], rng, styles=[50, *STYLES]),
        rng,
        None,
        tables,
    )
    return {"hu": round(hu.bb_per_100(0), 2), "six": round(six.bb_per_100(0), 2)}


def _snapshot(net: PolicyNet) -> dict:
    return {"hidden": net.hidden, "state": copy.deepcopy(net.state_dict())}


def train(
    cfg: Config,
    checkpoint: Path,
    replays: list[Replay] | None = None,
    resume: bool = False,
    log=print,
) -> tuple[PolicyNet, State]:
    """Runs the head start (on a fresh start) and then self-play rounds until cfg.hours have passed
    or cfg.max_rounds is reached. Saves to `checkpoint` after every round."""
    torch.manual_seed(cfg.seed)
    net = PolicyNet()
    opt = torch.optim.Adam(net.parameters(), lr=cfg.lr)
    state = State()
    pool: list[dict] = []
    head_start: dict | None = None
    best: dict | None = None  # the version that did best against Hard: snapshot, round, results
    if resume and checkpoint.exists():
        data = torch.load(checkpoint, map_location="cpu", weights_only=False)
        saved_version = data.get("feature_version", 1)
        if saved_version != FEATURE_VERSION:
            raise ValueError(
                f"{checkpoint} was trained on feature version {saved_version}, this code uses "
                f"{FEATURE_VERSION}: start over instead of resuming"
            )
        net = PolicyNet(data["hidden"])
        net.load_state_dict(data["state"])
        opt = torch.optim.Adam(net.parameters(), lr=cfg.lr)
        opt.load_state_dict(data["optimizer"])
        state = State(**data["progress"])
        pool = data["pool"]
        head_start = data["head_start"]
        best = data.get("best")
        log(f"Resuming after {state.rounds} rounds, {state.hands:,} hands")
    else:
        if replays:
            log(f"Head start from {len(replays):,} recorded hands")
            info = imitate(net, replays, cfg.imitation_epochs, 1e-3, cfg.seed, log)
            state.history.append({"head_start": info})
            log(f"  copies the recorded move {info.get('agreement', 0):.0%} of the time")
        head_start = _snapshot(net)
        pool = [head_start]

    g = torch.Generator().manual_seed(cfg.seed + state.rounds)
    started = time.monotonic()
    ctx = mp.get_context("spawn")
    hard = HardBots(cfg.hard_bot, cfg.seed + 7919) if cfg.hard_bot else None
    with ctx.Pool(cfg.workers) if cfg.workers > 1 else _InProcess() as workers:
        while time.monotonic() - started < cfg.hours * 3600:
            if cfg.max_rounds is not None and state.rounds >= cfg.max_rounds:
                break
            t0 = time.monotonic()
            states = [_snapshot(net), *pool]
            share = max(1, cfg.hands_per_round // max(cfg.workers, 1))
            seeds = [cfg.seed * 1_000_003 + state.rounds * 101 + w for w in range(max(cfg.workers, 1))]
            parts = workers.map(_rollout, [(states, share, cfg.tables, s, cfg) for s in seeds])
            data = _merge(parts)
            stats = ppo_update(net, opt, data, cfg, g)
            state.rounds += 1
            state.hands += share * max(cfg.workers, 1)
            state.seconds += time.monotonic() - t0
            entry = {
                "round": state.rounds,
                "hands": state.hands,
                "decisions": len(data["a"]),
                # Per seat the learner played, against the mix of earlier versions (and Hard).
                "bb_per_100_vs_pool": round(data["won"] / BIG_BLIND * 100 / max(data["hands"], 1), 2),
                **stats,
            }
            if state.rounds % cfg.snapshot_every == 0:
                # The head start always stays in, as the steadiest opponent; then the latest few.
                pool = [head_start, *[*pool[1:], _snapshot(net)][-(cfg.pool_size - 1) :]]
            if state.rounds % cfg.eval_every == 0:
                if hard is not None:
                    # Every quick check deals the same cards, so versions meet the same luck.
                    vs = evaluate_hard(net, hard, cfg, cfg.seed)
                    entry["bb_per_100_vs_hard_heads_up"] = vs["hu"]
                    entry["bb_per_100_vs_hard_six_handed"] = vs["six"]
                    # The exam needs both, so the weaker of the two decides. A quick check is still
                    # a small sample: a version that looks better than the best is played again on
                    # confirm_scale times the deals (the same for every candidate) before it's kept.
                    if best is None or min(vs["hu"], vs["six"]) > min(best["hu"], best["six"]):
                        sure = evaluate_hard(net, hard, cfg, cfg.seed + 1, scale=cfg.confirm_scale)
                        entry["confirmed_heads_up"] = sure["hu"]
                        entry["confirmed_six_handed"] = sure["six"]
                        if best is None or min(sure["hu"], sure["six"]) > min(best["hu"], best["six"]):
                            best = {**_snapshot(net), "round": state.rounds, **sure}
                            entry["best_so_far"] = True
                else:
                    opponent = PolicyNet(head_start["hidden"])
                    opponent.load_state_dict(head_start["state"])
                    entry["bb_per_100_vs_head_start"] = evaluate(net, opponent, cfg.eval_deals, cfg.seed + state.rounds)
            state.history.append(entry)
            log(json.dumps(entry))
            _save(checkpoint, net, opt, state, pool, head_start, best)
    if hard is not None:
        hard.close()
    _save(checkpoint, net, opt, state, pool, head_start, best)
    if best is not None:
        log(
            f"Keeping round {best['round']}: {best['hu']} bb/100 heads-up, {best['six']} six-handed vs Hard (confirmed)"
        )
        state.best = {k: best[k] for k in ("round", "hu", "six")}
        kept = PolicyNet(best["hidden"])
        kept.load_state_dict(best["state"])
        return kept, state
    return net, state


def last_net(checkpoint: Path) -> PolicyNet:
    """The version training stopped at (train() returns the kept one)."""
    data = torch.load(checkpoint, map_location="cpu", weights_only=False)
    net = PolicyNet(data["hidden"])
    net.load_state_dict(data["state"])
    return net


def checkpoint_feature_version(path: Path) -> int:
    """The feature version a checkpoint was trained on (checkpoints from before it was saved
    are version 1)."""
    data = torch.load(path, map_location="cpu", weights_only=False)
    return data.get("feature_version", 1)


def _save(path: Path, net, opt, state: State, pool, head_start, best=None) -> None:
    path.parent.mkdir(parents=True, exist_ok=True)
    tmp = path.with_suffix(".tmp")
    torch.save(
        {
            "hidden": net.hidden,
            "state": net.state_dict(),
            "optimizer": opt.state_dict(),
            "progress": asdict(state),
            "pool": pool,
            "head_start": head_start,
            "best": best,
            "feature_version": FEATURE_VERSION,
        },
        tmp,
    )
    tmp.replace(path)


class _InProcess:
    """A stand-in for a process pool when there's one worker (tests, debugging)."""

    def __enter__(self):
        return self

    def __exit__(self, *exc) -> None:
        return None

    def map(self, fn, items):
        return [fn(i) for i in items]
