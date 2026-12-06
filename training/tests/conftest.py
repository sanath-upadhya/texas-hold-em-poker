import json
from pathlib import Path

FIXTURES = Path(__file__).resolve().parent.parent / "fixtures"


def read_lines(name: str) -> list[dict]:
    with open(FIXTURES / name, encoding="utf-8") as f:
        return [json.loads(line) for line in f if line.strip()]
