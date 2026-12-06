"""The bots' model: a small network that reads a decision's features (holdem.features) and
gives a score for each action plus a guess of how many big blinds the hand is worth from here.

It plays by turning the scores of the legal actions into chances and picking one at random, so
it mixes its play the way a good player does (sometimes bluffing, sometimes slow-playing).
"""

from __future__ import annotations

import random

import torch
from torch import nn

from .features import ACTIONS, FEATURES, Observation, features, legal_mask

HIDDEN = 256
# The value output is in units of this many big blinds, which keeps it near -1..1 for training.
VALUE_SCALE = 20.0


class PolicyNet(nn.Module):
    def __init__(self, hidden: int = HIDDEN) -> None:
        super().__init__()
        self.hidden = hidden
        self.body = nn.Sequential(
            nn.Linear(FEATURES, hidden),
            nn.ReLU(),
            nn.Linear(hidden, hidden),
            nn.ReLU(),
        )
        self.policy = nn.Linear(hidden, len(ACTIONS))
        self.value = nn.Linear(hidden, 1)

    def forward(self, x: torch.Tensor) -> tuple[torch.Tensor, torch.Tensor]:
        """Action scores (logits) and the value (in VALUE_SCALE big blinds), for a batch of feature rows."""
        h = self.body(x)
        return self.policy(h), self.value(h).squeeze(-1)


def masked_logits(logits: torch.Tensor, mask: torch.Tensor) -> torch.Tensor:
    """Illegal actions get a score so low they're never picked."""
    return logits.masked_fill(~mask, -1e9)


def batch(observations: list[Observation]) -> tuple[torch.Tensor, torch.Tensor]:
    x = torch.tensor([features(o) for o in observations], dtype=torch.float32)
    m = torch.tensor([legal_mask(o) for o in observations], dtype=torch.bool)
    return x, m


@torch.no_grad()
def choose(net: PolicyNet, observations: list[Observation], rng: random.Random) -> list[tuple[int, float, float]]:
    """Picks an action for each observation: (action, its log-probability, the value guess)."""
    if not observations:
        return []
    x, m = batch(observations)
    logits, value = net(x)
    probs = torch.softmax(masked_logits(logits, m), dim=-1)
    logp = torch.log(probs.clamp_min(1e-12))
    out = []
    for i in range(len(observations)):
        row = probs[i].tolist()
        r = rng.random()
        acc = 0.0
        a = len(row) - 1
        for j, p in enumerate(row):
            acc += p
            if r < acc and m[i, j]:
                a = j
                break
        while not m[i, a]:  # rounding at the very end of the row
            a -= 1
        out.append((a, float(logp[i, a]), float(value[i])))
    return out


def save(net: PolicyNet, path, **extra) -> None:
    torch.save({"hidden": net.hidden, "state": net.state_dict(), **extra}, path)


def load(path) -> tuple[PolicyNet, dict]:
    data = torch.load(path, map_location="cpu", weights_only=False)
    net = PolicyNet(data.get("hidden", HIDDEN))
    net.load_state_dict(data["state"])
    return net, data
