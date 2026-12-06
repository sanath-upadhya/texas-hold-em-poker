"""The Python engine plays every fixture table exactly like engine/TableEngine.java: same events
for every command, and the same commands refused (leaving the table unchanged)."""

import copy

from holdem.engine import IllegalAction, TableConfig, TableEngine

from .conftest import read_lines

TABLES = read_lines("engine.jsonl")


def _config(c: dict) -> TableConfig:
    return TableConfig(c["smallBlind"], c["bigBlind"], c["ante"], c["maxSeats"])


def _state(engine: TableEngine):
    return copy.deepcopy(
        (engine.seats, engine.hand, engine.button_seat, engine.hand_number, engine.chips_on_table, engine._showable)
    )


def test_fixtures_cover_the_interesting_rules():
    kinds = {e["type"] for t in TABLES for s in t["steps"] for e in s.get("events", [])}
    assert {"UncalledBetReturned", "HandMucked", "HandShown", "CardsShown", "PotAwarded"} <= kinds
    side_pots = sum(
        1
        for t in TABLES
        for s in t["steps"]
        for e in s.get("events", [])
        if e["type"] == "PotAwarded" and e["potIndex"] > 0
    )
    refused = sum(1 for t in TABLES for s in t["steps"] if s.get("refused"))
    assert side_pots > 50 and refused > 100


def test_every_table_matches_java():
    for table in TABLES:
        engine = TableEngine(_config(table["config"]))
        for i, step in enumerate(table["steps"]):
            where = f"table {table['table']} step {i} {step['command']}"
            if step.get("refused"):
                before = _state(engine)
                try:
                    engine.apply(step["command"])
                except IllegalAction:
                    pass
                else:
                    raise AssertionError(f"{where}: Java refused it, Python allowed it")
                assert _state(engine) == before, f"{where}: refused command changed the table"
            else:
                try:
                    got = engine.apply(step["command"])
                except IllegalAction as e:
                    raise AssertionError(f"{where}: Python refused it ({e})") from e
                for j, (want, have) in enumerate(zip(step["events"], got, strict=False)):
                    assert have == want, f"{where} event {j}"
                assert len(got) == len(step["events"]), f"{where}: event count"
