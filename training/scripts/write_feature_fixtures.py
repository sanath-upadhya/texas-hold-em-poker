"""Writes the fixtures that keep the backend in step with the training code:

- fixtures/features.jsonl: hands with every decision's features (see holdem.feature_fixtures)
- fixtures/tiny-model.onnx + tiny-model.json: a tiny untrained model and what it answers for the
  first decisions in features.jsonl, so the backend can check it runs models the same way

python -m scripts.write_feature_fixtures
"""

import json

import numpy as np
import onnxruntime as ort
import torch

from holdem.feature_fixtures import PATH, generate, lines
from holdem.model import PolicyNet
from holdem.onnx_export import export

TINY_MODEL = PATH.with_name("tiny-model.onnx")
TINY_ANSWERS = PATH.with_name("tiny-model.json")
TINY_ROWS = 40


def main() -> None:
    hands = generate()
    PATH.write_text(lines(hands), encoding="utf-8")
    print(f"Wrote {len(hands)} hands, {sum(len(h['decisions']) for h in hands)} decisions to {PATH}")

    torch.manual_seed(0)
    export(PolicyNet(hidden=8), TINY_MODEL)
    rows = [d["features"] for h in hands for d in h["decisions"]][:TINY_ROWS]
    session = ort.InferenceSession(str(TINY_MODEL), providers=["CPUExecutionProvider"])
    logits, value = session.run(["logits", "value"], {"features": np.array(rows, dtype=np.float32)})
    answers = {"decisions": TINY_ROWS, "logits": logits.tolist(), "value": value.tolist()}
    TINY_ANSWERS.write_text(json.dumps(answers) + "\n", encoding="utf-8")
    print(f"Wrote {TINY_MODEL.name} and its answers for the first {TINY_ROWS} decisions")


if __name__ == "__main__":
    main()
