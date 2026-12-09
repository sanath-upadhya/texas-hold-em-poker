"""Small, quick runs of everything training does (the real runs take hours on GitHub Actions)."""

import json
import random
from pathlib import Path

import pytest

torch = pytest.importorskip("torch")
ort = pytest.importorskip("onnxruntime")

import numpy as np  # noqa: E402
import onnx  # noqa: E402

from holdem.feature_fixtures import PATH  # noqa: E402
from holdem.features import FEATURE_VERSION, FEATURES  # noqa: E402
from holdem.model import PolicyNet, choose  # noqa: E402
from holdem.onnx_export import check, export  # noqa: E402
from holdem.records import read, replay_all  # noqa: E402
from holdem.selfplay import duplicate_deals, play, training_deals  # noqa: E402
from holdem.train import Config, checkpoint_feature_version, imitate, imitation_data, train  # noqa: E402
from tests.test_records import SAMPLE  # noqa: E402


@pytest.fixture(scope="module")
def replays():
    rs, _ = replay_all(read(SAMPLE))
    return rs


def test_self_play_keeps_chips_and_picks_only_legal_moves():
    rng = random.Random(1)
    nets = [PolicyNet(16), PolicyNet(16), PolicyNet(16)]
    # The engine refuses illegal moves, so finishing every hand is the check.
    result = play(nets, training_deals(300, 2, rng), rng, record=0, tables=16)
    assert sum(result.won) == 0
    assert sum(result.hands) >= 300 * 2
    assert result.steps and all(s.mask[s.action] for s in result.steps)


def test_duplicate_hands_cancel_out_the_cards():
    rng = random.Random(2)
    net = PolicyNet(16)
    torch.manual_seed(0)
    result = play([net, net], duplicate_deals(50, [0, 1], rng), rng, record=None, tables=8)
    assert result.hands == [100, 100]
    assert result.won[0] + result.won[1] == 0


def test_choose_never_picks_an_illegal_action():
    rng = random.Random(3)
    replays, _ = replay_all(read(SAMPLE))
    observations = [d.observation for r in replays for d in r.decisions]
    from holdem.features import legal_mask

    for _ in range(5):
        for o, (a, logp, _) in zip(observations, choose(PolicyNet(16), observations, rng), strict=True):
            assert legal_mask(o)[a]
            assert logp <= 0


def test_the_head_start_learns_to_copy_recorded_moves(replays):
    torch.manual_seed(0)
    net = PolicyNet(64)
    x, m, y, w, r = imitation_data(replays)
    assert x.shape == (len(y), FEATURES)
    before = (net(x)[0].masked_fill(~m, -1e9).argmax(-1) == y).float().mean().item()
    after = imitate(net, replays, epochs=30, lr=3e-3, seed=0, log=lambda *_: None)["agreement"]
    assert after > before
    assert after > 0.6


def test_training_saves_progress_and_resumes(tmp_path: Path, replays):
    cfg = Config(
        hours=1,
        hands_per_round=200,
        workers=1,
        tables=16,
        imitation_epochs=1,
        snapshot_every=1,
        eval_every=2,
        eval_deals=20,
        minibatch=256,
        max_rounds=2,
    )
    checkpoint = tmp_path / "checkpoint.pt"
    _, state = train(cfg, checkpoint, replays, log=lambda *_: None)
    assert state.rounds == 2 and state.hands == 400
    assert checkpoint.exists()
    assert "head_start" in state.history[0]
    assert "bb_per_100_vs_head_start" in state.history[-1]

    cfg.max_rounds = 3
    _, resumed = train(cfg, checkpoint, None, resume=True, log=lambda *_: None)
    assert resumed.rounds == 3 and resumed.hands == 600
    assert len(resumed.history) == len(state.history) + 1
    saved = torch.load(checkpoint, weights_only=False)
    assert len(saved["pool"]) >= 2 and saved["pool"][0] is not None
    assert checkpoint_feature_version(checkpoint) == FEATURE_VERSION

    # A checkpoint from before the features changed can't be resumed: say so plainly.
    saved["feature_version"] = FEATURE_VERSION - 1
    torch.save(saved, checkpoint)
    assert checkpoint_feature_version(checkpoint) == FEATURE_VERSION - 1
    with pytest.raises(ValueError, match="start over"):
        train(cfg, checkpoint, None, resume=True, log=lambda *_: None)
    del saved["feature_version"]
    torch.save(saved, checkpoint)
    assert checkpoint_feature_version(checkpoint) == 1


def test_onnx_export_answers_like_pytorch(tmp_path: Path):
    torch.manual_seed(0)
    net = PolicyNet(32)
    path = tmp_path / "model.onnx"
    export(net, path, {"rounds": "7"})
    assert check(net, path) < 1e-5
    meta = {p.key: p.value for p in onnx.load(str(path)).metadata_props}
    assert meta["feature_version"] == str(FEATURE_VERSION)
    assert meta["rounds"] == "7"
    assert len(meta["features"].split(",")) == FEATURES


def test_the_tiny_model_fixture_matches_its_answers():
    answers = json.loads(PATH.with_name("tiny-model.json").read_text(encoding="utf-8"))
    rows = []
    for line in PATH.read_text(encoding="utf-8").splitlines():
        rows.extend(d["features"] for d in json.loads(line)["decisions"])
        if len(rows) >= answers["decisions"]:
            break
    rows = rows[: answers["decisions"]]
    session = ort.InferenceSession(str(PATH.with_name("tiny-model.onnx")), providers=["CPUExecutionProvider"])
    (logits,) = session.run(["logits"], {"features": np.array(rows, dtype=np.float32)})
    assert np.abs(logits - np.array(answers["logits"])).max() < 1e-5
