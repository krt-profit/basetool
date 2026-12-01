#!/usr/bin/env python3
#
# Profit Basetool - squadron-management web app.
# Copyright (C) 2026 Lucas Greuloch
#
# SPDX-License-Identifier: GPL-3.0-only

"""Steps 2, 11 and 12 of docs/archive/KEYCLOAK_HARDENING_RUNBOOK.md as an idempotent, dry-run-first script.

Step 2: report the realm's own SMTP sender and switch "Forgot password" on or off (the sender's
test stays a console action: Keycloak mails the admin who runs it).
Step 11: a browser-flow copy and a post-broker flow that demand an OTP of every holder of the
Admin realm role, and their binding to the realm and to the Discord identity provider. The
post-broker flow also carries a required "Allow access" step, so a brokered login of a user who
is not an admin completes. Every OTP Form of the two flows carries the authenticator config that
makes Keycloak's AMR mapper put `otp` into the `amr` claim for the SSO session's maximum lifespan.
Step 12: the realm's SSO session windows, from keycloak/session-windows.json.

Dry run by default (exit 2 when something is to do, 0 when the realm is in shape). --apply writes
a rollback file first, then writes, then re-reads and fails unless the realm is in shape. It never
deletes a flow; --rollback FILE puts the bound values and the OTP Forms' configs back.
"""

from __future__ import annotations

import argparse
import contextlib
import importlib.util
import io
import json
import os
import shlex
import stat
import sys
import tempfile
from collections.abc import Callable
from dataclasses import dataclass, field
from pathlib import Path
from urllib.parse import quote, unquote

SCRIPT_DIR = Path(__file__).resolve().parent
SESSION_WINDOWS_FILE = SCRIPT_DIR / "keycloak" / "session-windows.json"

BROWSER_FLOW_BASE = "browser"
BROWSER_FLOW = "browser-admin-otp"
POST_BROKER_FLOW = "post-broker-admin-otp"
BROWSER_BLOCK = "Admin OTP (browser)"
POST_BROKER_BLOCK = "Admin OTP (post-broker)"
BROWSER_ROLE_CONDITION = "is-admin-browser"
BROWSER_CREDENTIAL_CONDITION = "otp-not-used-browser"
POST_BROKER_ROLE_CONDITION = "is-admin-post-broker"
ADMIN_ROLE = "Admin"
IDP_ALIAS = "discord"
TOTP_ACTION = "CONFIGURE_TOTP"
ROLE_PROVIDER = "conditional-user-role"
CREDENTIAL_PROVIDER = "conditional-credential"
OTP_PROVIDER = "auth-otp-form"
ALLOW_PROVIDER = "allow-access-authenticator"
AMR_REFERENCE_KEY = "default.reference.value"
AMR_MAX_AGE_KEY = "default.reference.maxAge"
OTP_REFERENCE = "otp"
OTP_REFERENCE_ALIAS_PREFIX = "amr-otp-"
WINDOW_FIELDS = (
    "ssoSessionIdleTimeout",
    "ssoSessionMaxLifespan",
    "ssoSessionIdleTimeoutRememberMe",
    "ssoSessionMaxLifespanRememberMe",
)
SMTP_FIELDS = ("host", "port", "from", "fromDisplayName", "auth", "user", "starttls", "ssl")
KEEP_STORED_VALUE = "**********"


def _load_kcadm():
    """Import scripts/keycloak_kcadm.py, whose kcadm wrapper this script reuses."""
    path = SCRIPT_DIR / "keycloak_kcadm.py"
    spec = importlib.util.spec_from_file_location("keycloak_kcadm", path)
    if spec is None or spec.loader is None:
        raise SystemExit(f"FATAL: cannot load the kcadm wrapper from {path}")
    module = importlib.util.module_from_spec(spec)
    spec.loader.exec_module(module)
    return module


kcadm = _load_kcadm()
KcadmError = kcadm.KcadmError


class HardenKcadm(kcadm.Kcadm):
    """The shared kcadm wrapper plus the two write shapes the flow endpoints need."""

    def write(
        self, verb: str, path: str, payload: dict | list, what: str, merge: bool = False
    ) -> None:
        """Create or update `path`; names what is written and never prints the payload.

        The shared wrapper prints payloads under --dry-run, which would show the SMTP password this
        script can be handed through the environment. `merge` makes kcadm read the stored
        representation and lay the payload over it (`-m`): required for endpoints that rebuild the
        object from the body, such as the identity-provider and required-action updates, because
        `-f` alone sends the payload as the whole body.
        """
        if self.dry_run:
            print(f"  [dry-run] {verb} {path} - {what}")
            return
        self._run(
            [verb, path, "-r", self.realm, *(["-m"] if merge else []), "-f", "-"],
            stdin=json.dumps(payload, indent=2, sort_keys=True),
        )
        print(f"  {verb} {path} - {what}")

    def post(self, path: str, payload: dict, what: str) -> None:
        """Create under `path`; under --dry-run only prints."""
        self.write("create", path, payload, what)

    def put(self, path: str, payload: dict, what: str) -> None:
        """Replace without merging: the executions endpoint answers no GET of its own."""
        if self.dry_run:
            print(f"  [dry-run] update {path} - {what}")
            return
        self._run(
            ["update", path, "-r", self.realm, "-n", "-f", "-"],
            stdin=json.dumps(payload, indent=2, sort_keys=True),
        )
        print(f"  update {path} - {what}")


@dataclass
class Change:
    """One planned write: the line shown in the plan and the call that makes it."""

    label: str
    apply: Callable[[], None]


@dataclass
class Plan:
    """The ordered changes of one step and the information lines printed with them."""

    step: str
    notes: list[str] = field(default_factory=list)
    changes: list[Change] = field(default_factory=list)


@dataclass(frozen=True)
class Block:
    """One Admin OTP sub-flow: where it sits and the realm-unique aliases of its conditions.

    `credential_alias` is set for the browser flow only: its built-in second-factor step already asks
    every user who has an OTP device, so the block must run only while no OTP was presented in this
    login, which is exactly the admin who has no device yet and has to set one up.

    `allow_access` is set for the post-broker flow only: the block is the only other entry of that
    flow, and Keycloak fails a flow whose only entry is a conditional sub-flow that does not apply,
    so the parent needs a required step that always succeeds.
    """

    parent: str
    name: str
    role_alias: str
    credential_alias: str | None
    allow_access: bool = False


def browser_block(forms_alias: str) -> Block:
    """The block in the copied browser flow's forms sub-flow."""
    return Block(forms_alias, BROWSER_BLOCK, BROWSER_ROLE_CONDITION, BROWSER_CREDENTIAL_CONDITION)


def post_broker_block() -> Block:
    """The block in the top-level post-broker flow, where nothing has asked for an OTP yet."""
    return Block(
        POST_BROKER_FLOW, POST_BROKER_BLOCK, POST_BROKER_ROLE_CONDITION, None, allow_access=True
    )


def desired_conditions(block: Block, role: str) -> list[tuple[str, str, str, dict[str, str]]]:
    """The block's conditions in order: (provider, label, config alias, config)."""
    conditions = [
        (
            ROLE_PROVIDER,
            "Condition - User Role",
            block.role_alias,
            {"condUserRole": role, "negate": "false"},
        )
    ]
    if block.credential_alias:
        conditions.append(
            (
                CREDENTIAL_PROVIDER,
                "Condition - credential",
                block.credential_alias,
                {"credentials": "otp", "included": "false"},
            )
        )
    return conditions


def on_off(flag: object) -> str:
    """A switch as the word an operator reads; the value itself is never interpolated."""
    return "on" if flag else "off"


def load_windows(profile: str) -> dict[str, int]:
    """The SSO session windows of one profile in keycloak/session-windows.json."""
    try:
        data = json.loads(SESSION_WINDOWS_FILE.read_text(encoding="utf-8"))
        return {key: int(value) for key, value in data[profile].items()}
    except (OSError, ValueError, KeyError) as error:
        raise SystemExit(
            f"FATAL: cannot read the session windows ({profile}) from "
            f"{SESSION_WINDOWS_FILE}: {error}"
        )


def flows_by_alias(kc: HardenKcadm) -> dict[str, dict]:
    """Every authentication flow of the realm, by alias."""
    return {flow["alias"]: flow for flow in (kc.get("authentication/flows") or [])}


def executions_of(kc: HardenKcadm, flow_alias: str) -> list[dict]:
    """The executions and sub-flows of one flow, in order."""
    return kc.get(f"authentication/flows/{quote(flow_alias, safe='')}/executions") or []


def find_block(executions: list[dict], name: str) -> dict | None:
    """The named sub-flow among a flow's executions."""
    for execution in executions:
        if execution.get("authenticationFlow") and execution.get("displayName") == name:
            return execution
    return None


def find_provider(executions: list[dict], provider: str) -> dict | None:
    """The execution of one provider among a sub-flow's executions."""
    for execution in executions:
        if execution.get("providerId") == provider:
            return execution
    return None


def config_of(kc: HardenKcadm, execution: dict) -> dict[str, str]:
    """The configuration of an execution, or an empty dict when it has none."""
    config_id = execution.get("authenticationConfig")
    if not config_id:
        return {}
    config = kc.get(f"authentication/config/{quote(config_id, safe='')}") or {}
    return config.get("config") or {}


def siblings(executions: list[dict]) -> list[dict]:
    """The top-level entries of a flow's executions, without the children of its sub-flows."""
    return [execution for execution in executions if execution.get("level", 0) == 0]


def sink_to_end(kc: HardenKcadm, block: Block) -> None:
    """Move the block behind everything else in its parent.

    Behind the built-in second-factor step, the block's credential condition sees the OTP that step
    already asked for and stays out of the way; in front of it, an admin who has a device is asked
    twice. Where Keycloak lists priorities, the block gets one above the highest: a "lower priority"
    step swaps two priorities, which moves nothing when they are equal.
    """
    for _ in range(50):
        executions = executions_of(kc, block.parent)
        entries = siblings(executions)
        found = next((e for e in entries if e.get("displayName") == block.name), None)
        if found is None or block_is_last(executions, block):
            return
        if all("priority" in entry for entry in entries):
            kc.put(
                f"authentication/flows/{quote(block.parent, safe='')}/executions",
                {
                    "id": found["id"],
                    "requirement": found.get("requirement"),
                    "priority": max(entry["priority"] for entry in entries) + 1,
                },
                f"'{block.name}' behind the other entries of '{block.parent}'",
            )
        else:
            kc.post(
                f"authentication/executions/{quote(found['id'], safe='')}/lower-priority",
                {},
                f"'{block.name}' one place later in '{block.parent}'",
            )
        if kc.dry_run:
            return


def block_is_last(executions: list[dict], block: Block) -> bool:
    """Whether the block is the last entry of its parent, and by priority where Keycloak lists one.

    Two entries of the same priority are listed in database order, so a tie is not last.
    """
    entries = siblings(executions)
    if not entries or entries[-1].get("displayName") != block.name:
        return False
    priority = entries[-1].get("priority")
    return priority is None or all(
        entry.get("priority") is not None and entry["priority"] < priority for entry in entries[:-1]
    )


def block_problems(kc: HardenKcadm, block: Block, role: str) -> list[str]:
    """What is missing from an Admin OTP block; empty when it is in shape."""
    try:
        parent_executions = executions_of(kc, block.parent)
    except KcadmError:
        return [f"flow '{block.parent}' does not exist"]
    found = find_block(parent_executions, block.name)
    if found is None:
        return [f"'{block.parent}' has no sub-flow '{block.name}'"]
    problems: list[str] = []
    if block.allow_access:
        allow = find_provider(siblings(parent_executions), ALLOW_PROVIDER)
        if allow is None:
            problems.append(
                f"'{block.parent}' has no 'Allow access': every brokered login of a user "
                f"who is not an admin fails the flow"
            )
        elif allow.get("requirement") != "REQUIRED":
            problems.append(
                f"'Allow access' in '{block.parent}' is {allow.get('requirement')}, not REQUIRED"
            )
    if not block_is_last(parent_executions, block):
        problems.append(
            f"sub-flow '{block.name}' is not the last entry of '{block.parent}': an "
            f"admin with an OTP device would be asked for the code twice"
        )
    if found.get("requirement") != "CONDITIONAL":
        problems.append(
            f"sub-flow '{block.name}' in '{block.parent}' is "
            f"{found.get('requirement')}, not CONDITIONAL"
        )
    inner = executions_of(kc, block.name)
    for provider, label, _alias, wanted in desired_conditions(block, role):
        condition = find_provider(inner, provider)
        if condition is None:
            problems.append(f"'{block.name}' has no '{label}'")
            continue
        if condition.get("requirement") != "REQUIRED":
            problems.append(f"'{label}' is {condition.get('requirement')}, not REQUIRED")
        live = config_of(kc, condition)
        if any(str(live.get(key)) != value for key, value in wanted.items()):
            problems.append(f"'{label}' is not configured as intended")
    otp = find_provider(inner, OTP_PROVIDER)
    if otp is None:
        problems.append(f"'{block.name}' has no 'OTP Form'")
    elif otp.get("requirement") != "REQUIRED":
        problems.append(f"the OTP Form is {otp.get('requirement')}, not REQUIRED")
    return problems


def set_requirement(kc: HardenKcadm, parent_alias: str, execution: dict, requirement: str) -> None:
    """Set the requirement of one execution of a flow and keep its place.

    Keycloak 26 sets the priority from the same body, 0 when it names none, which ties the
    execution with the first one of the flow and leaves their order to the database.
    """
    priority = {"priority": execution["priority"]} if "priority" in execution else {}
    kc.put(
        f"authentication/flows/{quote(parent_alias, safe='')}/executions",
        {"id": execution["id"], "requirement": requirement, **priority},
        f"'{execution.get('displayName')}' -> {requirement}",
    )


def ensure_condition(
    kc: HardenKcadm, block: Block, provider: str, label: str, alias: str, wanted: dict[str, str]
) -> None:
    """Create one condition of the block, set it REQUIRED and give it its configuration."""
    condition = find_provider(executions_of(kc, block.name), provider)
    if condition is None:
        kc.post(
            f"authentication/flows/{quote(block.name, safe='')}/executions/execution",
            {"provider": provider},
            f"execution '{label}'",
        )
        condition = find_provider(executions_of(kc, block.name), provider)
    if condition is None:
        return
    if condition.get("requirement") != "REQUIRED":
        set_requirement(kc, block.name, condition, "REQUIRED")
    live = config_of(kc, condition)
    if any(str(live.get(key)) != value for key, value in wanted.items()):
        config = {"alias": alias, "config": wanted}
        if condition.get("authenticationConfig"):
            config_id = condition["authenticationConfig"]
            kc.put(
                f"authentication/config/{quote(config_id, safe='')}",
                {"id": config_id, **config},
                f"configuration of '{label}'",
            )
        else:
            kc.post(
                f"authentication/executions/{quote(condition['id'], safe='')}/config",
                config,
                f"configuration of '{label}'",
            )


def ensure_block(kc: HardenKcadm, block: Block, role: str) -> None:
    """Create or repair an Admin OTP sub-flow, one missing piece at a time."""
    found = find_block(executions_of(kc, block.parent), block.name)
    if found is None:
        kc.post(
            f"authentication/flows/{quote(block.parent, safe='')}/executions/flow",
            {
                "alias": block.name,
                "type": "basic-flow",
                "description": f"OTP for holders of the realm role {role}",
            },
            f"sub-flow '{block.name}' in '{block.parent}'",
        )
        found = find_block(executions_of(kc, block.parent), block.name)
    if found is not None and found.get("requirement") != "CONDITIONAL":
        set_requirement(kc, block.parent, found, "CONDITIONAL")
    if block.allow_access:
        ensure_allow_access(kc, block.parent)
    sink_to_end(kc, block)

    for provider, label, alias, wanted in desired_conditions(block, role):
        ensure_condition(kc, block, provider, label, alias, wanted)

    otp = find_provider(executions_of(kc, block.name), OTP_PROVIDER)
    if otp is None:
        kc.post(
            f"authentication/flows/{quote(block.name, safe='')}/executions/execution",
            {"provider": OTP_PROVIDER},
            "execution 'OTP Form'",
        )
        otp = find_provider(executions_of(kc, block.name), OTP_PROVIDER)
    if otp is not None and otp.get("requirement") != "REQUIRED":
        set_requirement(kc, block.name, otp, "REQUIRED")


def ensure_allow_access(kc: HardenKcadm, parent: str) -> None:
    """Create the required 'Allow access' step of a flow, or make an existing one required."""
    allow = find_provider(siblings(executions_of(kc, parent)), ALLOW_PROVIDER)
    if allow is None:
        kc.post(
            f"authentication/flows/{quote(parent, safe='')}/executions/execution",
            {"provider": ALLOW_PROVIDER},
            f"execution 'Allow access' in '{parent}'",
        )
        allow = find_provider(siblings(executions_of(kc, parent)), ALLOW_PROVIDER)
    if allow is not None and allow.get("requirement") != "REQUIRED":
        set_requirement(kc, parent, allow, "REQUIRED")


def ensure_browser_copy(kc: HardenKcadm) -> None:
    """Copy the built-in browser flow once; the copy is never edited in place later."""
    if BROWSER_FLOW not in flows_by_alias(kc):
        kc.post(
            f"authentication/flows/{BROWSER_FLOW_BASE}/copy",
            {"newName": BROWSER_FLOW},
            f"copy of the built-in flow '{BROWSER_FLOW_BASE}'",
        )


def ensure_post_broker_flow(kc: HardenKcadm) -> None:
    """Create the small top-level flow a brokered login runs after the identity provider."""
    if POST_BROKER_FLOW not in flows_by_alias(kc):
        kc.post(
            "authentication/flows",
            {
                "alias": POST_BROKER_FLOW,
                "providerId": "basic-flow",
                "topLevel": True,
                "builtIn": False,
                "description": f"OTP for holders of the realm role {ADMIN_ROLE} after a brokered "
                f"login",
            },
            f"top-level flow '{POST_BROKER_FLOW}'",
        )


def forms_flow(kc: HardenKcadm) -> str | None:
    """The alias of the copied browser flow's forms sub-flow, where the block belongs."""
    for execution in executions_of(kc, BROWSER_FLOW):
        if execution.get("authenticationFlow") and str(execution.get("displayName", "")).endswith(
            "forms"
        ):
            return execution["displayName"]
    return None


def required_action(kc: HardenKcadm, alias: str) -> dict | None:
    """One required action of the realm, or None when it is not registered."""
    try:
        return kc.get(f"authentication/required-actions/{quote(alias, safe='')}")
    except KcadmError:
        return None


def ensure_required_action(kc: HardenKcadm) -> None:
    """Register and enable 'Configure OTP': without it an admin with no OTP device cannot log in."""
    action = required_action(kc, TOTP_ACTION)
    if action is None:
        kc.post(
            "authentication/register-required-action",
            {"providerId": TOTP_ACTION, "name": "Configure OTP"},
            f"required action {TOTP_ACTION}",
        )
        action = required_action(kc, TOTP_ACTION)
    if action is not None and not action.get("enabled"):
        kc.write(
            "update",
            f"authentication/required-actions/{TOTP_ACTION}",
            {"enabled": True},
            f"enable {TOTP_ACTION}",
            merge=True,
        )


def otp_reference() -> dict[str, str]:
    """The OTP Form config that makes the AMR mapper emit `otp` for the active SSO session maximum.

    Keycloak drops a reference from `amr` once its execution completed longer ago than the max age
    (seconds), so an OTP proven at login stays in the claim for as long as the session may last.
    """
    max_age = load_windows("active")["ssoSessionMaxLifespan"]
    return {AMR_REFERENCE_KEY: OTP_REFERENCE, AMR_MAX_AGE_KEY: str(max_age)}


def with_parents(executions: list[dict], top: str) -> list[tuple[str, dict]]:
    """Each entry of a flow's execution list with the alias of the flow that holds it.

    Keycloak lists a sub-flow's own entries right after it, one `level` deeper, and names a sub-flow
    by its alias.
    """
    parents = [top]
    out = []
    for execution in executions:
        level = min(execution.get("level", 0), len(parents) - 1)
        del parents[level + 1 :]
        out.append((parents[level], execution))
        if execution.get("authenticationFlow"):
            parents.append(str(execution.get("displayName", "")))
    return out


def otp_forms(kc: HardenKcadm, flow_alias: str) -> list[tuple[str, dict]]:
    """Every OTP Form of a flow at any depth with the flow holding it; empty for a missing flow."""
    try:
        executions = executions_of(kc, flow_alias)
    except KcadmError:
        return []
    return [
        (parent, execution)
        for parent, execution in with_parents(executions, flow_alias)
        if execution.get("providerId") == OTP_PROVIDER
    ]


def carries_reference(config: dict[str, str], wanted: dict[str, str]) -> bool:
    """Whether an OTP Form's config already carries the wanted amr reference."""
    return all(str(config.get(key)) == value for key, value in wanted.items())


def otp_reference_problems(kc: HardenKcadm, flow_alias: str, wanted: dict[str, str]) -> list[str]:
    """Every OTP Form of a flow whose config does not carry the wanted amr reference."""
    problems = []
    for parent, execution in otp_forms(kc, flow_alias):
        live = config_of(kc, execution)
        if carries_reference(live, wanted):
            continue
        state = (
            f"names {live.get(AMR_REFERENCE_KEY) or '<nothing>'} for "
            f"{live.get(AMR_MAX_AGE_KEY) or '0'} s"
            if execution.get("authenticationConfig")
            else "has no amr reference"
        )
        problems.append(
            f"the OTP Form in '{parent}' {state}, wanted {wanted[AMR_REFERENCE_KEY]} for "
            f"{wanted[AMR_MAX_AGE_KEY]} s"
        )
    return problems


def ensure_otp_reference(kc: HardenKcadm, execution: dict, wanted: dict[str, str]) -> None:
    """Give one OTP Form the amr reference, merged into the config it already has.

    A new config is named after the execution, because Keycloak refuses a second config of the same
    alias in a realm.
    """
    config_id = execution.get("authenticationConfig")
    alias = f"{OTP_REFERENCE_ALIAS_PREFIX}{execution['id']}"
    if not config_id:
        kc.post(
            f"authentication/executions/{quote(execution['id'], safe='')}/config",
            {"alias": alias, "config": wanted},
            "amr reference of an OTP Form",
        )
        return
    live = kc.get(f"authentication/config/{quote(config_id, safe='')}") or {}
    kc.put(
        f"authentication/config/{quote(config_id, safe='')}",
        {
            "id": config_id,
            "alias": live.get("alias") or alias,
            "config": {**(live.get("config") or {}), **wanted},
        },
        "amr reference of an OTP Form",
    )


def ensure_otp_references(kc: HardenKcadm, flow_aliases: list[str], wanted: dict[str, str]) -> None:
    """Give every OTP Form of the flows the amr reference it lacks, reading them as they are now."""
    for flow_alias in flow_aliases:
        for _parent, execution in otp_forms(kc, flow_alias):
            if not carries_reference(config_of(kc, execution), wanted):
                ensure_otp_reference(kc, execution, wanted)


def plan_otp_references(
    kc: HardenKcadm, flows: list[tuple[str, str]], blocks_change: bool
) -> list[Change]:
    """The amr-reference lines of step 11 and the write that runs after the blocks are built.

    `flows` pairs each flow alias with the label the plan shows; `blocks_change` says a block is
    built or repaired in this run, which can add an OTP Form that has no reference yet.
    """
    wanted = otp_reference()
    changes = [
        Change(f"+ {label}: {problem}", lambda: None)
        for alias, label in flows
        for problem in otp_reference_problems(kc, alias, wanted)
    ]
    if changes or blocks_change:
        changes.append(
            Change(
                "  (set the amr reference on every OTP Form of these flows)",
                lambda: ensure_otp_references(kc, [alias for alias, _ in flows], wanted),
            )
        )
    return changes


def otp_reference_snapshot(kc: HardenKcadm) -> list[dict]:
    """Every OTP Form of the two flows with its config as it is now: the rollback basis."""
    entries = []
    for flow_alias in (BROWSER_FLOW, POST_BROKER_FLOW):
        for parent, execution in otp_forms(kc, flow_alias):
            config_id = execution.get("authenticationConfig")
            config = (
                kc.get(f"authentication/config/{quote(config_id, safe='')}") if config_id else None
            )
            entries.append(
                {
                    "flow": flow_alias,
                    "parent": parent,
                    "execution": execution["id"],
                    "config": None
                    if config is None
                    else {"alias": config.get("alias"), "config": config.get("config") or {}},
                }
            )
    return entries


def rollback_otp_references(kc: HardenKcadm, entries: list[dict]) -> list[Change]:
    """The writes that give each recorded OTP Form its config from the rollback file back.

    An OTP Form that had no config loses the one it has now; an OTP Form the file does not list, as
    in a block this script built later, keeps its config.
    """
    changes: list[Change] = []
    live_by_flow: dict[str, dict[str, dict]] = {}
    for entry in entries:
        flow_alias = entry["flow"]
        if flow_alias not in live_by_flow:
            live_by_flow[flow_alias] = {e["id"]: e for _, e in otp_forms(kc, flow_alias)}
        execution = live_by_flow[flow_alias].get(entry["execution"])
        if execution is None:
            continue
        where = f"the OTP Form in '{entry['parent']}'"
        before = entry.get("config")
        config_id = execution.get("authenticationConfig")
        if before is None:
            if config_id:
                changes.append(
                    Change(
                        f"- {where}: its config removed (it had none)",
                        lambda cid=config_id, w=where: kc.delete(
                            f"authentication/config/{quote(cid, safe='')}", f"config of {w}"
                        ),
                    )
                )
            continue
        if not config_id:
            changes.append(
                Change(
                    f"~ {where}: its config put back",
                    lambda eid=execution["id"], b=before, w=where: kc.post(
                        f"authentication/executions/{quote(eid, safe='')}/config",
                        {"alias": b["alias"], "config": b["config"]},
                        f"config of {w}",
                    ),
                )
            )
            continue
        live = kc.get(f"authentication/config/{quote(config_id, safe='')}") or {}
        if (live.get("config") or {}) != before["config"]:
            changes.append(
                Change(
                    f"~ {where}: its config put back",
                    lambda cid=config_id, b=before, w=where: kc.put(
                        f"authentication/config/{quote(cid, safe='')}",
                        {"id": cid, "alias": b["alias"], "config": b["config"]},
                        f"config of {w}",
                    ),
                )
            )
    return changes


def plan_forgot_password(kc: HardenKcadm, args: argparse.Namespace) -> Plan:
    """Step 2: report the realm's sender; change the switch and the sender fields when asked."""
    plan = Plan("2 - Forgot password and the realm's SMTP sender")
    realm = kc.get_realm()
    smtp = realm.get("smtpServer") or {}
    password_set = bool(smtp.get("password"))
    plan.notes.append(
        f"forgot-password link {on_off(realm.get('resetPasswordAllowed'))}; smtpServer host="
        f"{smtp.get('host') or '<none>'} port={smtp.get('port') or '<default>'} from="
        f"{smtp.get('from') or '<none>'} auth={smtp.get('auth')} password "
        f"{'set' if password_set else 'NOT set'}"
    )
    if realm.get("resetPasswordAllowed") and not (smtp.get("host") and smtp.get("from")):
        plan.notes.append(
            "WARNING: the link is offered but the realm has no sender, so a reset "
            "mail can never leave"
        )
    plan.notes.append(
        "The sender's own test is the console's Realm settings > Email > Test "
        "connection; it mails the admin who clicks it, so it cannot run here"
    )

    wanted = {"on": True, "off": False}.get(args.reset_password)
    if wanted is not None and realm.get("resetPasswordAllowed") != wanted:
        plan.changes.append(
            Change(
                f"~ forgot-password link: {on_off(realm.get('resetPasswordAllowed'))} -> {on_off(wanted)}",
                lambda: kc.write(
                    "update",
                    f"realms/{kc.realm}",
                    {"resetPasswordAllowed": wanted},
                    "Forgot password",
                ),
            )
        )

    desired = {
        key: value
        for key, value in {
            "host": args.smtp_host,
            "port": args.smtp_port,
            "from": args.smtp_from,
            "user": args.smtp_user,
            "starttls": args.smtp_starttls,
            "ssl": args.smtp_ssl,
        }.items()
        if value is not None
    }
    password = os.environ.get(args.smtp_password_env, "") if args.smtp_password_env else ""
    if args.smtp_password_env and not password:
        raise SystemExit(f"FATAL: ${args.smtp_password_env} is empty or unset")
    if desired or password:
        merged = {key: smtp[key] for key in SMTP_FIELDS if key in smtp}
        merged.update({key: str(value) for key, value in desired.items()})
        if desired.get("user") or password:
            merged["auth"] = "true"
        if password:
            merged["password"] = password
        elif smtp.get("password"):
            merged["password"] = KEEP_STORED_VALUE
        if (
            any(
                str(smtp.get(key)) != str(value)
                for key, value in merged.items()
                if key != "password"
            )
            or password
        ):
            shown = dict(desired)
            plan.changes.append(
                Change(
                    f"~ smtpServer: {shown}{' and a new password' if password else ''}",
                    lambda m=merged: kc.write(
                        "update", f"realms/{kc.realm}", {"smtpServer": m}, "the realm's SMTP sender"
                    ),
                )
            )
    return plan


def plan_session_windows(kc: HardenKcadm, args: argparse.Namespace) -> Plan:
    """Step 12: the four SSO windows of the chosen profile, and the client overrides above them."""
    windows = load_windows(args.windows)
    plan = Plan(f"12 - SSO session windows ('{args.windows}' of session-windows.json)")
    realm = kc.get_realm()
    diff = {key: value for key, value in windows.items() if realm.get(key) != value}
    for key, value in diff.items():
        plan.changes.append(Change(f"~ {key}: {realm.get(key)} -> {value}", lambda: None))
    if diff:
        plan.changes.append(
            Change(
                "  (one partial update of the realm)",
                lambda d=dict(diff): kc.write("update", f"realms/{kc.realm}", d, "session windows"),
            )
        )
    max_allowed = windows["ssoSessionMaxLifespan"]
    idle_allowed = windows["ssoSessionIdleTimeout"]
    if args.windows != "active":
        plan.notes.append(
            f"NOTE: scripts/provision-keycloak-realm.py reads the 'active' profile and "
            f"would plan to put the old windows back; make '{args.windows}' the "
            f"'active' profile in keycloak/session-windows.json in the same change"
        )
    try:
        clients = kc.get("clients", {"max": "1000"}) or []
    except KcadmError:
        clients = []
        plan.notes.append(
            "the clients could not be read (no view-clients/manage-clients): the "
            "client session overrides above the new windows were not checked"
        )
    for client in clients:
        attrs = client.get("attributes") or {}
        over = []
        for attr, limit in (
            ("client.session.max.lifespan", max_allowed),
            ("client.session.idle.timeout", idle_allowed),
        ):
            if attrs.get(attr) and int(attrs[attr]) > limit:
                over.append(f"{attr}={attrs[attr]} > {limit}")
        if over:
            plan.notes.append(
                f"REVIEW: client '{client.get('clientId')}' overrides above the realm "
                f"({', '.join(over)}); run scripts/provision-keycloak-realm.py, "
                f"which clamps the app and exchange clients"
            )
    return plan


def plan_admin_otp(kc: HardenKcadm, args: argparse.Namespace) -> Plan:
    """Step 11: the Admin OTP block in the browser copy and in the post-broker flow, and the bindings."""
    role = args.admin_role
    plan = Plan(f"11 - OTP for holders of the realm role '{role}'")
    realm = kc.get_realm()
    flows = flows_by_alias(kc)

    action = required_action(kc, TOTP_ACTION)
    if action is None or not action.get("enabled"):
        plan.changes.append(
            Change(
                f"+ required action {TOTP_ACTION}: "
                f"{'not registered' if action is None else 'disabled'} -> enabled",
                lambda: ensure_required_action(kc),
            )
        )
        plan.notes.append(
            "Without the required action an admin who has no OTP device yet is "
            "refused with 'credential setup required' instead of being asked to "
            "set one up"
        )

    if BROWSER_FLOW not in flows:
        plan.changes.append(
            Change(
                f"+ copy flow '{BROWSER_FLOW_BASE}' as '{BROWSER_FLOW}'",
                lambda: ensure_browser_copy(kc),
            )
        )
        browser_problems = [f"the block '{BROWSER_BLOCK}' does not exist yet"]
    else:
        forms_alias = forms_flow(kc)
        browser_problems = (
            block_problems(kc, browser_block(forms_alias), role)
            if forms_alias
            else [f"'{BROWSER_FLOW}' has no forms sub-flow"]
        )
    for problem in browser_problems:
        plan.changes.append(Change(f"+ browser flow: {problem}", lambda: None))
    if browser_problems:
        plan.changes.append(
            Change(
                "  (build or repair the Admin OTP block in the browser copy)",
                lambda: ensure_block(kc, browser_block(forms_flow(kc) or ""), role),
            )
        )
    if realm.get("browserFlow") != BROWSER_FLOW:
        plan.changes.append(
            Change(
                f"~ realm browserFlow: {realm.get('browserFlow')} -> {BROWSER_FLOW}",
                lambda: kc.write(
                    "update",
                    f"realms/{kc.realm}",
                    {"browserFlow": BROWSER_FLOW},
                    "bind the browser flow",
                ),
            )
        )

    idp_path = f"identity-provider/instances/{quote(args.idp_alias, safe='')}"
    try:
        idp = kc.get(idp_path)
    except KcadmError:
        idp = None
    pb_problems: list[str] = []
    if idp is None:
        plan.notes.append(
            f"identity provider '{args.idp_alias}' not found: the post-broker half "
            f"is skipped (a realm without Discord has no brokered login)"
        )
    else:
        if POST_BROKER_FLOW not in flows:
            plan.changes.append(
                Change(
                    f"+ top-level flow '{POST_BROKER_FLOW}'", lambda: ensure_post_broker_flow(kc)
                )
            )
        pb_problems = (
            block_problems(kc, post_broker_block(), role)
            if POST_BROKER_FLOW in flows
            else [f"the block '{POST_BROKER_BLOCK}' does not exist yet"]
        )
        for problem in pb_problems:
            plan.changes.append(Change(f"+ post-broker flow: {problem}", lambda: None))
        if pb_problems:
            plan.changes.append(
                Change(
                    "  (build or repair the Admin OTP block in the post-broker flow)",
                    lambda: ensure_block(kc, post_broker_block(), role),
                )
            )
        if idp.get("postBrokerLoginFlowAlias") != POST_BROKER_FLOW:
            plan.changes.append(
                Change(
                    f"~ identity provider '{args.idp_alias}' postBrokerLoginFlowAlias: "
                    f"{idp.get('postBrokerLoginFlowAlias') or '<none>'} -> {POST_BROKER_FLOW}",
                    lambda: kc.write(
                        "update",
                        idp_path,
                        {"postBrokerLoginFlowAlias": POST_BROKER_FLOW},
                        "bind the post-login flow",
                        merge=True,
                    ),
                )
            )
    reference_flows = [(BROWSER_FLOW, "browser flow")]
    if idp is not None:
        reference_flows.append((POST_BROKER_FLOW, "post-broker flow"))
    plan.changes += plan_otp_references(kc, reference_flows, bool(browser_problems or pb_problems))
    wanted = otp_reference()
    plan.notes.append(
        f"Every OTP Form of these flows names '{wanted[AMR_REFERENCE_KEY]}' for "
        f"{wanted[AMR_MAX_AGE_KEY]} s (the active SSO session maximum), so the access token's amr "
        f"claim proves the second factor for the whole session"
    )
    plan.notes.append(
        "Keep a second admin session open in another browser while this runs; "
        "after the bind an admin account cannot authenticate to kcadm any more"
    )
    return plan


def verify(kc: HardenKcadm, steps: set[str], args: argparse.Namespace) -> list[str]:
    """Re-read the realm and list everything that is not as the selected steps leave it."""
    problems: list[str] = []
    realm = kc.get_realm()
    if "2" in steps:
        wanted = {"on": True, "off": False}.get(args.reset_password)
        if wanted is not None and realm.get("resetPasswordAllowed") != wanted:
            problems.append(
                f"the forgot-password link is {on_off(realm.get('resetPasswordAllowed'))}"
            )
    if "12" in steps:
        for key, value in load_windows(args.windows).items():
            if realm.get(key) != value:
                problems.append(f"{key} is {realm.get(key)}, expected {value}")
    if "11" in steps:
        action = required_action(kc, TOTP_ACTION)
        if action is None or not action.get("enabled"):
            problems.append(f"required action {TOTP_ACTION} is missing or disabled")
        if realm.get("browserFlow") != BROWSER_FLOW:
            problems.append(f"browserFlow is {realm.get('browserFlow')}")
        forms_alias = forms_flow(kc)
        if forms_alias is None:
            problems.append(f"'{BROWSER_FLOW}' has no forms sub-flow")
        else:
            problems += [
                f"browser flow: {p}"
                for p in block_problems(kc, browser_block(forms_alias), args.admin_role)
            ]
        wanted = otp_reference()
        problems += [f"browser flow: {p}" for p in otp_reference_problems(kc, BROWSER_FLOW, wanted)]
        try:
            idp = kc.get(f"identity-provider/instances/{quote(args.idp_alias, safe='')}")
        except KcadmError:
            idp = None
        if idp is not None:
            if idp.get("postBrokerLoginFlowAlias") != POST_BROKER_FLOW:
                problems.append(
                    f"postBrokerLoginFlowAlias is {idp.get('postBrokerLoginFlowAlias')}"
                )
            problems += [
                f"post-broker flow: {p}"
                for p in block_problems(kc, post_broker_block(), args.admin_role)
            ]
            problems += [
                f"post-broker flow: {p}"
                for p in otp_reference_problems(kc, POST_BROKER_FLOW, wanted)
            ]
    return problems


def snapshot(kc: HardenKcadm, args: argparse.Namespace) -> dict:
    """The values this script can change, as they are now: the rollback basis."""
    realm = kc.get_realm()
    try:
        idp = kc.get(f"identity-provider/instances/{quote(args.idp_alias, safe='')}")
    except KcadmError:
        idp = None
    return {
        "realm": {
            key: realm.get(key) for key in ("resetPasswordAllowed", "browserFlow", *WINDOW_FIELDS)
        },
        "identityProvider": None
        if idp is None
        else {
            "alias": args.idp_alias,
            "postBrokerLoginFlowAlias": idp.get("postBrokerLoginFlowAlias"),
        },
        "otpReferences": otp_reference_snapshot(kc),
    }


def plan_rollback(kc: HardenKcadm, backup: dict, args: argparse.Namespace) -> list[Plan]:
    """Put every value of the rollback file back; flows the script created stay, unbound.

    The OTP Forms recorded in the file get their configs back; a file written before the script
    managed them lists none, and their configs stay.
    """
    plan = Plan("rollback - values from the rollback file")
    realm = kc.get_realm()
    wanted = {
        key: value
        for key, value in backup["realm"].items()
        if key != "smtpServer" and value is not None
    }
    diff = {key: value for key, value in wanted.items() if realm.get(key) != value}
    for key, value in diff.items():
        plan.changes.append(Change(f"~ {key}: {realm.get(key)} -> {value}", lambda: None))
    if diff:
        plan.changes.append(
            Change(
                "  (one partial update of the realm)",
                lambda d=dict(diff): kc.write(
                    "update", f"realms/{kc.realm}", d, "restore the realm values"
                ),
            )
        )
    idp_backup = backup.get("identityProvider")
    if idp_backup:
        live = kc.get(f"identity-provider/instances/{quote(idp_backup['alias'], safe='')}")
        if (
            live is not None
            and live.get("postBrokerLoginFlowAlias") != idp_backup["postBrokerLoginFlowAlias"]
        ):
            plan.changes.append(
                Change(
                    f"~ identity provider '{idp_backup['alias']}' postBrokerLoginFlowAlias: "
                    f"{live.get('postBrokerLoginFlowAlias') or '<none>'} -> "
                    f"{idp_backup['postBrokerLoginFlowAlias'] or '<none>'}",
                    lambda: kc.write(
                        "update",
                        f"identity-provider/instances/{quote(idp_backup['alias'], safe='')}",
                        {"postBrokerLoginFlowAlias": idp_backup["postBrokerLoginFlowAlias"] or ""},
                        "restore the post-login flow",
                        merge=True,
                    ),
                )
            )
    references = backup.get("otpReferences")
    if references is None:
        plan.notes.append(
            "The rollback file records no OTP Form configs: the amr references stay as they are"
        )
    else:
        plan.changes += rollback_otp_references(kc, references)
    plan.notes.append(
        f"The flows '{BROWSER_FLOW}' and '{POST_BROKER_FLOW}' are left in the realm, "
        f"unbound; delete them in the console when they are no longer wanted"
    )
    plan.notes.append("The SMTP sender is not restored (its password is masked in the file)")
    return [plan]


def run(kc: HardenKcadm, args: argparse.Namespace) -> int:
    """Plan, print, and with --apply write; returns the process exit code."""
    steps = set(args.step) if args.step else {"2", "11", "12"}
    if "all" in steps:
        steps = {"2", "11", "12"}
    if args.rollback:
        backup = json.loads(Path(args.rollback).read_text(encoding="utf-8"))
        plans = plan_rollback(kc, backup, args)
    else:
        builders = {"2": plan_forgot_password, "11": plan_admin_otp, "12": plan_session_windows}
        plans = [builders[step](kc, args) for step in ("2", "12", "11") if step in steps]

    total = 0
    for plan in plans:
        print(f"\n[step {plan.step}]")
        for note in plan.notes:
            print(f"  {note}")
        for change in plan.changes:
            print(f"  {change.label}")
        total += sum(1 for change in plan.changes if not change.label.startswith("  "))
    if total == 0:
        print("\nNo changes: the selected steps are in shape.")
        return 0
    if not args.apply:
        print(f"\n[dry-run] {total} change(s) planned; nothing was written. Re-run with --apply.")
        return 2

    if not args.rollback:
        if Path(args.backup_file).exists():
            print(
                f"\nKeeping the existing rollback file {args.backup_file}: it holds the values "
                f"from before the first run."
            )
        else:
            Path(args.backup_file).write_text(
                json.dumps(snapshot(kc, args), indent=2, sort_keys=True), encoding="utf-8"
            )
            os.chmod(args.backup_file, stat.S_IRUSR | stat.S_IWUSR)
            print(f"\nRollback file written: {args.backup_file}")
    kc.dry_run = False
    print("\n[apply]")
    for plan in plans:
        for change in plan.changes:
            change.apply()

    if args.rollback:
        print("\n[done] rollback applied.")
        return 0
    print("\n[verify]")
    problems = verify(kc, steps, args)
    if problems:
        for problem in problems:
            print(f"  PROBLEM: {problem}")
        return 1
    print("  the selected steps are in shape")
    return 0


class FakeKeycloak:
    """An in-memory realm that answers the kcadm shapes this script emits, for --selftest."""

    def __init__(self) -> None:
        self.realm = {
            "realm": "basetool",
            "resetPasswordAllowed": True,
            "browserFlow": "browser",
            "ssoSessionIdleTimeout": 2592000,
            "ssoSessionMaxLifespan": 15552000,
            "ssoSessionIdleTimeoutRememberMe": 2592000,
            "ssoSessionMaxLifespanRememberMe": 15552000,
            "smtpServer": {
                "host": "smtp.test",
                "from": "noreply@test",
                "password": KEEP_STORED_VALUE,
            },
        }
        self.flows: dict[str, list[dict]] = {"browser": []}
        self.configs: dict[str, dict] = {}
        self.required_actions: dict[str, dict] = {}
        self.idp = {
            "alias": "discord",
            "providerId": "oidc",
            "enabled": True,
            "postBrokerLoginFlowAlias": "",
        }
        self.clients = [
            {
                "clientId": "basetool-android",
                "attributes": {"client.session.max.lifespan": "15552000"},
            }
        ]
        self.counter = 0
        self.writes: list[str] = []

    def next_id(self) -> str:
        """A fresh id."""
        self.counter += 1
        return f"id-{self.counter}"

    def execution_by_id(self, execution_id: str) -> dict:
        """Find an execution in any flow."""
        for executions in self.flows.values():
            for execution in executions:
                if execution["id"] == execution_id:
                    return execution
        raise KcadmError(f"no execution {execution_id}")

    def flow_of(self, execution_id: str) -> str:
        """The alias of the flow that holds an execution."""
        for alias, executions in self.flows.items():
            if any(execution["id"] == execution_id for execution in executions):
                return alias
        raise KcadmError(f"no execution {execution_id}")

    def next_priority(self, alias: str) -> int:
        """The priority Keycloak 26 gives a new entry: one above the last, 0 in an empty flow."""
        return max((e["priority"] for e in self.flows[alias]), default=-1) + 1

    def resort(self, alias: str) -> None:
        """Order a flow's entries as Keycloak lists them: by priority, ties in stored order."""
        self.flows[alias].sort(key=lambda execution: execution["priority"])

    def move_first(self, alias: str, name: str) -> None:
        """Give one entry a priority below every other of its flow, as a hand edit could."""
        entry = next(e for e in self.flows[alias] if e.get("displayName") == name)
        entry["priority"] = min(e["priority"] for e in self.flows[alias]) - 1
        self.resort(alias)

    def flattened(self, alias: str, level: int = 0) -> list[dict]:
        """A flow's executions as Keycloak lists them: a sub-flow's own follow it, one level deeper."""
        out = []
        for execution in self.flows[alias]:
            out.append({**execution, "level": level})
            if execution.get("authenticationFlow") and execution["displayName"] in self.flows:
                out += self.flattened(execution["displayName"], level + 1)
        return out

    def otp_configs(self) -> list[dict | None]:
        """The config of each OTP Form of the two flows, in listing order; None where it has none."""
        return [
            self.configs[execution["authenticationConfig"]]["config"]
            if execution.get("authenticationConfig")
            else None
            for alias in (BROWSER_FLOW, POST_BROKER_FLOW)
            if alias in self.flows
            for execution in self.flattened(alias)
            if execution.get("providerId") == OTP_PROVIDER
        ]

    def otp_form(self, parent: str) -> dict:
        """The OTP Form among the direct entries of one flow."""
        return next(e for e in self.flows[parent] if e.get("providerId") == OTP_PROVIDER)

    def drop_config(self, execution: dict) -> None:
        """Remove an execution's config the way Keycloak's delete does: the reference goes too."""
        del self.configs[execution.pop("authenticationConfig")]

    def brokered_login(self, flow: str, is_admin: bool) -> str:
        """How Keycloak 26.8 ends a top-level flow of this realm: 'allowed', 'otp' or 'failed'.

        Mirrors DefaultAuthenticationFlow.processFlow: REQUIRED and CONDITIONAL entries are the
        required list, a CONDITIONAL sub-flow whose role condition does not hold is dropped from it,
        ALTERNATIVE entries are ignored beside a non-empty required list, and a flow with nothing
        left that succeeded fails.
        """
        entries = [entry for entry in self.flows[flow] if entry.get("requirement") != "DISABLED"]
        required = [
            entry for entry in entries if entry["requirement"] in ("REQUIRED", "CONDITIONAL")
        ]
        alternatives = (
            []
            if required
            else [entry for entry in entries if entry["requirement"] == "ALTERNATIVE"]
        )
        outcomes = []
        for entry in required:
            if entry["requirement"] == "CONDITIONAL":
                if not is_admin:
                    continue
                outcomes.append("otp")
            elif entry.get("providerId") == ALLOW_PROVIDER:
                outcomes.append("allowed")
            else:
                outcomes.append("failed")
        if not outcomes:
            allowed = any(entry.get("providerId") == ALLOW_PROVIDER for entry in alternatives)
            return "allowed" if allowed else "failed"
        if "failed" in outcomes:
            return "failed"
        return "otp" if "otp" in outcomes else "allowed"


class FakeKcadm(HardenKcadm):
    """HardenKcadm over a FakeKeycloak; counts writes so dry runs can be shown to write nothing."""

    def __init__(self, fake: FakeKeycloak, dry_run: bool):
        super().__init__([], "basetool", dry_run)
        self.fake = fake

    def get_realm(self) -> dict:
        return json.loads(json.dumps(self.fake.realm))

    def get(self, path: str, query: dict[str, str] | None = None):
        fake = self.fake
        path = unquote(path)
        if path == "authentication/flows":
            return [{"alias": alias, "id": alias} for alias in fake.flows]
        if path.startswith("authentication/flows/") and path.endswith("/executions"):
            alias = path[len("authentication/flows/") : -len("/executions")]
            if alias not in fake.flows:
                raise KcadmError(f"no flow {alias}")
            return json.loads(json.dumps(fake.flattened(alias)))
        if path.startswith("authentication/config/"):
            config_id = path.rsplit("/", 1)[1]
            if config_id not in fake.configs:
                raise KcadmError(f"no config {config_id}")
            return json.loads(json.dumps(fake.configs[config_id]))
        if path.startswith("authentication/required-actions/"):
            alias = path.rsplit("/", 1)[1]
            if alias not in fake.required_actions:
                raise KcadmError(f"no required action {alias}")
            return dict(fake.required_actions[alias])
        if path == "clients":
            return fake.clients
        if path.startswith("identity-provider/instances/"):
            return dict(fake.idp)
        raise KcadmError(f"stub: unexpected get {path}")

    def write(self, verb: str, path: str, payload, what: str, merge: bool = False) -> None:
        path = unquote(path)
        if self.dry_run:
            print(f"  [dry-run] {verb} {path} - {what}")
            return
        fake = self.fake
        fake.writes.append(f"{verb} {path}")
        if verb == "update" and path == "realms/basetool":
            fake.realm.update(payload)
        elif verb == "update" and path.startswith("identity-provider/instances/"):
            if not merge and not payload.get("providerId"):
                raise KcadmError(
                    f"exit 1: Invalid identity provider id [{payload.get('providerId')}]"
                )
            fake.idp.update(payload)
        elif verb == "create" and path == "authentication/flows/browser/copy":
            alias = payload["newName"]
            fake.flows[alias] = [
                {
                    "id": fake.next_id(),
                    "displayName": f"{alias} forms",
                    "authenticationFlow": True,
                    "requirement": "ALTERNATIVE",
                    "priority": 30,
                }
            ]
            fake.flows[f"{alias} forms"] = [
                {
                    "id": fake.next_id(),
                    "displayName": "Username Password Form",
                    "providerId": "auth-username-password-form",
                    "requirement": "REQUIRED",
                    "priority": 10,
                },
                {
                    "id": fake.next_id(),
                    "displayName": f"{alias} Browser - Conditional 2FA",
                    "authenticationFlow": True,
                    "requirement": "CONDITIONAL",
                    "priority": 20,
                },
            ]
            fake.flows[f"{alias} Browser - Conditional 2FA"] = [
                {
                    "id": fake.next_id(),
                    "displayName": "Condition - user configured",
                    "providerId": "conditional-user-configured",
                    "requirement": "REQUIRED",
                    "priority": 10,
                },
                {
                    "id": fake.next_id(),
                    "displayName": "OTP Form",
                    "providerId": OTP_PROVIDER,
                    "requirement": "ALTERNATIVE",
                    "priority": 20,
                },
            ]
        elif verb == "create" and path == "authentication/register-required-action":
            fake.required_actions[payload["providerId"]] = {
                "alias": payload["providerId"],
                "enabled": True,
            }
        elif verb == "update" and path.startswith("authentication/required-actions/"):
            if not merge and not payload.get("alias"):
                raise KcadmError(
                    "the update body names no alias; the server rebuilds the required "
                    "action from it and would blank its name and alias"
                )
            fake.required_actions[path.rsplit("/", 1)[1]].update(payload)
        elif verb == "create" and path.endswith("/lower-priority"):
            execution_id = path.split("/")[2]
            alias = fake.flow_of(execution_id)
            entries = fake.flows[alias]
            index = [entry["id"] for entry in entries].index(execution_id)
            if index < len(entries) - 1:
                current, following = entries[index], entries[index + 1]
                current["priority"], following["priority"] = (
                    following["priority"],
                    current["priority"],
                )
                fake.resort(alias)
        elif verb == "create" and path == "authentication/flows":
            fake.flows[payload["alias"]] = []
        elif verb == "create" and path.endswith("/executions/flow"):
            parent = path[len("authentication/flows/") : -len("/executions/flow")]
            fake.flows[parent].append(
                {
                    "id": fake.next_id(),
                    "displayName": payload["alias"],
                    "authenticationFlow": True,
                    "requirement": "DISABLED",
                    "priority": fake.next_priority(parent),
                }
            )
            fake.flows[payload["alias"]] = []
        elif verb == "create" and path.endswith("/executions/execution"):
            parent = path[len("authentication/flows/") : -len("/executions/execution")]
            fake.flows[parent].append(
                {
                    "id": fake.next_id(),
                    "providerId": payload["provider"],
                    "displayName": payload["provider"],
                    "requirement": "DISABLED",
                    "priority": fake.next_priority(parent),
                }
            )
        elif verb == "create" and path.endswith("/config"):
            execution = fake.execution_by_id(path.split("/")[2])
            if any(config.get("alias") == payload.get("alias") for config in fake.configs.values()):
                raise KcadmError(
                    f"exit 1: Authentication execution configuration {payload.get('alias')} "
                    f"already exists"
                )
            config_id = fake.next_id()
            fake.configs[config_id] = {"id": config_id, **payload}
            execution["authenticationConfig"] = config_id
        else:
            raise KcadmError(f"stub: unexpected write {verb} {path}")
        print(f"  {verb} {path} - {what}")

    def delete(self, path: str, what: str, payload=None) -> None:
        path = unquote(path)
        if self.dry_run:
            print(f"  [dry-run] delete {path} - {what}")
            return
        fake = self.fake
        fake.writes.append(f"delete {path}")
        config_id = path.rsplit("/", 1)[1]
        if not path.startswith("authentication/config/") or config_id not in fake.configs:
            raise KcadmError(f"stub: unexpected delete {path}")
        for executions in fake.flows.values():
            for execution in executions:
                if execution.get("authenticationConfig") == config_id:
                    del execution["authenticationConfig"]
        del fake.configs[config_id]
        print(f"  delete {path} - {what}")

    def put(self, path: str, payload: dict, what: str) -> None:
        path = unquote(path)
        if self.dry_run:
            print(f"  [dry-run] update {path} - {what}")
            return
        self.fake.writes.append(f"put {path}")
        if path.startswith("authentication/config/"):
            self.fake.configs[path.rsplit("/", 1)[1]].update(payload)
        else:
            execution = self.fake.execution_by_id(payload["id"])
            execution["requirement"] = payload["requirement"]
            execution["priority"] = payload.get("priority", 0)
            self.fake.resort(self.fake.flow_of(payload["id"]))
        print(f"  update {path} - {what}")


def selftest() -> int:
    """Run the plan, apply, idempotence and rollback paths against the in-memory realm."""
    failures: list[str] = []

    def check(condition: bool, message: str) -> None:
        print(f"  {'ok  ' if condition else 'FAIL'} {message}")
        if not condition:
            failures.append(message)

    def arguments(*extra: str) -> argparse.Namespace:
        return build_parser().parse_args(["--backup-file", str(backup_path), *extra])

    backup_path = Path(tempfile.mkdtemp()) / "before.json"

    print("dry run writes nothing and plans every step")
    fake = FakeKeycloak()
    code = run(
        FakeKcadm(fake, dry_run=True), arguments("--windows", "proposal", "--reset-password", "off")
    )
    check(code == 2, "a dry run with work to do exits 2")
    check(fake.writes == [], "a dry run sends no write")
    check(not backup_path.exists(), "a dry run writes no rollback file")

    print("apply builds the flows, binds them and verifies")
    code = run(
        FakeKcadm(fake, dry_run=True),
        arguments("--apply", "--windows", "proposal", "--reset-password", "off"),
    )
    check(code == 0, "apply exits 0 after the verify")
    check(fake.realm["browserFlow"] == BROWSER_FLOW, "the browser flow is bound")
    check(fake.realm["ssoSessionMaxLifespan"] == 7776000, "the session maximum is the proposal's")
    check(fake.realm["resetPasswordAllowed"] is False, "Forgot password is off")
    check(
        fake.idp["postBrokerLoginFlowAlias"] == POST_BROKER_FLOW,
        "the Discord provider runs the post-broker flow",
    )
    condition = find_provider(fake.flows[BROWSER_BLOCK], ROLE_PROVIDER)
    check(
        condition is not None
        and fake.configs[condition["authenticationConfig"]]["config"]["condUserRole"] == "Admin",
        "the condition names the Admin realm role",
    )
    credential = find_provider(fake.flows[BROWSER_BLOCK], CREDENTIAL_PROVIDER)
    check(
        credential is not None
        and fake.configs[credential["authenticationConfig"]]["config"]
        == {"credentials": "otp", "included": "false"},
        "the browser block runs only while no OTP was presented in this login",
    )
    check(
        find_provider(fake.flows[POST_BROKER_BLOCK], CREDENTIAL_PROVIDER) is None,
        "the post-broker block has no such condition: nothing asked for an OTP before it",
    )
    check(
        find_provider(fake.flows[BROWSER_BLOCK], OTP_PROVIDER)["requirement"] == "REQUIRED",
        "the OTP form is required",
    )
    check(
        backup_path.exists()
        and json.loads(backup_path.read_text())["realm"]["browserFlow"] == "browser",
        "the rollback file holds the values from before",
    )
    check(
        fake.required_actions.get(TOTP_ACTION, {}).get("enabled") is True,
        "Configure OTP is registered and enabled",
    )
    allow = find_provider(fake.flows[POST_BROKER_FLOW], ALLOW_PROVIDER)
    check(
        allow is not None and allow["requirement"] == "REQUIRED",
        "the post-broker flow carries a required 'Allow access'",
    )
    check(
        fake.flows[POST_BROKER_FLOW][-1]["displayName"] == POST_BROKER_BLOCK,
        "the Admin OTP block stays the last entry of the post-broker flow",
    )
    check(
        fake.brokered_login(POST_BROKER_FLOW, is_admin=False) == "allowed",
        "a brokered login of a member completes",
    )
    check(
        fake.brokered_login(POST_BROKER_FLOW, is_admin=True) == "otp",
        "a brokered login of an admin is asked for the code",
    )
    wanted = otp_reference()
    check(
        fake.otp_configs() == [wanted, wanted, wanted],
        "every OTP Form of both flows, the built-in one two levels down included, names otp",
    )
    check(
        wanted[AMR_MAX_AGE_KEY] == str(load_windows("active")["ssoSessionMaxLifespan"])
        and wanted[AMR_MAX_AGE_KEY] != str(load_windows("proposal")["ssoSessionMaxLifespan"]),
        "the reference lasts the active SSO session maximum, whatever --windows step 12 applies",
    )

    print("a second run finds nothing to do")
    writes_before = len(fake.writes)
    code = run(
        FakeKcadm(fake, dry_run=True), arguments("--windows", "proposal", "--reset-password", "off")
    )
    check(
        code == 0 and len(fake.writes) == writes_before,
        "the second plan is empty and writes nothing",
    )

    print("a broken block is repaired, not duplicated")
    fake.execution_by_id(find_provider(fake.flows[BROWSER_BLOCK], OTP_PROVIDER)["id"])[
        "requirement"
    ] = "DISABLED"
    code = run(
        FakeKcadm(fake, dry_run=True),
        arguments("--apply", "--windows", "proposal", "--reset-password", "off"),
    )
    check(
        code == 0 and len(fake.flows[BROWSER_BLOCK]) == 3,
        "the OTP form is required again and nothing was added twice",
    )
    check(
        len({entry["priority"] for entry in fake.flows[BROWSER_BLOCK]}) == 3,
        "a requirement change keeps the entry's priority, so no two entries of the block tie",
    )

    print("a block tied with 'Allow access' is given a priority of its own")
    pb = fake.flows[POST_BROKER_FLOW]
    pb[-1]["priority"] = pb[0]["priority"]
    code = run(
        FakeKcadm(fake, dry_run=True), arguments("--windows", "proposal", "--reset-password", "off")
    )
    check(code == 2, "a dry run reports the tie, though the block is listed last")
    code = run(
        FakeKcadm(fake, dry_run=True),
        arguments("--apply", "--windows", "proposal", "--reset-password", "off"),
    )
    check(
        code == 0
        and pb[-1]["displayName"] == POST_BROKER_BLOCK
        and pb[-1]["priority"] > pb[0]["priority"],
        "apply puts the block above 'Allow access'",
    )

    print("a block that moved in front of the second-factor step is moved back")
    forms = fake.flows[f"{BROWSER_FLOW} forms"]
    check(forms[-1]["displayName"] == BROWSER_BLOCK, "the block starts behind the other entries")
    fake.move_first(f"{BROWSER_FLOW} forms", BROWSER_BLOCK)
    code = run(
        FakeKcadm(fake, dry_run=True), arguments("--windows", "proposal", "--reset-password", "off")
    )
    check(code == 2, "a dry run reports the misplaced block")
    code = run(
        FakeKcadm(fake, dry_run=True),
        arguments("--apply", "--windows", "proposal", "--reset-password", "off"),
    )
    check(
        code == 0 and forms[-1]["displayName"] == BROWSER_BLOCK, "apply moves it back behind them"
    )

    print("a post-broker flow without 'Allow access' is repaired")
    pb = fake.flows[POST_BROKER_FLOW]
    pb.remove(find_provider(pb, ALLOW_PROVIDER))
    check(
        fake.brokered_login(POST_BROKER_FLOW, is_admin=False) == "failed",
        "without it a brokered login of a member fails",
    )
    code = run(
        FakeKcadm(fake, dry_run=True), arguments("--windows", "proposal", "--reset-password", "off")
    )
    check(code == 2, "a dry run reports the missing step")
    code = run(
        FakeKcadm(fake, dry_run=True),
        arguments("--apply", "--windows", "proposal", "--reset-password", "off"),
    )
    check(
        code == 0
        and fake.brokered_login(POST_BROKER_FLOW, is_admin=False) == "allowed"
        and fake.brokered_login(POST_BROKER_FLOW, is_admin=True) == "otp"
        and pb[-1]["displayName"] == POST_BROKER_BLOCK,
        "apply adds it in front of the block; members pass, admins are asked for the code",
    )

    print("a missing or wrong amr reference is repaired in place")
    block_otp = fake.otp_form(BROWSER_BLOCK)
    builtin_otp = fake.otp_form(f"{BROWSER_FLOW} Browser - Conditional 2FA")
    broker_otp = fake.otp_form(POST_BROKER_BLOCK)

    def form_config(execution: dict) -> dict | None:
        config_id = execution.get("authenticationConfig")
        return fake.configs[config_id]["config"] if config_id else None

    form_config(block_otp)[AMR_MAX_AGE_KEY] = "60"
    fake.configs[builtin_otp["authenticationConfig"]]["config"] = {
        **wanted,
        AMR_REFERENCE_KEY: "pwd",
        "kept.key": "kept",
    }
    fake.drop_config(broker_otp)
    kept_ids = (block_otp["authenticationConfig"], builtin_otp["authenticationConfig"])
    writes_before = len(fake.writes)
    with contextlib.redirect_stdout(io.StringIO()) as printed:
        code = run(
            FakeKcadm(fake, dry_run=True),
            arguments("--windows", "proposal", "--reset-password", "off"),
        )
    check(
        code == 2 and len(fake.writes) == writes_before,
        "a dry run reports the drifted references and writes nothing",
    )
    check(
        f"'{BROWSER_BLOCK}' names otp for 60 s" in printed.getvalue()
        and "names pwd for" in printed.getvalue()
        and f"'{POST_BROKER_BLOCK}' has no amr reference" in printed.getvalue(),
        "the plan names each OTP Form and what its config says",
    )
    code = run(
        FakeKcadm(fake, dry_run=True),
        arguments("--apply", "--windows", "proposal", "--reset-password", "off"),
    )
    check(
        code == 0
        and form_config(block_otp) == wanted
        and block_otp["authenticationConfig"] == kept_ids[0],
        "a wrong max age is corrected in the same config",
    )
    check(
        form_config(builtin_otp) == {**wanted, "kept.key": "kept"}
        and builtin_otp["authenticationConfig"] == kept_ids[1],
        "a wrong reference is corrected and the config's other keys stay",
    )
    check(form_config(broker_otp) == wanted, "a missing config is created again")
    code = run(
        FakeKcadm(fake, dry_run=True), arguments("--windows", "proposal", "--reset-password", "off")
    )
    check(code == 0, "the repaired realm plans nothing")

    print("rollback puts the bound values back and deletes nothing")
    code = run(FakeKcadm(fake, dry_run=True), arguments("--apply", "--rollback", str(backup_path)))
    check(
        code == 0 and fake.realm["browserFlow"] == "browser",
        "the built-in browser flow is bound again",
    )
    check(fake.realm["ssoSessionMaxLifespan"] == 15552000, "the session maximum is back")
    check(fake.idp["postBrokerLoginFlowAlias"] == "", "the post-login flow is unbound")
    check(
        BROWSER_FLOW in fake.flows and POST_BROKER_FLOW in fake.flows,
        "the created flows are left in place",
    )
    check(
        fake.otp_configs() == [form_config(builtin_otp), wanted, wanted],
        "the OTP Forms of the flows the run created keep their references",
    )

    print("a rollback puts the OTP Forms' configs back as the run found them")
    fake = FakeKeycloak()
    backup_path = Path(tempfile.mkdtemp()) / "built.json"
    run(FakeKcadm(fake, dry_run=True), arguments("--apply", "--step", "11"))
    block_otp = fake.otp_form(BROWSER_BLOCK)
    builtin_otp = fake.otp_form(f"{BROWSER_FLOW} Browser - Conditional 2FA")
    broker_otp = fake.otp_form(POST_BROKER_BLOCK)
    fake.drop_config(block_otp)
    fake.drop_config(broker_otp)
    earlier = {AMR_REFERENCE_KEY: "pwd", AMR_MAX_AGE_KEY: "60"}
    fake.configs[builtin_otp["authenticationConfig"]]["config"] = dict(earlier)
    backup_path = backup_path.with_name("amr.json")
    code = run(FakeKcadm(fake, dry_run=True), arguments("--apply", "--step", "11"))
    check(
        code == 0 and fake.otp_configs() == [wanted, wanted, wanted],
        "a run on a realm whose flows were built earlier sets every reference",
    )
    check(
        len(json.loads(backup_path.read_text(encoding="utf-8"))["otpReferences"]) == 3,
        "its rollback file records the three OTP Forms",
    )
    code = run(FakeKcadm(fake, dry_run=True), arguments("--apply", "--rollback", str(backup_path)))
    check(
        code == 0 and form_config(block_otp) is None and form_config(broker_otp) is None,
        "the rollback removes the configs the run created",
    )
    check(form_config(builtin_otp) == earlier, "and puts the changed config back")
    check(fake.realm["browserFlow"] == BROWSER_FLOW, "the flow bound before the run stays bound")
    code = run(FakeKcadm(fake, dry_run=True), arguments("--rollback", str(backup_path)))
    check(code == 0, "a second rollback finds nothing to put back")
    run(FakeKcadm(fake, dry_run=True), arguments("--apply", "--step", "11"))
    legacy = json.loads(backup_path.read_text(encoding="utf-8"))
    legacy.pop("otpReferences")
    legacy_path = backup_path.with_name("legacy.json")
    legacy_path.write_text(json.dumps(legacy), encoding="utf-8")
    code = run(FakeKcadm(fake, dry_run=True), arguments("--apply", "--rollback", str(legacy_path)))
    check(
        code == 0 and fake.otp_configs() == [wanted, wanted, wanted],
        "a rollback file without OTP Form configs leaves the references alone",
    )

    print("the active windows are the provisioner's")
    spec = importlib.util.spec_from_file_location(
        "provision_keycloak_realm", SCRIPT_DIR / "provision-keycloak-realm.py"
    )
    provisioner = importlib.util.module_from_spec(spec)
    sys.modules["provision_keycloak_realm"] = provisioner
    spec.loader.exec_module(provisioner)
    active = load_windows("active")
    check(
        provisioner.REALM_SETTINGS["ssoSessionIdleTimeout"] == active["ssoSessionIdleTimeout"]
        and provisioner.REALM_SETTINGS["ssoSessionMaxLifespan"] == active["ssoSessionMaxLifespan"],
        "the provisioner reads the same file",
    )

    print("a missing Discord provider skips the post-broker half")
    fake = FakeKeycloak()
    kc = FakeKcadm(fake, dry_run=True)
    kc.get = lambda path, query=None, _orig=kc.get: (
        (_ for _ in ()).throw(KcadmError("404"))
        if path.startswith("identity-provider/")
        else _orig(path, query)
    )
    code = run(kc, arguments("--apply", "--step", "11"))
    check(
        code == 0 and POST_BROKER_FLOW not in fake.flows,
        "no post-broker flow is created without the provider",
    )

    print("the identity provider and the required action are updated in merge mode")
    sent: list[list[str]] = []
    recorder = HardenKcadm(["kcadm"], "basetool", dry_run=False)
    recorder._run = lambda argv, stdin=None: sent.append(argv) or ""
    recorder.write("update", "identity-provider/instances/discord", {"x": 1}, "idp", merge=True)
    recorder.write("update", "realms/basetool", {"x": 1}, "realm")
    check(
        sent[0]
        == ["update", "identity-provider/instances/discord", "-r", "basetool", "-m", "-f", "-"],
        "an identity-provider update sends -m before -f",
    )
    check(
        sent[1] == ["update", "realms/basetool", "-r", "basetool", "-f", "-"],
        "a realm update stays a plain -f body",
    )
    fake = FakeKeycloak()
    refused = False
    try:
        FakeKcadm(fake, dry_run=False).write(
            "update",
            "identity-provider/instances/discord",
            {"postBrokerLoginFlowAlias": "x"},
            "unmerged",
        )
    except KcadmError as error:
        refused = "Invalid identity provider id [None]" in str(error)
    check(refused, "the fake refuses an unmerged identity-provider body without providerId")

    print("a bound Discord provider keeps its identity and is restored to its earlier flow")
    fake = FakeKeycloak()
    fake.idp["postBrokerLoginFlowAlias"] = "earlier-flow"
    fake.required_actions[TOTP_ACTION] = {
        "alias": TOTP_ACTION,
        "name": "Configure OTP",
        "enabled": False,
    }
    backup_path = Path(tempfile.mkdtemp()) / "earlier.json"
    code = run(FakeKcadm(fake, dry_run=True), arguments("--apply", "--step", "11"))
    check(
        code == 0 and fake.idp["postBrokerLoginFlowAlias"] == POST_BROKER_FLOW,
        "the bind replaces a flow that was bound before",
    )
    check(
        fake.idp["providerId"] == "oidc" and fake.idp["alias"] == "discord",
        "the bind leaves the provider's id and alias alone",
    )
    check(
        fake.required_actions[TOTP_ACTION]["enabled"] is True
        and fake.required_actions[TOTP_ACTION]["name"] == "Configure OTP",
        "a disabled Configure OTP is enabled without losing its name",
    )
    writes_before = len(fake.writes)
    code = run(FakeKcadm(fake, dry_run=True), arguments("--step", "11"))
    check(
        code == 0 and len(fake.writes) == writes_before,
        "with the provider already bound nothing is planned",
    )
    code = run(FakeKcadm(fake, dry_run=True), arguments("--apply", "--rollback", str(backup_path)))
    check(
        code == 0
        and fake.idp["postBrokerLoginFlowAlias"] == "earlier-flow"
        and fake.idp["providerId"] == "oidc",
        "the rollback restores the earlier flow and leaves the provider's id alone",
    )

    print(
        f"\n{'selftest FAILED: ' + str(len(failures)) + ' check(s)' if failures else 'selftest passed'}"
    )
    return 1 if failures else 0


def build_parser() -> argparse.ArgumentParser:
    """The command line."""
    parser = argparse.ArgumentParser(description=(__doc__ or "").split("\n")[0])
    parser.add_argument("--realm", default="basetool")
    parser.add_argument("--container", default="keycloak")
    parser.add_argument(
        "--kcadm-command", help="override the kcadm invocation (a quoted command line)"
    )
    parser.add_argument(
        "--step",
        action="append",
        choices=["2", "11", "12", "all"],
        help="a step to run; repeatable; default: all three",
    )
    parser.add_argument("--apply", action="store_true", help="write; without it nothing is written")
    parser.add_argument(
        "--backup-file",
        default="keycloak-hardening.before.json",
        help="where --apply writes the rollback file (mode 0600)",
    )
    parser.add_argument("--rollback", metavar="FILE", help="put the values of a rollback file back")
    parser.add_argument(
        "--windows",
        choices=["active", "proposal"],
        default="active",
        help="which profile of keycloak/session-windows.json step 12 applies",
    )
    parser.add_argument("--reset-password", choices=["leave", "on", "off"], default="leave")
    parser.add_argument("--smtp-host")
    parser.add_argument("--smtp-port", type=int)
    parser.add_argument("--smtp-from")
    parser.add_argument("--smtp-user")
    parser.add_argument("--smtp-starttls", choices=["true", "false"])
    parser.add_argument("--smtp-ssl", choices=["true", "false"])
    parser.add_argument(
        "--smtp-password-env",
        metavar="VAR",
        help="name of an environment variable holding the SMTP password; never printed",
    )
    parser.add_argument("--admin-role", default=ADMIN_ROLE)
    parser.add_argument("--idp-alias", default=IDP_ALIAS)
    parser.add_argument(
        "--selftest", action="store_true", help="run the in-memory self-test and exit"
    )
    return parser


def main() -> int:
    """Entry point."""
    args = build_parser().parse_args()
    if args.selftest:
        return selftest()
    prefix = (
        shlex.split(args.kcadm_command)
        if args.kcadm_command
        else ["docker", "exec", "-i", args.container, "/opt/keycloak/bin/kcadm.sh"]
    )
    kc = HardenKcadm(prefix, args.realm, dry_run=not args.apply)
    try:
        return run(kc, args)
    except KcadmError as error:
        print(f"\nFAILED: {error}", file=sys.stderr)
        print(
            "Nothing was deleted. Fix the cause and re-run: the script is idempotent; the "
            "rollback file (if --apply got that far) holds the values from before.",
            file=sys.stderr,
        )
        return 1


if __name__ == "__main__":
    sys.exit(main())
