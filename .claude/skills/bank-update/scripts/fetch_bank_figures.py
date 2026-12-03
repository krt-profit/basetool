#!/usr/bin/env python3
"""Collect one calendar month of Kartellbank figures from the production ledger.

Runs one read-only psql session on the production host over SSH and prints the
reconciled figures. Pass the host with ``--host`` or set ``BASETOOL_PROD_HOST``.

Usage:
    python .claude/skills/bank-update/scripts/fetch_bank_figures.py
    python .claude/skills/bank-update/scripts/fetch_bank_figures.py --month 2026-09
"""

from __future__ import annotations

import argparse
import base64
import os
import re
import shutil
import subprocess
import sys
from dataclasses import dataclass, field
from datetime import date, timedelta
from decimal import Decimal

DB_CONTAINER = "db-backend"
DB_PORT = "15432"

SERVICE_USER = "basetool"

# Matches a partial line that may still grow into a "label|value" row; anything else,
# such as the sudo password prompt, is shown at once.
DATA_ROW_PREFIX = re.compile(r"[a-z_]*(\|.*)?\r?")

WINDOWS_SSH = r"C:\Windows\System32\OpenSSH\ssh.exe"

# A same-month reversal takes the category of the booking it undoes, so the pair cancels out.
# HOLDER_TRANSFER reports as TRANSFER: its only account leg is the fee on the KRT account.
CATEGORIES = ("DEPOSIT", "WITHDRAWAL", "TRANSFER", "REVERSAL_PRIOR", "WIPE_RESET")
LIVE_CATEGORIES = ("DEPOSIT", "WITHDRAWAL", "TRANSFER")
FEE_CATEGORIES = ("WITHDRAWAL", "TRANSFER")

ROW_LABELS = {
    "DEPOSIT": "Einzahlungen",
    "WITHDRAWAL": "Auszahlungen",
    "TRANSFER": "Umbuchungen (netto)",
    "REVERSAL_PRIOR": "Storno aus Vormonaten",
    "WIPE_RESET": "Wipe-Reset",
}

TYPE_LABELS = {
    "DEPOSIT": "Einzahlung",
    "WITHDRAWAL": "Auszahlung",
    "TRANSFER": "Umbuchung",
    "HOLDER_TRANSFER": "Halter-Umbuchung",
    "AUTHORISATION": "Autorisierung",
}

STATUS_LABELS = {"REJECTED": "abgelehnt", "CANCELLED": "zurueckgezogen"}

MONTHS = (
    "Januar",
    "Februar",
    "M\u00e4rz",
    "April",
    "Mai",
    "Juni",
    "Juli",
    "August",
    "September",
    "Oktober",
    "November",
    "Dezember",
)

DAY = "'DD.MM.YYYY'"
BERLIN = "'Europe/Berlin'"

STORNO_QUERY = f"""SELECT 'storno', o.type, to_char(o.created_at AT TIME ZONE {BERLIN}, {DAY}),
       CASE WHEN o.created_at >= b.f THEN 'verrechnet' ELSE 'Vormonat' END,
       round(SUM(p.amount))::text,
       round(COALESCE(SUM(p.amount) FILTER (WHERE krt.id IS NOT NULL), 0))::text
  FROM mt
       JOIN bank_transaction o ON o.id = mt.reversed_transaction_id
       JOIN bank_posting p ON p.transaction_id = mt.id
       LEFT JOIN krt ON krt.id = p.account_id
       CROSS JOIN b
 WHERE mt.type = 'REVERSAL'
 GROUP BY mt.id, o.type, o.created_at, b.f
 ORDER BY o.created_at"""

OUTFLOW_QUERY = f"""SELECT 'abgang', live.type, to_char(live.created_at AT TIME ZONE {BERLIN}, {DAY}),
       round(-p.amount - live.transfer_fee)::text, round(live.transfer_fee)::text,
       CASE WHEN live.from_request THEN 'Antrag' ELSE 'direkt' END
  FROM live
       JOIN bank_posting p ON p.transaction_id = live.id
       JOIN krt ON krt.id = p.account_id
 WHERE live.type IN ('WITHDRAWAL', 'TRANSFER') AND p.amount < 0 AND NOT live.krt_fee_only
 ORDER BY live.created_at"""

OPEN_QUERY = f"""SELECT 'offen', r.type, round(r.amount)::text,
       to_char(r.created_at AT TIME ZONE {BERLIN}, {DAY}),
       CASE WHEN NOT r.requires_owner_approval THEN 'ohne Freigabepflicht'
            WHEN r.owner_approval_granted_at < b.t THEN 'freigegeben'
            ELSE 'Freigabe offen' END
  FROM bank_booking_request r JOIN krt ON krt.id = r.account_id CROSS JOIN b
 WHERE r.created_at < b.t AND (r.decided_at IS NULL OR r.decided_at >= b.t)
 ORDER BY r.created_at"""

DECIDED_QUERY = f"""SELECT 'entschieden', r.status, r.type, round(r.amount)::text,
       to_char(r.decided_at AT TIME ZONE {BERLIN}, {DAY}),
       CASE WHEN r.cancelled_by_patch_change IS NULL THEN '-' ELSE 'Patchwechsel' END
  FROM bank_booking_request r JOIN krt ON krt.id = r.account_id CROSS JOIN b
 WHERE r.status IN ('REJECTED', 'CANCELLED') AND r.decided_at >= b.f AND r.decided_at < b.t
 ORDER BY r.decided_at"""

LEDGER_LIST_QUERIES = (STORNO_QUERY, OUTFLOW_QUERY)
REQUEST_LIST_QUERIES = (OPEN_QUERY, DECIDED_QUERY)


def resolve_ssh() -> str:
    """Return the ssh executable to use, preferring Windows OpenSSH where present."""
    if os.name == "nt" and os.path.exists(WINDOWS_SSH):
        return WINDOWS_SSH
    found = shutil.which("ssh")
    if not found:
        sys.exit("ssh not found on PATH.")
    return found


def previous_month(today: date) -> tuple[int, int]:
    """Return (year, month) of the calendar month before ``today``'s month."""
    return (today.year - 1, 12) if today.month == 1 else (today.year, today.month - 1)


def next_month(year: int, month: int) -> tuple[int, int]:
    """Return (year, month) of the calendar month after the given one."""
    return (year + 1, 1) if month == 12 else (year, month + 1)


def bounds_ctes(year: int, month: int) -> str:
    """Return the CTEs ``b`` (month bounds, resolved in ``Europe/Berlin``) and ``krt``."""
    ny, nm = next_month(year, month)
    return f"""b AS (
  SELECT (timestamp '{year:04d}-{month:02d}-01 00:00:00' AT TIME ZONE {BERLIN}) AS f,
         (timestamp '{ny:04d}-{nm:02d}-01 00:00:00' AT TIME ZONE {BERLIN}) AS t
),
krt AS (SELECT id FROM bank_account WHERE type = 'CARTEL')"""


# mt: the month's transactions with category and flags; live: its deposits, withdrawals and
# transfers no reversal before the cut-off undid; mp: its account legs with their category.
# An order-account payout debits its account the principal and the KRT account the fee
# (ADR-0435): krt_fee_only marks it, and fee_cat reports that fee leg like a holder-transfer fee.
LEDGER_CTES = """mt AS (
  SELECT x.*,
         CASE WHEN x.cat = 'WITHDRAWAL' AND x.krt_fee_only THEN 'TRANSFER' ELSE x.cat END
           AS fee_cat
    FROM (
      SELECT t.id, t.type, t.created_at, t.transfer_fee, t.reversed_transaction_id,
             CASE
               WHEN t.type = 'REVERSAL' AND o.created_at < b.f THEN 'REVERSAL_PRIOR'
               WHEN COALESCE(o.type, t.type) = 'HOLDER_TRANSFER' THEN 'TRANSFER'
               ELSE COALESCE(o.type, t.type)
             END AS cat,
             EXISTS (SELECT 1 FROM bank_transaction r
                      WHERE r.reversed_transaction_id = t.id AND r.created_at < b.t) AS reversed,
             EXISTS (SELECT 1 FROM bank_posting kp JOIN krt ON krt.id = kp.account_id
                      WHERE kp.transaction_id = t.id) AS touches_krt,
             EXISTS (SELECT 1 FROM bank_posting kp JOIN krt ON krt.id = kp.account_id
                      WHERE kp.transaction_id = t.id AND kp.amount < 0) AS debits_krt,
             COALESCE(o.type, t.type) = 'WITHDRAWAL'
               AND EXISTS (SELECT 1 FROM bank_posting kp JOIN krt ON krt.id = kp.account_id
                            WHERE kp.transaction_id = t.id)
               AND EXISTS (SELECT 1 FROM bank_posting np LEFT JOIN krt ON krt.id = np.account_id
                            WHERE np.transaction_id = t.id AND krt.id IS NULL) AS krt_fee_only,
             EXISTS (SELECT 1 FROM bank_booking_request rq
                      WHERE rq.resulting_transaction_id = t.id) AS from_request
        FROM bank_transaction t
             LEFT JOIN bank_transaction o ON o.id = t.reversed_transaction_id
             CROSS JOIN b
       WHERE t.created_at >= b.f AND t.created_at < b.t
    ) x
),
live AS (
  SELECT * FROM mt
   WHERE type IN ('DEPOSIT', 'WITHDRAWAL', 'TRANSFER', 'HOLDER_TRANSFER') AND NOT reversed
),
mp AS (
  SELECT p.amount, CASE WHEN krt.id IS NULL THEN mt.cat ELSE mt.fee_cat END AS cat,
         krt.id IS NOT NULL AS is_krt
    FROM bank_posting p
         JOIN mt ON mt.id = p.transaction_id
         LEFT JOIN krt ON krt.id = p.account_id
)"""


def scalar_sql() -> str:
    """Return the query of every single-value figure, one ``label|value`` row each."""
    rows = [
        "SELECT 'krt_accounts', COUNT(*)::text FROM krt",
        "SELECT 'accounts_active', COUNT(*)::text FROM bank_account WHERE status = 'ACTIVE'",
        (
            "SELECT 'accounts_moved', COUNT(DISTINCT p.account_id)::text"
            " FROM bank_posting p JOIN mt ON mt.id = p.transaction_id"
        ),
    ]
    # Bank-wide an order-account payout counts as a withdrawal; for the KRT account, which only
    # pays its fee, it counts with the transfers. Fees always follow the leg that carries them.
    scopes = (
        ("bank", "", "", "cat", "", ""),
        (
            "krt",
            " JOIN krt ON krt.id = p.account_id",
            " AND is_krt",
            "fee_cat",
            " AND touches_krt",
            " AND debits_krt",
        ),
    )
    for prefix, account, leg, counted, touching, payer in scopes:
        for label, bound in (("open", "b.f"), ("close", "b.t")):
            rows.append(
                f"SELECT '{prefix}_{label}', COALESCE(SUM(p.amount), 0)::text"
                f" FROM bank_posting p{account} CROSS JOIN b WHERE p.created_at < {bound}"
            )
        for cat in CATEGORIES:
            source = "live" if cat in LIVE_CATEGORIES else "mt"
            rows.append(
                f"SELECT '{prefix}_sum_{cat}', COALESCE(SUM(amount), 0)::text"
                f" FROM mp WHERE cat = '{cat}'{leg}"
            )
            rows.append(
                f"SELECT '{prefix}_n_{cat}', COUNT(*)::text"
                f" FROM {source} WHERE {counted} = '{cat}'{touching}"
            )
        for cat in FEE_CATEGORIES:
            rows.append(
                f"SELECT '{prefix}_fee_{cat}', COALESCE(SUM(transfer_fee), 0)::text"
                f" FROM live WHERE fee_cat = '{cat}'{payer}"
            )
    for label, sign in (("in", ">"), ("out", "<")):
        legs = (
            " FROM live JOIN bank_posting p ON p.transaction_id = live.id"
            " JOIN krt ON krt.id = p.account_id"
            f" WHERE live.type = 'TRANSFER' AND p.amount {sign} 0"
        )
        rows.append(f"SELECT 'krt_xfer_{label}', COALESCE(SUM(p.amount), 0)::text{legs}")
        rows.append(f"SELECT 'krt_xfer_{label}_n', COUNT(DISTINCT live.id)::text{legs}")
    rows.append(
        "SELECT 'krt_borne_fee', COALESCE(SUM(transfer_fee), 0)::text"
        " FROM live WHERE (type = 'HOLDER_TRANSFER' AND debits_krt) OR krt_fee_only"
    )
    for label, kind in (("buy_out", "WITHDRAWAL"), ("buy_in", "DEPOSIT")):
        deals = (
            " FROM bank_booking_request r JOIN live ON live.id = r.resulting_transaction_id"
            f" WHERE r.purpose_kind = 'PURCHASING_DEAL' AND live.type = '{kind}'"
        )
        rows.append(f"SELECT '{label}', COALESCE(SUM(r.amount), 0)::text{deals}")
        rows.append(f"SELECT '{label}_n', COUNT(*)::text{deals}")
    return "\nUNION ALL ".join(rows)


def build_sql(year: int, month: int) -> str:
    """Build the read-only figure query for one calendar month as one psql script."""
    bounds = bounds_ctes(year, month)
    statements = [
        f"WITH {bounds},\n{LEDGER_CTES}\n{query};" for query in (scalar_sql(), *LEDGER_LIST_QUERIES)
    ]
    statements += [f"WITH {bounds}\n{query};" for query in REQUEST_LIST_QUERIES]
    return "SET SESSION CHARACTERISTICS AS TRANSACTION READ ONLY;\n" + "\n".join(statements) + "\n"


def remote_command(sql: str) -> str:
    """Build the remote shell command that feeds ``sql`` to psql in the DB container.

    The SQL travels base64-encoded on the command line, because stdin belongs to the
    terminal on which ``sudo`` asks for the operator's password.
    """
    payload = base64.b64encode(sql.encode("utf-8")).decode("ascii")
    return (
        f"cd / && echo {payload} | base64 -d | "
        f"sudo -u {SERVICE_USER} podman exec -i {DB_CONTAINER} sh -c "
        f'"psql -qAt -U \\$POSTGRES_USER -d \\$POSTGRES_DB -p {DB_PORT} -f -"'
    )


@dataclass
class Figures:
    """The parsed psql output: single values by label and list rows by label."""

    values: dict[str, Decimal] = field(default_factory=dict)
    rows: dict[str, list[list[str]]] = field(default_factory=dict)

    def num(self, label: str) -> Decimal:
        """Return the single value ``label``; exits when psql did not return it."""
        if label not in self.values:
            sys.exit(f"psql returned no row {label!r}.")
        return self.values[label]

    def count(self, label: str) -> int:
        """Return the single value ``label`` as a whole number."""
        return int(self.num(label))

    def listed(self, label: str) -> list[list[str]]:
        """Return the list rows of ``label``, empty when there are none."""
        return self.rows.get(label, [])


def parse_row(line: str, figures: Figures) -> None:
    """Store one psql row in ``figures``; echo any line that is not a row to stderr.

    A ``label|value`` row is a single value; a row with more fields is a list row.
    """
    if "|" not in line:
        if line:
            print(line, file=sys.stderr)
        return
    label, *fields = (part.strip() for part in line.split("|"))
    if len(fields) > 1:
        figures.rows.setdefault(label, []).append(fields)
        return
    try:
        figures.values[label] = Decimal(fields[0])
    except ArithmeticError:
        sys.exit(f"Unparsable row from psql: {line!r}")


def run_query(host: str, sql: str) -> Figures:
    """Execute the query on the production host and return the parsed figures.

    Runs over ``ssh -t``: ``podman exec`` as the service user needs the operator's sudo
    password, typed into this terminal.
    """
    if not sys.stdin.isatty():
        sys.exit("Run this in an interactive terminal: sudo on the host asks for your password.")
    proc = subprocess.Popen(
        [resolve_ssh(), "-o", "BatchMode=yes", "-t", host, remote_command(sql)],
        stdout=subprocess.PIPE,
    )
    assert proc.stdout is not None

    figures = Figures()
    pending = ""
    while chunk := proc.stdout.read1(4096):
        pending += chunk.decode("utf-8", errors="replace")
        *lines, pending = pending.split("\n")
        for line in lines:
            parse_row(line.rstrip("\r"), figures)
        if pending and not DATA_ROW_PREFIX.fullmatch(pending):
            sys.stderr.write(pending)
            sys.stderr.flush()
            pending = ""
    parse_row(pending.rstrip("\r"), figures)

    if proc.wait() != 0:
        sys.exit(f"psql failed (exit {proc.returncode}).")
    if not figures.values:
        sys.exit("psql returned no rows — is the query or the container name right?")
    return figures


def de(value: Decimal, sign: bool = False) -> str:
    """Format an aUEC amount German-style: dots as thousands separators."""
    quantised = value.quantize(Decimal(1)) if value == value.to_integral_value() else value
    text = f"{abs(quantised):,.0f}".replace(",", ".")
    if value < 0:
        return "\u2212" + text
    return ("+" + text) if sign and value > 0 else text


def figure_line(label: str, value: Decimal, detail: str = "", sign: bool = True) -> str:
    """Return one aligned figure line of a balance sheet."""
    return f"  {label:<34}{de(value, sign=sign):>16}   {detail}".rstrip()


def category_detail(figures: Figures, prefix: str, cat: str) -> str:
    """Return the count, and for fee-bearing categories the fees inside, of one category."""
    count = figures.count(f"{prefix}_n_{cat}")
    if cat in FEE_CATEGORIES:
        fee = de(figures.num(f"{prefix}_fee_{cat}"))
        return f"({count}, darin {fee} Transfergebuehren)"
    return f"({count})"


def print_sheet(title: str, prefix: str, figures: Figures, opening: str, closing: str) -> None:
    """Print opening balance, one line per reporting category, net change and closing balance."""
    print(title)
    print(figure_line(f"Kontostand {opening}", figures.num(f"{prefix}_open"), sign=False))
    for cat in CATEGORIES:
        print(
            figure_line(
                ROW_LABELS[cat],
                figures.num(f"{prefix}_sum_{cat}"),
                category_detail(figures, prefix, cat),
            )
        )
    print(figure_line("Saldo", figures.num(f"{prefix}_close") - figures.num(f"{prefix}_open")))
    print(figure_line(f"Kontostand {closing}", figures.num(f"{prefix}_close"), sign=False))


def print_krt_transfers(figures: Figures) -> None:
    """Print how the KRT account's net transfers split into incoming, outgoing and borne fees."""
    print(
        figure_line(
            "  davon Umbuchungen eingehend",
            figures.num("krt_xfer_in"),
            f"({figures.count('krt_xfer_in_n')})",
        )
    )
    print(
        figure_line(
            "  davon Umbuchungen ausgehend",
            figures.num("krt_xfer_out"),
            f"({figures.count('krt_xfer_out_n')})",
        )
    )
    print(
        figure_line(
            "  davon getragene Gebuehren (Halter-Umbuchungen, Auftragskonto-Auszahlungen)",
            -figures.num("krt_borne_fee"),
        )
    )


def type_label(kind: str) -> str:
    """Return the German label of a transaction or request type."""
    return TYPE_LABELS.get(kind, kind)


def print_reversals(figures: Figures) -> None:
    """Print every reversal booked in the month with the booking it corrects."""
    print("STORNIERUNGEN (verrechnet = Original im selben Monat, oben herausgerechnet)")
    rows = figures.listed("storno")
    for kind, booked, scope, bank, krt in rows:
        print(
            f"  {type_label(kind)} vom {booked}  {scope:<10}"
            f"  Bank {de(Decimal(bank), sign=True):>14}  KRT {de(Decimal(krt), sign=True):>14}"
        )
    if not rows:
        print("  keine")


def print_outflows(figures: Figures) -> None:
    """Print every withdrawal and outgoing transfer of the KRT account with its origin."""
    print("ABGAENGE VOM KRT-KONTO (Betrag beim Empfaenger, Gebuehr getrennt)")
    rows = figures.listed("abgang")
    totals: dict[str, tuple[int, Decimal]] = {}
    for kind, booked, amount, fee, origin in rows:
        print(
            f"  {booked}  {type_label(kind):<11}{de(Decimal(amount)):>14}"
            f"   Gebuehr {de(Decimal(fee)):>9}   {origin}"
        )
        key = f"{type_label(kind)} {origin}"
        count, total = totals.get(key, (0, Decimal(0)))
        totals[key] = (count + 1, total + Decimal(amount))
    for key, (count, total) in sorted(totals.items()):
        print(f"  Summe {key:<24}{count:>3}  {de(total):>14}")
    if not rows:
        print("  keine")


def print_requests(figures: Figures, stand: str, month_name: str) -> None:
    """Print the KRT account's requests open at the cut-off and those refused in the month."""
    print(f"OFFENE ANTRAEGE AUF DEM KRT-KONTO AM {stand}")
    open_rows = figures.listed("offen")
    for kind, amount, created, approval in open_rows:
        print(f"  {created}  {type_label(kind):<17}{de(Decimal(amount)):>14}   {approval}")
    if not open_rows:
        print("  keine")
    print()
    print(f"ABGELEHNT ODER ZURUECKGEZOGEN IM {month_name.upper()} (KRT-KONTO)")
    decided = figures.listed("entschieden")
    for status, kind, amount, day, patch in decided:
        reason = "" if patch == "-" else f"   ({patch})"
        print(
            f"  {day}  {STATUS_LABELS.get(status, status):<15}{type_label(kind):<17}"
            f"{de(Decimal(amount)):>14}{reason}"
        )
    if not decided:
        print("  keine")


def print_purchasing(figures: Figures) -> None:
    """Print the month's purchasing-deal outflows and returns across the whole bank."""
    print("MATERIALEINKAUF (bankweit, ueber Antraege)")
    print(f"  Einkauf     {figures.count('buy_out_n'):>3}  {de(figures.num('buy_out')):>14} aUEC")
    print(f"  Rueckfluss  {figures.count('buy_in_n'):>3}  {de(figures.num('buy_in')):>14} aUEC")


def reconciliations(figures: Figures) -> list[tuple[str, Decimal, Decimal]]:
    """Return every cross-check as (name, sum of the parts, expected total)."""
    checks = []
    for name, prefix in (("Bank", "bank"), ("KRT", "krt")):
        parts = sum((figures.num(f"{prefix}_sum_{cat}") for cat in CATEGORIES), Decimal(0))
        net = figures.num(f"{prefix}_close") - figures.num(f"{prefix}_open")
        checks.append((f"{name}: Anfang + Bewegungen = Ende", parts, net))
    checks.append(
        (
            "Umbuchungen bankweit = -Transfergebuehren",
            figures.num("bank_sum_TRANSFER"),
            -figures.num("bank_fee_TRANSFER"),
        )
    )
    checks.append(
        (
            "KRT-Umbuchungen = ein + aus - getragene Gebuehren",
            figures.num("krt_xfer_in") + figures.num("krt_xfer_out") - figures.num("krt_borne_fee"),
            figures.num("krt_sum_TRANSFER"),
        )
    )
    outflow = sum(
        (Decimal(amount) + Decimal(fee) for _, _, amount, fee, _ in figures.listed("abgang")),
        Decimal(0),
    )
    checks.append(
        (
            "KRT-Abgaenge = Auszahlungen + ausgehende Umbuchungen",
            -outflow,
            figures.num("krt_sum_WITHDRAWAL") + figures.num("krt_xfer_out"),
        )
    )
    return checks


def print_reconciliations(figures: Figures) -> bool:
    """Print every cross-check and return whether all of them hold."""
    print("GEGENPROBE")
    ok = True
    for name, parts, expected in reconciliations(figures):
        holds = parts == expected
        ok = ok and holds
        mark = "OK    " if holds else "FEHLER"
        print(f"  {mark} {name}  ({de(parts)} vs. {de(expected)})")
    return ok


def parse_month(raw: str | None, today: date) -> tuple[int, int]:
    """Return (year, month) of ``--month``, or of the last complete month when it is absent."""
    if not raw:
        return previous_month(today)
    try:
        year, month = (int(part) for part in raw.split("-", 1))
        date(year, month, 1)
    except ValueError:
        sys.exit(f"--month must be YYYY-MM, got {raw!r}")
    return year, month


def main() -> None:
    """Parse arguments, run the read-only query and print the reconciled figures."""
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--month", help="calendar month as YYYY-MM (default: last complete month)")
    parser.add_argument(
        "--host",
        default=os.environ.get("BASETOOL_PROD_HOST"),
        help="production host, e.g. user@address (or set BASETOOL_PROD_HOST)",
    )
    parser.add_argument(
        "--allow-partial", action="store_true", help="permit a month that has not ended yet"
    )
    parser.add_argument("--print-sql", action="store_true", help="print the SQL and exit")
    args = parser.parse_args()

    today = date.today()
    year, month = parse_month(args.month, today)
    ny, nm = next_month(year, month)
    if date(ny, nm, 1) > today and not args.allow_partial:
        sys.exit(
            f"{MONTHS[month - 1]} {year} is not over yet — the report covers whole "
            f"calendar months. Wait until {ny:04d}-{nm:02d}-01, or pass --allow-partial."
        )

    sql = build_sql(year, month)
    if args.print_sql:
        print(sql)
        return
    if not args.host:
        sys.exit(
            "No production host. Pass --host or set BASETOOL_PROD_HOST. The address is "
            "deliberately not stored in this public repository."
        )

    figures = run_query(args.host, sql)
    if figures.count("krt_accounts") != 1:
        sys.exit(f"Expected exactly one CARTEL account, found {figures.count('krt_accounts')}.")
    report(figures, year, month)


def report(figures: Figures, year: int, month: int) -> None:
    """Print every section of the figures and exit non-zero when a cross-check fails."""
    ny, nm = next_month(year, month)
    month_name = MONTHS[month - 1]
    opening = f"01.{month:02d}.{year}"
    stand = f"01.{nm:02d}.{ny}"
    last_day = (date(ny, nm, 1) - timedelta(days=1)).day
    print(f"MONAT            {month_name} {year}")
    print(f"STAND            {stand}")
    print(f"TITEL            Bank Update {month_name} {year}")
    print(f"ZEITRAUM         {opening} bis {last_day:02d}.{month:02d}.{year}")
    print()
    print_sheet("GESAMTE KARTELLBANK", "bank", figures, opening, stand)
    print()
    print_sheet("KRT-KONTO", "krt", figures, opening, stand)
    print_krt_transfers(figures)
    close = figures.num("bank_close")
    share = figures.num("krt_close") / close * 100 if close else Decimal(0)
    print(f"  Anteil am Bankvermoegen {share:>27.1f} %")
    print()
    print_reversals(figures)
    print()
    print_outflows(figures)
    print()
    print_requests(figures, stand, month_name)
    print()
    print_purchasing(figures)
    print()
    print("KONTEXT")
    print(f"  Konten mit Bewegung     {figures.count('accounts_moved')}")
    print(f"  Aktive Konten (heute)   {figures.count('accounts_active')}")
    print()
    if not print_reconciliations(figures):
        sys.exit("Die Gegenprobe geht nicht auf — nichts veroeffentlichen, erst klaeren.")


if __name__ == "__main__":
    main()
