#!/usr/bin/env python3
"""RLS / append-only ledger smoke test for the VelenjakWarehouse Supabase backend.

Uses only the Python standard library (urllib) and reads ``.env.local``.

Checks
------
1. Manager login can read ``v_reorder_summary`` with exactly 10 rows:
   2 CRITICAL, 3 LOW, 5 HEALTHY.
2. Supervisor login can insert one ``shift_dispatches`` row
   (shift_label = 'تست دود') and one linked WITHDRAWAL ``stock_movements`` row
   (delta_base = -1, note = 'rls_smoke_test') with client-generated UUIDs.
3. Supervisor login cannot INSERT a RESTOCK movement, UPDATE or DELETE
   ``stock_movements`` (RLS denies or 0 rows are affected).

Exit codes: 0 all checks passed, 1 assertion failure, 2 configuration/transport
failure.
"""

from __future__ import annotations

import argparse
import json
import os
import sys
import uuid
from dataclasses import dataclass
from datetime import datetime, timezone
from pathlib import Path
from typing import Any, Callable, Iterable
from urllib import error, parse, request

DEFAULT_ENV = Path(__file__).resolve().parent.parent / ".env.local"
SHIFT_LABEL = "تست دود"
SMOKE_NOTE = "rls_smoke_test"
TIMEOUT_SECONDS = 30

STATUS_VALUES = ("CRITICAL", "LOW", "HEALTHY")
REQUIRED_KEYS = (
    "SUPABASE_URL",
    "SUPABASE_ANON_KEY",
    "DEMO_MANAGER_EMAIL",
    "DEMO_MANAGER_PASSWORD",
    "DEMO_SUPERVISOR_EMAIL",
    "DEMO_SUPERVISOR_PASSWORD",
)
PLACEHOLDER_HOSTS = ("your-project-ref", "your-project", "example.com")


# --------------------------------------------------------------------------- #
# Configuration
# --------------------------------------------------------------------------- #


class ConfigError(RuntimeError):
    pass


class SetupError(RuntimeError):
    pass


@dataclass(frozen=True)
class Config:
    base_url: str
    anon_key: str
    manager_email: str
    manager_password: str
    supervisor_email: str
    supervisor_password: str


def load_env_file(path: Path) -> dict[str, str]:
    values: dict[str, str] = {}
    if path.is_file():
        for raw_line in path.read_text(encoding="utf-8").splitlines():
            line = raw_line.strip()
            if not line or line.startswith("#") or "=" not in line:
                continue
            key, value = line.split("=", 1)
            value = value.strip()
            if len(value) >= 2 and value[0] == value[-1] and value[0] in "\"'":
                value = value[1:-1]
            values[key.strip()] = value
    # Process environment overrides the file (handy for CI).
    for key in REQUIRED_KEYS:
        if os.environ.get(key):
            values[key] = os.environ[key]
    return values


def read_config(env_path: Path) -> Config:
    env = load_env_file(env_path)
    missing = [key for key in REQUIRED_KEYS if not env.get(key)]
    if missing:
        raise ConfigError(
            "Missing required keys in {}: {}".format(env_path, ", ".join(missing))
        )

    base_url = env["SUPABASE_URL"].strip().rstrip("/")
    parsed = parse.urlparse(base_url)
    if parsed.scheme not in ("http", "https") or not parsed.hostname:
        raise ConfigError(
            "SUPABASE_URL must be an absolute http(s) URL, got: {!r}".format(base_url)
        )
    if any(token in parsed.hostname for token in PLACEHOLDER_HOSTS):
        raise ConfigError(
            "SUPABASE_URL still points at the template placeholder {!r}.\n"
            "Set SUPABASE_URL in {} to your real project URL, e.g.\n"
            "  SUPABASE_URL=https://<project-ref>.supabase.co".format(
                base_url, env_path
            )
        )

    anon_key = env["SUPABASE_ANON_KEY"].strip()
    if len(anon_key) < 20:
        raise ConfigError("SUPABASE_ANON_KEY looks truncated or invalid.")

    return Config(
        base_url=base_url,
        anon_key=anon_key,
        manager_email=env["DEMO_MANAGER_EMAIL"].strip(),
        manager_password=env["DEMO_MANAGER_PASSWORD"],
        supervisor_email=env["DEMO_SUPERVISOR_EMAIL"].strip(),
        supervisor_password=env["DEMO_SUPERVISOR_PASSWORD"],
    )


# --------------------------------------------------------------------------- #
# HTTP helpers
# --------------------------------------------------------------------------- #


@dataclass
class Response:
    status: int
    body: bytes
    headers: dict[str, str]

    def json(self) -> Any:
        if not self.body:
            return None
        try:
            return json.loads(self.body.decode("utf-8"))
        except (UnicodeDecodeError, json.JSONDecodeError):
            return None

    def list(self) -> list[dict[str, Any]]:
        payload = self.json()
        return payload if isinstance(payload, list) else []


def http_request(
    method: str,
    url: str,
    headers: dict[str, str] | None = None,
    payload: bytes | None = None,
    timeout: int = TIMEOUT_SECONDS,
) -> Response:
    req = request.Request(url, data=payload, headers=headers or {}, method=method)
    try:
        with request.urlopen(req, timeout=timeout) as resp:
            return Response(
                status=resp.status,
                body=resp.read(),
                headers={k.lower(): v for k, v in resp.headers.items()},
            )
    except error.HTTPError as exc:
        return Response(
            status=exc.code,
            body=exc.read(),
            headers={k.lower(): v for k, v in exc.headers.items()},
        )
    except error.URLError as exc:
        raise SetupError(
            "Cannot reach {}: {}".format(url, getattr(exc, "reason", exc))
        ) from exc
    except TimeoutError as exc:
        raise SetupError("Timed out talking to {}".format(url)) from exc


def describe_error(response: Response) -> str:
    payload = response.json()
    if isinstance(payload, dict):
        code = payload.get("code")
        message = payload.get("message") or payload.get("error_description") or payload.get("msg")
        parts = [str(part) for part in (code, message) if part]
        if parts:
            return "{} ({})".format(" ".join(parts), response.status)
    text = response.body.decode("utf-8", "replace").strip()
    return "HTTP {}: {}".format(response.status, text[:200] or "<empty body>")


@dataclass
class Session:
    access_token: str
    user_id: str | None
    email: str | None


def sign_in(cfg: Config, email: str, password: str) -> Session:
    url = "{}/auth/v1/token?grant_type=password".format(cfg.base_url)
    response = http_request(
        "POST",
        url,
        headers={
            "apikey": cfg.anon_key,
            "Content-Type": "application/json",
            "Accept": "application/json",
        },
        payload=json.dumps({"email": email, "password": password}).encode("utf-8"),
    )
    if response.status != 200:
        raise SetupError("login failed for {}: {}".format(email, describe_error(response)))
    payload = response.json() or {}
    token = payload.get("access_token")
    if not token:
        raise SetupError("login response for {} has no access_token".format(email))
    user = payload.get("user") or {}
    return Session(token, user.get("id"), user.get("email"))


class RestClient:
    def __init__(self, cfg: Config, session: Session):
        self._cfg = cfg
        self._session = session

    def request(
        self,
        method: str,
        path: str,
        *,
        payload: Any = None,
        prefer: str | None = None,
        query: dict[str, str] | None = None,
        authenticated: bool = True,
    ) -> Response:
        url = "{}/rest/v1/{}".format(self._cfg.base_url, path.lstrip("/"))
        if query:
            url = "{}?{}".format(url, parse.urlencode(query))
        headers = {
            "apikey": self._cfg.anon_key,
            "Accept": "application/json",
            "Content-Type": "application/json",
        }
        if authenticated:
            headers["Authorization"] = "Bearer {}".format(self._session.access_token)
        if prefer:
            headers["Prefer"] = prefer
        body = None if payload is None else json.dumps(payload).encode("utf-8")
        return http_request(method, url, headers=headers, payload=body)

    def get_rows(self, table: str, **kwargs: Any) -> list[dict[str, Any]]:
        response = self.request("GET", table, query={"select": "*"}, **kwargs)
        if response.status != 200:
            raise SetupError("GET {} failed: {}".format(table, describe_error(response)))
        payload = response.json()
        if not isinstance(payload, list):
            raise SetupError("GET {} returned non-list JSON".format(table))
        return payload

    def openapi(self) -> dict[str, Any]:
        response = self.request("GET", "", authenticated=False)
        if response.status != 200:
            return {}
        payload = response.json()
        return payload if isinstance(payload, dict) else {}


# --------------------------------------------------------------------------- #
# Schema introspection (keeps the script tolerant of column naming)
# --------------------------------------------------------------------------- #


class Schema:
    def __init__(self, spec: dict[str, Any]):
        self._schemas = (
            (spec.get("components") or {}).get("schemas")
            or spec.get("definitions")
            or {}
        )

    def table(self, name: str) -> tuple[dict[str, Any], list[str]]:
        entry = self._schemas.get(name) or {}
        return entry.get("properties") or {}, list(entry.get("required") or [])

    def pick(
        self,
        table: str,
        candidates: Iterable[str],
        contains: Iterable[str] = (),
    ) -> str:
        properties, _ = self.table(table)
        candidates = list(candidates)
        for candidate in candidates:
            if candidate in properties:
                return candidate
        needles = [needle.lower() for needle in contains]
        for name in properties:
            lowered = name.lower()
            if any(needle in lowered for needle in needles):
                return name
        return candidates[0]

    def pick_enum(
        self,
        table: str,
        values: Iterable[str],
        candidates: Iterable[str],
    ) -> str:
        wanted = {value.upper() for value in values}
        properties, _ = self.table(table)
        for name, meta in properties.items():
            enum = meta.get("enum") or []
            if wanted.issubset({str(item).upper() for item in enum}):
                return name
        return self.pick(table, candidates, ("type", "kind"))


# --------------------------------------------------------------------------- #
# Reported results
# --------------------------------------------------------------------------- #


@dataclass
class CheckResult:
    assertion: str
    expected: str
    actual: str
    passed: bool


def render_table(results: list[CheckResult]) -> None:
    headers = ("Assertion", "Expected", "Actual", "Result")
    rows = [
        (result.assertion, result.expected, result.actual, "PASS" if result.passed else "FAIL")
        for result in results
    ]
    widths = [len(header) for header in headers]
    for row in rows:
        for index, cell in enumerate(row):
            widths[index] = max(widths[index], len(cell))

    def line(char: str = "-") -> str:
        return "+" + "+".join(char * (width + 2) for width in widths) + "+"

    def format_row(row: Iterable[str]) -> str:
        return "| " + " | ".join(
            cell.ljust(widths[index]) for index, cell in enumerate(row)
        ) + " |"

    print(line())
    print(format_row(headers))
    print(line("="))
    for row in rows:
        print(format_row(row))
    print(line())


# --------------------------------------------------------------------------- #
# Assertions
# --------------------------------------------------------------------------- #


def classify_statuses(rows: list[dict[str, Any]]) -> tuple[dict[str, int], int]:
    counts = {status: 0 for status in STATUS_VALUES}
    unknown = 0
    for row in rows:
        match = None
        # Prefer columns whose name looks like a status/level column.
        def sort_key(item: tuple[str, Any]) -> tuple[int, str]:
            name = item[0].lower()
            preferred = any(
                token in name for token in ("status", "level", "state", "health", "reorder")
            )
            return (0 if preferred else 1, name)

        for name, value in sorted(row.items(), key=sort_key):
            if isinstance(value, str):
                normalized = value.strip().upper()
                if normalized in counts:
                    match = normalized
                    break
        if match is None:
            unknown += 1
        else:
            counts[match] += 1
    return counts, unknown


def count_rows(response: Response) -> int:
    payload = response.json()
    if isinstance(payload, list):
        return len(payload)
    content_range = response.headers.get("content-range", "")
    if "/" in content_range:
        total = content_range.rsplit("/", 1)[-1]
        if total.isdigit():
            return int(total)
    return 0


def insert_movement(
    client: RestClient,
    schema: Schema,
    session: Session,
    *,
    movement_type: str,
    delta_base: int,
    note: str,
    dispatch_id: str | None,
    item_id: str | None,
) -> Response:
    table = "stock_movements"
    properties, required = schema.table(table)
    type_col = schema.pick_enum(table, ("WITHDRAWAL", "RESTOCK"), ("movement_type", "type", "kind"))
    delta_col = schema.pick(table, ("delta_base", "delta", "quantity_delta", "qty_delta"))
    note_col = schema.pick(table, ("note", "notes", "description"))
    dispatch_col = schema.pick(
        table,
        ("dispatch_id", "shift_dispatch_id", "dispatch", "shift_id"),
        ("dispatch",),
    )
    item_col = schema.pick(table, ("item_id", "item", "product_id"), ("item", "product"))
    reported_col = schema.pick(
        table,
        ("reported_by", "reported_by_id", "created_by", "created_by_id", "user_id"),
        ("reported", "created_by", "user"),
    )

    if not item_id:
        raise SetupError(
            "stock_movements insert needs an item_id; no readable item was found"
        )

    body: dict[str, Any] = {
        "id": str(uuid.uuid4()),
        type_col: movement_type,
        delta_col: delta_base,
        note_col: note,
        item_col: item_id,
    }
    if dispatch_id is not None:
        body[dispatch_col] = dispatch_id
    if session.user_id:
        body[reported_col] = session.user_id

    now = datetime.now(timezone.utc).isoformat()
    for column in required:
        if column in body:
            continue
        lowered = column.lower()
        if lowered in ("created_by", "created_by_id", "user_id", "owner_id", "profile_id"):
            if session.user_id:
                body[column] = session.user_id
        elif "at" in lowered or "time" in lowered:
            body[column] = now

    missing = [column for column in required if column not in body]
    if missing and properties:
        raise SetupError(
            "stock_movements insert cannot satisfy required columns: {}".format(
                ", ".join(missing)
            )
        )

    return client.request(
        "POST",
        table,
        payload=body,
        prefer="return=representation",
    )


def main(argv: list[str] | None = None) -> int:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument(
        "--env",
        type=Path,
        default=DEFAULT_ENV,
        help="path to .env.local (default: %(default)s)",
    )
    args = parser.parse_args(argv)

    try:
        sys.stdout.reconfigure(encoding="utf-8")  # type: ignore[attr-defined]
    except Exception:
        pass

    try:
        cfg = read_config(args.env)
    except ConfigError as exc:
        print("CONFIGURATION ERROR\n{}".format(exc), file=sys.stderr)
        return 2

    host = parse.urlparse(cfg.base_url).hostname
    print("Supabase host: {}".format(host))
    print("Env file:      {}".format(args.env))
    print()

    results: list[CheckResult] = []

    def record(assertion: str, expected: str, fn: Callable[[], Any], describe: Callable[[Any], str] | None = None) -> Any:
        try:
            actual = fn()
        except Exception as exc:  # noqa: BLE001 - reported, not raised
            results.append(CheckResult(assertion, expected, "error: {}".format(exc), False))
            return None
        text = describe(actual) if describe else str(actual)
        results.append(CheckResult(assertion, expected, text, True))
        return actual

    def fail(assertion: str, expected: str, reason: str) -> None:
        results.append(CheckResult(assertion, expected, reason, False))

    # ------------------------------------------------------------------ #
    # 1. Manager reads the reorder summary view
    # ------------------------------------------------------------------ #
    manager: Session | None = None
    try:
        manager = sign_in(cfg, cfg.manager_email, cfg.manager_password)
        results.append(CheckResult("Manager auth (password grant)", "200 + token", "token acquired", True))
    except Exception as exc:  # noqa: BLE001
        fail("Manager auth (password grant)", "200 + token", str(exc))

    if manager is None:
        for name in (
            "v_reorder_summary returns 10 rows",
            "CRITICAL count",
            "LOW count",
            "HEALTHY count",
            "No unknown status values",
        ):
            fail(name, "", "blocked by manager login")
    else:
        manager_rest = RestClient(cfg, manager)
        try:
            rows = manager_rest.get_rows("v_reorder_summary")
        except Exception as exc:  # noqa: BLE001
            for name in (
                "v_reorder_summary returns 10 rows",
                "CRITICAL count",
                "LOW count",
                "HEALTHY count",
                "No unknown status values",
            ):
                fail(name, "", str(exc))
        else:
            counts, unknown = classify_statuses(rows)
            results.append(
                CheckResult(
                    "v_reorder_summary returns 10 rows",
                    "10",
                    str(len(rows)),
                    len(rows) == 10,
                )
            )
            results.append(
                CheckResult("CRITICAL count", "2", str(counts["CRITICAL"]), counts["CRITICAL"] == 2)
            )
            results.append(CheckResult("LOW count", "3", str(counts["LOW"]), counts["LOW"] == 3))
            results.append(
                CheckResult("HEALTHY count", "5", str(counts["HEALTHY"]), counts["HEALTHY"] == 5)
            )
            results.append(
                CheckResult(
                    "No unknown status values",
                    "0",
                    str(unknown),
                    unknown == 0,
                )
            )

    # ------------------------------------------------------------------ #
    # 2. Supervisor writes dispatch + linked withdrawal
    # ------------------------------------------------------------------ #
    supervisor: Session | None = None
    try:
        supervisor = sign_in(cfg, cfg.supervisor_email, cfg.supervisor_password)
        results.append(
            CheckResult("Supervisor auth (password grant)", "200 + token", "token acquired", True)
        )
    except Exception as exc:  # noqa: BLE001
        fail("Supervisor auth (password grant)", "200 + token", str(exc))

    dispatch_id = str(uuid.uuid4())
    movement_id: str | None = None
    supervisor_rest: RestClient | None = None
    schema = Schema({})

    if supervisor is None:
        for name in (
            "Insert shift_dispatches row",
            "Insert linked WITHDRAWAL movement",
            "RESTOCK insert denied",
            "UPDATE stock_movements denied",
            "DELETE stock_movements denied",
        ):
            fail(name, "", "blocked by supervisor login")
    else:
        supervisor_rest = RestClient(cfg, supervisor)
        schema = Schema(supervisor_rest.openapi())

        item_id: str | None = None
        item_response = supervisor_rest.request(
            "GET", "items", query={"select": "id", "limit": "1"}
        )
        if item_response.status == 200:
            item_rows = item_response.list()
            if item_rows:
                item_id = item_rows[0].get("id")

        def insert_dispatch() -> Response:
            response = supervisor_rest.request(
                "POST",
                "shift_dispatches",
                payload={
                    "id": dispatch_id,
                    "shift_label": SHIFT_LABEL,
                    "submitted_by": supervisor.user_id,
                },
                prefer="return=representation",
            )
            if response.status not in (200, 201) or count_rows(response) < 1:
                raise SetupError("insert failed: {}".format(describe_error(response)))
            return response

        inserted_dispatch = record(
            "Insert shift_dispatches row",
            "1 row (shift_label=تست دود)",
            insert_dispatch,
            lambda _: "1 row",
        )

        def insert_withdrawal() -> Response:
            response = insert_movement(
                supervisor_rest,
                schema,
                supervisor,
                movement_type="WITHDRAWAL",
                delta_base=-1,
                note=SMOKE_NOTE,
                dispatch_id=dispatch_id,
                item_id=item_id,
            )
            if response.status not in (200, 201):
                raise SetupError("insert failed: {}".format(describe_error(response)))
            rows = response.list()
            if len(rows) < 1:
                raise SetupError("insert affected 0 rows")
            created = rows[0]
            nonlocal movement_id
            movement_id = created.get("id")
            expected_note = SMOKE_NOTE
            actual_note = next(
                (value for value in created.values() if value == expected_note),
                None,
            )
            if actual_note is None:
                raise SetupError("inserted row does not echo note={!r}".format(expected_note))
            return response

        record(
            "Insert linked WITHDRAWAL movement",
            "1 row (delta_base=-1, note=rls_smoke_test)",
            insert_withdrawal,
            lambda _: "1 row",
        )

        def insert_restock() -> str:
            response = insert_movement(
                supervisor_rest,
                schema,
                supervisor,
                movement_type="RESTOCK",
                delta_base=1,
                note=SMOKE_NOTE,
                dispatch_id=dispatch_id if inserted_dispatch is not None else None,
                item_id=item_id,
            )
            if response.status in (401, 403):
                return "denied ({})".format(response.status)
            if response.status in (200, 201):
                affected = count_rows(response)
                if affected == 0:
                    return "denied ({} rows)".format(affected)
                raise SetupError(
                    "RESTOCK insert unexpectedly allowed: {} with {} row(s)".format(
                        response.status, affected
                    )
                )
            raise SetupError("unexpected response: {}".format(describe_error(response)))

        try:
            detail = insert_restock()
        except Exception as exc:  # noqa: BLE001
            fail("RESTOCK insert denied", "401/403 or 0 rows", str(exc))
        else:
            results.append(CheckResult("RESTOCK insert denied", "401/403 or 0 rows", detail, True))

        # Pick a real row to attack with UPDATE/DELETE.
        target_id = movement_id
        if target_id is None:
            try:
                response = supervisor_rest.request(
                    "GET",
                    "stock_movements",
                    query={"select": "id", "limit": "1"},
                )
                if response.status == 200 and response.list():
                    target_id = response.list()[0].get("id")
            except Exception:  # noqa: BLE001 - reported by the checks below
                target_id = None

        note_col = schema.pick("stock_movements", ("note", "notes", "description"))

        def update_ledger() -> str:
            if not target_id:
                raise SetupError("no stock_movements row available to target")
            response = supervisor_rest.request(
                "PATCH",
                "stock_movements",
                query={"id": "eq.{}".format(target_id)},
                payload={note_col: SMOKE_NOTE + "_tampered"},
                prefer="return=representation",
            )
            if response.status in (401, 403):
                return "denied ({})".format(response.status)
            if 200 <= response.status < 300:
                affected = count_rows(response)
                if affected == 0:
                    return "denied (0 rows)"
                raise SetupError(
                    "UPDATE unexpectedly allowed ({} rows affected)".format(affected)
                )
            raise SetupError("unexpected response: {}".format(describe_error(response)))

        record("UPDATE stock_movements denied", "401/403 or 0 rows", update_ledger)

        def delete_ledger() -> str:
            if not target_id:
                raise SetupError("no stock_movements row available to target")
            response = supervisor_rest.request(
                "DELETE",
                "stock_movements",
                query={"id": "eq.{}".format(target_id)},
                prefer="return=representation",
            )
            if response.status in (401, 403):
                return "denied ({})".format(response.status)
            if 200 <= response.status < 300:
                affected = count_rows(response)
                if affected == 0:
                    return "denied (0 rows)"
                raise SetupError(
                    "DELETE unexpectedly allowed ({} rows affected)".format(affected)
                )
            raise SetupError("unexpected response: {}".format(describe_error(response)))

        record("DELETE stock_movements denied", "401/403 or 0 rows", delete_ledger)

    print()
    render_table(results)
    passed = sum(1 for result in results if result.passed)
    failed = len(results) - passed
    print()
    print("{} passed, {} failed, {} total".format(passed, failed, len(results)))
    if failed:
        print("RESULT: FAIL")
        return 1
    print("RESULT: PASS")
    return 0


if __name__ == "__main__":
    try:
        raise SystemExit(main())
    except SetupError as exc:
        print("SETUP ERROR\n{}".format(exc), file=sys.stderr)
        raise SystemExit(2)
