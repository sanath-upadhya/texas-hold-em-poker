"""The backend's Hard bots as opponents in training, so the model learns against exactly the bots
its acceptance match plays.

The bots run in Java (backend test class com.poker.holdem.table.bots.HardBotServer), one process
per training worker, talking JSON lines over a pipe. HardBots.decide() sends a batch of decisions
and reads back one move each. The command that starts the server comes from --hard-bot or the
HOLDEM_HARD_BOT environment variable (see README).
"""

from __future__ import annotations

import json
import shlex
import subprocess

from .features import Observation

# The Hard bots' styles in the acceptance match: 50 heads-up, these at six-handed tables.
STYLES = (20, 35, 50, 65, 80)


def request(bot_id: int, style: int, o: Observation) -> dict:
    """A decision as HardBotServer reads it: the seat's TableView and LegalActions."""
    return {
        "id": bot_id,
        "style": style,
        "view": {
            "hand": 1,
            "button": o.button,
            "street": o.street,
            "board": [c.code for c in o.board],
            "pot": o.pot,
            "currentBet": o.current_bet,
            "seats": [
                {
                    "seat": s.seat,
                    "stack": s.stack,
                    "streetBet": s.street_bet,
                    "status": s.status,
                    "hole": [c.code for c in o.hole] if s.seat == o.seat else [],
                }
                for s in o.seats
            ],
        },
        "legal": {
            "seat": o.seat,
            "canCheck": o.can_check,
            "callAmount": o.call_amount,
            "canRaise": o.can_raise,
            "minRaiseTo": o.min_raise_to,
            "maxRaiseTo": o.max_raise_to,
        },
    }


class HardBots:
    """A running HardBotServer. Each bot_id is one bot for one hand: give every seat of every hand
    its own id."""

    def __init__(self, command: str, seed: int = 1) -> None:
        self.command = command
        self._proc = subprocess.Popen(
            [*shlex.split(command), str(seed)],
            stdin=subprocess.PIPE,
            stdout=subprocess.PIPE,
            text=True,
            bufsize=1 << 16,
        )

    def decide(self, requests: list[tuple[int, int, Observation]]) -> list[tuple[str, int]]:
        """The move (FOLD | CHECK | CALL | BET | RAISE | ALL_IN, raise-to amount) for each
        (bot_id, style, observation)."""
        if not requests:
            return []
        proc = self._proc
        assert proc.stdin is not None and proc.stdout is not None
        lines = [json.dumps(request(i, s, o), separators=(",", ":")) for i, s, o in requests]
        proc.stdin.write("\n".join(lines) + "\n\n")
        proc.stdin.flush()
        moves = []
        for _ in requests:
            line = proc.stdout.readline()
            if not line:
                raise RuntimeError(f"The Hard bot server stopped (exit code {proc.poll()}): {self.command}")
            m = json.loads(line)
            moves.append((m["action"], int(m["amount"])))
        return moves

    def close(self) -> None:
        if self._proc.poll() is None:
            assert self._proc.stdin is not None
            self._proc.stdin.close()
            try:
                self._proc.wait(timeout=10)
            except subprocess.TimeoutExpired:
                self._proc.kill()

    def __enter__(self) -> HardBots:
        return self

    def __exit__(self, *exc) -> None:
        self.close()
