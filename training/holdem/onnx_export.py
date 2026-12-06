"""Saving the model as ONNX, the file the backend loads (with ONNX Runtime for Java).

Input "features": float32 [batch, FEATURES] (holdem.features). Outputs "logits": float32
[batch, 7], one per ACTIONS (the backend masks illegal ones), and "value": float32 [batch].
The file's metadata says which feature version it reads, so the backend can refuse a model
built for other features.
"""

from __future__ import annotations

from pathlib import Path

import numpy as np
import onnx
import torch

from .features import ACTIONS, FEATURE_NAMES, FEATURE_VERSION, FEATURES
from .model import PolicyNet

OPSET = 18


def export(net: PolicyNet, path: Path, extra: dict[str, str] | None = None) -> None:
    net.eval()
    program = torch.onnx.export(
        net,
        (torch.zeros(2, FEATURES),),
        input_names=["features"],
        output_names=["logits", "value"],
        dynamic_shapes=({0: torch.export.Dim("batch")},),
        opset_version=OPSET,
        dynamo=True,
        verbose=False,
    )
    model = program.model_proto
    meta = {
        "feature_version": str(FEATURE_VERSION),
        "features": ",".join(FEATURE_NAMES),
        "actions": ",".join(ACTIONS),
        **(extra or {}),
    }
    for k, v in meta.items():
        p = model.metadata_props.add()
        p.key, p.value = k, v
    onnx.checker.check_model(model)
    path.parent.mkdir(parents=True, exist_ok=True)
    onnx.save(model, str(path))


def check(net: PolicyNet, path: Path, rows: int = 256, seed: int = 0) -> float:
    """Runs the saved file with ONNX Runtime on random inputs and returns the largest difference
    from the PyTorch model (should be ~1e-6)."""
    import onnxruntime as ort

    x = np.random.default_rng(seed).random((rows, FEATURES), dtype=np.float32)
    session = ort.InferenceSession(str(path), providers=["CPUExecutionProvider"])
    logits, value = session.run(["logits", "value"], {"features": x})
    with torch.no_grad():
        want_logits, want_value = net(torch.from_numpy(x))
    return float(max(np.abs(logits - want_logits.numpy()).max(), np.abs(value - want_value.numpy()).max()))
