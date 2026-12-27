#!/usr/bin/env python3
#
# Profit Basetool - squadron-management web app.
# Copyright (C) 2026 Lucas Greuloch
#
# SPDX-License-Identifier: GPL-3.0-only

from __future__ import annotations

import argparse
import importlib.util
import json
import os
import re
import shlex
import sys
from collections.abc import Callable
from dataclasses import dataclass, field
from pathlib import Path


def _load_kcadm():
    """Import scripts/keycloak_kcadm.py by path, so the script runs from any working directory."""
    path = Path(__file__).resolve().with_name("keycloak_kcadm.py")
    spec = importlib.util.spec_from_file_location("keycloak_kcadm", path)
    if spec is None or spec.loader is None:
        raise SystemExit(f"FATAL: cannot load the kcadm wrapper from {path}")
    module = importlib.util.module_from_spec(spec)
    spec.loader.exec_module(module)
    return module


kcadm = _load_kcadm()
KcadmError = kcadm.KcadmError

RETIRED_APPLICATION_ROLES = ["KRT Member", "Bank Employee", "Bank Management"]
RETIRED_APPLICATION_ROLES_REASON = "held in the Basetool's user_roles, ADR-0355"
# The admin-OTP sub-flows (harden-keycloak-realm.py) condition on this realm role; the Basetool
# never reads it, and its assignments are kept in step with user_roles by hand (REQ-SEC-082).
ADMIN_OTP_ROLE = "Admin"
ROLES_SCOPE = "roles"

GRAFANA_ADMIN_ROLE = "grafana-admin"
GRAFANA_ROLES_CLAIM = "grafana_roles"

RETIRED_REALM_ROLE = "Officer"
RETIRED_ROLE_REASON = "retired with the OFFICER role, ADR-0300"

RETIRED_CLIENT_ID = "basetool-android"
RETIRED_DPOP_PROFILE = "krt-mobile-dpop"
RETIRED_DPOP_POLICY = "krt-mobile-dpop-policy"
RETIRED_REASON = "retired with the Android app, ADR-0268"

BUILTIN_CLIENTS = frozenset(
    {
        "account",
        "account-console",
        "admin-cli",
        "broker",
        "realm-management",
        "security-admin-console",
    }
)

SEED_CLIENT_ID = "basetool-seed"
PRODUCTION_HOST_MARKERS = ("profit-base.online", "krt-profit.de")

# Emits the `amr` reference of every completed execution whose authenticator config names one; the
# OTP Forms of harden-keycloak-realm.py step 11 name `otp` (REQ-SEC-082). Access token only.
AMR_MAPPER = {
    "name": "amr",
    "protocolMapper": "oidc-amr-mapper",
    "config": {
        "access.token.claim": "true",
        "id.token.claim": "false",
        "lightweight.claim": "false",
    },
}
# `amr: ["otp"]` without any login step behind it, for clients whose sign-in cannot present an OTP:
# the testing host's seed client (a password grant) and the generated test realms' frontend.
# Never on a production client (REQ-SEC-082).
HARDCODED_OTP_AMR_MAPPER = {
    "name": "amr-hardcoded-otp",
    "protocolMapper": "oidc-hardcoded-claim-mapper",
    "config": {
        "access.token.claim": "true",
        "claim.name": "amr",
        "claim.value": '["otp"]',
        "id.token.claim": "false",
        "introspection.token.claim": "false",
        "jsonType.label": "JSON",
        "lightweight.claim": "false",
        "userinfo.token.claim": "false",
    },
}

AUDIENCE_SCOPES = ("extractor-ingest", "extractor-ingest-only")

OFFLINE_ACCESS = "offline_access"
ADMIN_API_SCOPE = "kc-admin-api"

SESSION_WINDOWS_FILE = Path(__file__).resolve().parent / "keycloak" / "session-windows.json"


def load_session_windows(profile: str = "active") -> dict[str, int]:
    """The realm's SSO session windows of one profile in `keycloak/session-windows.json`.

    The same file feeds scripts/harden-keycloak-realm.py, so the two cannot disagree about the
    realm's session windows.
    """
    try:
        data = json.loads(SESSION_WINDOWS_FILE.read_text(encoding="utf-8"))
        return {key: int(value) for key, value in data[profile].items()}
    except (OSError, ValueError, KeyError) as error:
        raise SystemExit(
            f"FATAL: cannot read the session windows ({profile}) from "
            f"{SESSION_WINDOWS_FILE}: {error}"
        )


SESSION_WINDOWS = load_session_windows()

REALM_SETTINGS: dict[str, bool | int | str] = {
    "revokeRefreshToken": False,
    "refreshTokenMaxReuse": 5,
    "accessTokenLifespan": 300,
    "ssoSessionIdleTimeout": SESSION_WINDOWS["ssoSessionIdleTimeout"],
    "ssoSessionMaxLifespan": SESSION_WINDOWS["ssoSessionMaxLifespan"],
    "offlineSessionMaxLifespanEnabled": True,
    "offlineSessionMaxLifespan": 7776000,
    "clientSessionIdleTimeout": 0,
    "clientSessionMaxLifespan": 0,
    "clientOfflineSessionIdleTimeout": 0,
    "clientOfflineSessionMaxLifespan": 0,
    "oauth2DeviceCodeLifespan": 600,
    "oauth2DevicePollingInterval": 5,
    "loginTheme": "krt-theme",
    # Keycloak deprecates requireResidentKey and warns at every policy load while it is Yes or No;
    # residentKey alone states the passkey requirement.
    "webAuthnPolicyPasswordlessRequireResidentKey": "not specified",
    "webAuthnPolicyPasswordlessResidentKey": "required",
}

# Longest prefix first: every passwordless key also starts with the two-factor prefix.
WEBAUTHN_POLICY_PREFIXES = ("webAuthnPolicyPasswordless", "webAuthnPolicy")

EXTERNAL_CLIENTS_FILE = Path(__file__).resolve().parent / "keycloak" / "external-clients.json"
CHROMIUM_EXTENSION_ORIGIN = r"chrome-extension://[a-p]{32}"

EXCHANGE_OFFLINE_SESSION_IDLE_SECONDS = 2592000
EXCHANGE_OFFLINE_SESSION_MAX_SECONDS = 7776000
EXCHANGE_SESSION_IDLE_SECONDS = 2592000
EXCHANGE_SESSION_MAX_SECONDS = 7776000
EXTENSION_SESSION_IDLE_SECONDS = 1209600

EXCHANGE_SCOPES: list[tuple[str, str]] = [
    ("exchange.connect", "xchConsentConnect"),
    ("exchange.blueprints.read", "xchConsentBlueprintsRead"),
    ("exchange.blueprints.write", "xchConsentBlueprintsWrite"),
    ("exchange.stock.read", "xchConsentStockRead"),
    ("exchange.stock.write", "xchConsentStockWrite"),
    ("exchange.hangar.read", "xchConsentHangarRead"),
    ("exchange.hangar.write", "xchConsentHangarWrite"),
    ("exchange.demand.read", "xchConsentDemandRead"),
    ("exchange.drafts.blueprints", "xchConsentDraftsBlueprints"),
    ("exchange.drafts.refinery", "xchConsentDraftsRefinery"),
    ("exchange.orgunits.read", "xchConsentOrgUnitsRead"),
    ("exchange.orgstock.read", "xchConsentOrgStockRead"),
    ("exchange.orgstock.details", "xchConsentOrgStockDetails"),
    ("exchange.demand.details", "xchConsentDemandDetails"),
    ("exchange.orgstock.write", "xchConsentOrgStockWrite"),
    ("exchange.refinery.read", "xchConsentRefineryRead"),
    ("exchange.refinery.write", "xchConsentRefineryWrite"),
    ("exchange.refinery.store", "xchConsentRefineryStore"),
    ("exchange.bank.read", "xchConsentBankRead"),
    ("exchange.bank.request", "xchConsentBankRequest"),
    ("exchange.bank.queue", "xchConsentBankQueue"),
    ("exchange.patch.read", "xchConsentPatchRead"),
    ("exchange.patch.write", "xchConsentPatchWrite"),
    ("exchange.joborders.read", "xchConsentJobOrdersRead"),
    ("exchange.joborders.write", "xchConsentJobOrdersWrite"),
    ("exchange.catalog.manufacturers.read", "xchConsentCatalogRead"),
    ("exchange.catalog.items.read", "xchConsentCatalogRead"),
    ("exchange.catalog.blueprints.read", "xchConsentCatalogRead"),
    ("exchange.catalog.commodities.read", "xchConsentCatalogRead"),
    ("exchange.catalog.contracts.read", "xchConsentCatalogRead"),
    ("exchange.catalog.factions.read", "xchConsentCatalogRead"),
    ("exchange.catalog.ships.read", "xchConsentCatalogRead"),
    ("exchange.catalog.loadouts.read", "xchConsentCatalogRead"),
    ("exchange.catalog.starmap.read", "xchConsentCatalogRead"),
    ("exchange.catalog.shops.read", "xchConsentCatalogRead"),
    ("exchange.traderoutes.plan", "xchConsentTradeRoutesPlan"),
    ("exchange.traderoutes.read", "xchConsentTradeRoutesRead"),
    ("exchange.traderoutes.write", "xchConsentTradeRoutesWrite"),
    ("exchange.traderoutes.fly", "xchConsentTradeRoutesFly"),
    ("exchange.stopratings.read", "xchConsentStopRatingsRead"),
    ("exchange.stopratings.write", "xchConsentStopRatingsWrite"),
    ("exchange.loadouts.read", "xchConsentLoadoutsRead"),
    ("exchange.loadouts.write", "xchConsentLoadoutsWrite"),
    ("exchange.loadouts.notes", "xchConsentLoadoutsNotes"),
    ("exchange.loadouts.share", "xchConsentLoadoutsShare"),
]
EXCHANGE_SCOPE_NAMES = [name for name, _ in EXCHANGE_SCOPES]

EXTRACTOR_EXCHANGE_SCOPES = [
    "exchange.connect",
    "exchange.blueprints.read",
    "exchange.blueprints.write",
    "exchange.drafts.blueprints",
    "exchange.drafts.refinery",
]

AUDIENCE_MAPPER_CONFIG = {
    "access.token.claim": "true",
    "id.token.claim": "false",
    "introspection.token.claim": "true",
    "lightweight.claim": "false",
}

_SCOPE_ATTRIBUTES_COMMON = {
    "consent.screen.text": "",
    "display.on.consent.screen": "true",
    "gui.order": "",
    "include.in.openid.provider.metadata": "true",
}


@dataclass
class ScopeSpec:
    """One client scope the Basetool owns, with its attributes and mappers."""

    name: str
    attributes: dict[str, str]
    mappers: list[dict]


SCOPES = [
    ScopeSpec(
        name="extractor-ingest",
        attributes={**_SCOPE_ATTRIBUTES_COMMON, "include.in.token.scope": "false"},
        mappers=[
            {
                "name": "aud-basetool-backend",
                "protocolMapper": "oidc-audience-mapper",
                "config": {
                    **AUDIENCE_MAPPER_CONFIG,
                    "included.custom.audience": "basetool-backend",
                },
            }
        ],
    ),
    ScopeSpec(
        name="extractor-ingest-only",
        attributes={**_SCOPE_ATTRIBUTES_COMMON, "include.in.token.scope": "true"},
        mappers=[
            {
                "name": "aud-basetool-ingest",
                "protocolMapper": "oidc-audience-mapper",
                "config": {**AUDIENCE_MAPPER_CONFIG, "included.custom.audience": "basetool-ingest"},
            }
        ],
    ),
    *[
        ScopeSpec(
            name=name,
            attributes={
                **_SCOPE_ATTRIBUTES_COMMON,
                "include.in.token.scope": "true",
                "consent.screen.text": "${" + key + "}",
                "gui.order": str(order),
            },
            mappers=[
                {
                    "name": "aud-basetool-ingest",
                    "protocolMapper": "oidc-audience-mapper",
                    "config": {
                        **AUDIENCE_MAPPER_CONFIG,
                        "included.custom.audience": "basetool-ingest",
                    },
                }
            ],
        )
        for order, (name, key) in enumerate(EXCHANGE_SCOPES, 1)
    ],
]


@dataclass
class ClientSpec:
    """The production shape of one Basetool client.

    `fields` are converged on every run; `create_only` is written only on creation. List fields
    are unions: missing entries are added, extra ones reported, and `withheld_*` entries removed
    wherever found; `withheld_scope_reasons` names why for one scope, else `withheld_scope_reason`,
    when set, for the scopes instead of `withheld_reason`; `withheld_redirect_uri_reasons` names
    why for one redirect URI instead of `withheld_reason`. With `exact_mappers`, every client-level protocol mapper not in `mappers` is
    removed instead of reported. `withheld_service_account_roles` are taken back from the service
    account wherever it holds them, for `withheld_service_account_reason`. `value_env` names the
    environment variable that supplies a confidential client's credential; only that name is ever printed. `credential_hint`, when set,
    replaces the host-.env instruction for where a generated secret goes.
    """

    client_id: str
    kind: str
    fields: dict
    attributes: dict[str, str]
    redirect_uris: list[str]
    web_origins: list[str]
    default_scopes: list[str]
    optional_scopes: list[str]
    create_only: dict = field(default_factory=dict)
    withheld_scopes: list[str] = field(default_factory=list)
    withheld_redirect_uris: list[str] = field(default_factory=list)
    withheld_redirect_uri_reasons: dict[str, str] = field(default_factory=dict)
    withheld_web_origins: list[str] = field(default_factory=list)
    withheld_reason: str = ""
    withheld_scope_reason: str = ""
    withheld_scope_reasons: dict[str, str] = field(default_factory=dict)
    mappers: list[dict] = field(default_factory=list)
    exact_mappers: bool = False
    client_roles: list[dict] = field(default_factory=list)
    realm_role_scope: list[str] | None = None
    service_account_roles: dict[str, list[str]] | None = None
    withheld_service_account_roles: dict[str, list[str]] = field(default_factory=dict)
    withheld_service_account_reason: str = ""
    env_vars_to_fill: list[str] = field(default_factory=list)
    env_doc_hint: str = ""
    unmanaged_fields: set[str] = field(default_factory=set)
    value_env: str | None = None
    credential_hint: str = ""


def _flags(
    *,
    public: bool,
    standard: bool,
    service_accounts: bool,
    full_scope: bool,
    frontchannel_logout: bool,
    consent: bool = False,
) -> dict:
    """The scalar client fields every Basetool client pins; the flows that differ are arguments."""
    fields = {
        "enabled": True,
        "protocol": "openid-connect",
        "publicClient": public,
        "bearerOnly": False,
        "standardFlowEnabled": standard,
        "implicitFlowEnabled": False,
        "directAccessGrantsEnabled": False,
        "serviceAccountsEnabled": service_accounts,
        "consentRequired": consent,
        "fullScopeAllowed": full_scope,
        "frontchannelLogout": frontchannel_logout,
    }
    if not public:
        fields["clientAuthenticatorType"] = "client-secret"
    return fields


def _user_attribute_mapper(
    name: str, json_type: str, *, introspection: bool, lightweight: bool
) -> dict:
    """An oidc-usermodel-attribute-mapper emitting user attribute `name` as claim `name`."""
    config = {
        "access.token.claim": "true",
        "claim.name": name,
        "id.token.claim": "true",
        "jsonType.label": json_type,
        "user.attribute": name,
        "userinfo.token.claim": "true",
    }
    if introspection:
        config["introspection.token.claim"] = "true"
    if lightweight:
        config["lightweight.claim"] = "false"
    return {"name": name, "protocolMapper": "oidc-usermodel-attribute-mapper", "config": config}


_STANDARD_DEFAULT = ["acr", "basic", "email", "profile", "roles", "web-origins"]
_STANDARD_OPTIONAL = ["address", "microprofile-jwt", "offline_access", "organization", "phone"]
_OPTIONAL_WITHOUT_OFFLINE = [s for s in _STANDARD_OPTIONAL if s != OFFLINE_ACCESS]
_NO_OFFLINE_SESSION = "offline sessions are for the exchange clients only, ADR-0202 amendment 5"
_EXACT_CALLBACK_ONLY = "the web login returns to its exact callback only, ADR-0202 amendment 11"

_CONFIDENTIAL_ATTRIBUTES = {
    "backchannel.logout.revoke.offline.tokens": "false",
    "backchannel.logout.session.required": "true",
    "dpop.bound.access.tokens": "false",
    "oauth2.device.authorization.grant.enabled": "false",
    "oidc.ciba.grant.enabled": "false",
    "standard.token.exchange.enabled": "false",
}


def validate_origin(value: str, flag: str) -> str:
    """Accept a bare `scheme://host[:port]` origin (no path, no trailing slash), or exit."""
    if not re.fullmatch(r"https?://[a-z0-9.-]+(:[0-9]{1,5})?", value):
        raise SystemExit(
            f"{flag} must be a bare origin such as https://basetool.example — lower-case "
            f"scheme and host, optional port, no path and no trailing slash (got {value!r})"
        )
    return value


def seed_client_spec(realm: str) -> ClientSpec:
    """The testing-only seed client: password grant plus a user-managing service account (ADR-0279).

    Its tokens carry the hardcoded `amr: ["otp"]`, because the password grant `seed-admin` signs in
    with runs no OTP Form (REQ-SEC-082).
    """
    return ClientSpec(
        client_id=SEED_CLIENT_ID,
        kind="confidential, password grant + service account (testing only: the briefing seed, ADR-0279)",
        fields={
            **_flags(
                public=False,
                standard=False,
                service_accounts=True,
                full_scope=True,
                frontchannel_logout=True,
            ),
            "directAccessGrantsEnabled": True,
        },
        create_only={
            "name": "Basetool Briefing Seed",
            "description": "Testing system only: seeds and removes the briefing test data",
        },
        attributes={**_CONFIDENTIAL_ATTRIBUTES, "oauth2.jwt.authorization.grant.enabled": "false"},
        redirect_uris=[],
        web_origins=[],
        default_scopes=[*_STANDARD_DEFAULT, "extractor-ingest", "service_account", ADMIN_API_SCOPE],
        optional_scopes=list(_OPTIONAL_WITHOUT_OFFLINE),
        withheld_scopes=[OFFLINE_ACCESS],
        withheld_scope_reason=_NO_OFFLINE_SESSION,
        service_account_roles={
            "<realm>": [f"default-roles-{realm}"],
            "realm-management": ["manage-users", "query-users", "view-realm", "view-users"],
        },
        mappers=[HARDCODED_OTP_AMR_MAPPER],
        env_vars_to_fill=["SEED_CLIENT_SECRET"],
        credential_hint=(
            "scripts/seed-briefing.py reads it from $SEED_CLIENT_SECRET on the "
            "workstation that runs the seed; it goes into no host .env"
        ),
    )


def reject_production_origin(public_origin: str) -> None:
    """Exit when `--seed-client` targets an origin that belongs to production."""
    host = public_origin.split("://", 1)[1].split(":", 1)[0]
    if any(host == marker or host.endswith("." + marker) for marker in PRODUCTION_HOST_MARKERS):
        raise SystemExit(
            f"--seed-client is for the testing system only; {public_origin} is a "
            f"production origin (ADR-0279)"
        )


def client_specs(
    realm: str,
    public_origin: str,
    grafana_origin: str | None,
    frontend_client: str | None = None,
    external_clients: list[dict] | None = None,
    seed_client: bool = False,
) -> list[ClientSpec]:
    """Every Basetool client in its production shape, with the environment's origins filled in.

    The first-party clients come first, then the testing-only seed client, then the approved
    third-party clients. `frontend_client` is `public`, `confidential` or None; None leaves an existing frontend
    client's type unmanaged (ADR-0001). `seed_client` adds the testing-only seed client.
    """
    frontend_confidential = frontend_client == "confidential"
    if frontend_client is None:
        frontend_kind = "authorization code + PKCE S256 (the web login; client type left as it is)"
    elif frontend_confidential:
        frontend_kind = (
            "confidential, authorization code + client secret + PKCE S256 (the web login)"
        )
    else:
        frontend_kind = "public, authorization code + PKCE S256 (the web login)"
    specs = [
        ClientSpec(
            client_id="basetool-frontend",
            kind=frontend_kind,
            fields={
                **_flags(
                    public=not frontend_confidential,
                    standard=True,
                    service_accounts=False,
                    full_scope=True,
                    frontchannel_logout=False,
                ),
                "baseUrl": f"{public_origin}/",
            },
            unmanaged_fields=(
                set() if frontend_client else {"publicClient", "clientAuthenticatorType"}
            ),
            value_env="KEYCLOAK_FRONTEND_CLIENT_SECRET" if frontend_confidential else None,
            env_vars_to_fill=(["KEYCLOAK_FRONTEND_CLIENT_SECRET"] if frontend_confidential else []),
            env_doc_hint=" (the frontend's confidential login, ADR-0001)",
            create_only={
                "name": "Profit Basetool Frontend",
                "description": "Frontend Application for Profit Basetool",
            },
            attributes={
                "backchannel.logout.revoke.offline.tokens": "false",
                "backchannel.logout.session.required": "false",
                "display.on.consent.screen": "false",
                "dpop.bound.access.tokens": "false",
                "exclude.session.state.from.auth.response": "false",
                "logout.confirmation.enabled": "false",
                "oauth2.device.authorization.grant.enabled": "false",
                "oauth2.jwt.authorization.grant.enabled": "false",
                "oidc.ciba.grant.enabled": "false",
                "pkce.code.challenge.method": "S256",
                "post.logout.redirect.uris": public_origin,
                "standard.token.exchange.enabled": "false",
                "saml.assertion.signature": "false",
                "saml.authnstatement": "false",
                "saml.client.signature": "false",
                "saml.encrypt": "false",
                "saml.force.post.binding": "false",
                "saml.multivalued.roles": "false",
                "saml.onetimeuse.condition": "false",
                "saml.server.signature": "false",
                "saml_force_name_id_format": "false",
            },
            redirect_uris=[f"{public_origin}/login/oauth2/code/keycloak"],
            web_origins=[public_origin],
            withheld_redirect_uris=["http://frontend:18081/*", f"{public_origin}/*"],
            withheld_redirect_uri_reasons={f"{public_origin}/*": _EXACT_CALLBACK_ONLY},
            withheld_web_origins=["http://frontend:18081"],
            withheld_reason="compose-internal origin retired 2026-09-22",
            default_scopes=["email", "extractor-ingest", "profile", "web-origins"],
            optional_scopes=["address", "microprofile-jwt", "phone"],
            withheld_scopes=[OFFLINE_ACCESS, ROLES_SCOPE],
            withheld_scope_reason=_NO_OFFLINE_SESSION,
            withheld_scope_reasons={
                ROLES_SCOPE: "the web login carries no role claim; roles are "
                + RETIRED_APPLICATION_ROLES_REASON,
            },
            mappers=[
                _user_attribute_mapper(
                    "description", "String", introspection=False, lightweight=False
                ),
                _user_attribute_mapper(
                    "discord_guild_nickname", "String", introspection=True, lightweight=True
                ),
                {
                    "name": "discord_user_id",
                    "protocolMapper": "discord-federated-identity-mapper",
                    "config": {
                        "access.token.claim": "true",
                        "claim.name": "discord_user_id",
                        "id.token.claim": "true",
                        "idp.alias": "discord",
                        "lightweight.claim": "false",
                        "userinfo.token.claim": "true",
                    },
                },
                _user_attribute_mapper("rank", "int", introspection=False, lightweight=False),
                {
                    "name": "sub",
                    "protocolMapper": "oidc-sub-mapper",
                    "config": {
                        "access.token.claim": "true",
                        "introspection.token.claim": "true",
                        "lightweight.claim": "true",
                    },
                },
                AMR_MAPPER,
            ],
        ),
        ClientSpec(
            client_id="backend-service",
            kind="confidential, service account (the backend's Admin API identity)",
            fields=_flags(
                public=False,
                standard=False,
                service_accounts=True,
                full_scope=True,
                frontchannel_logout=True,
            ),
            attributes={
                **_CONFIDENTIAL_ATTRIBUTES,
                "display.on.consent.screen": "false",
                "frontchannel.logout.session.required": "true",
                "login_theme": "krt-theme",
                "logout.confirmation.enabled": "false",
                "post.logout.redirect.uris": "+",
            },
            redirect_uris=[],
            web_origins=[],
            default_scopes=[*_STANDARD_DEFAULT, "service_account", ADMIN_API_SCOPE],
            optional_scopes=list(_OPTIONAL_WITHOUT_OFFLINE),
            withheld_scopes=[OFFLINE_ACCESS],
            withheld_scope_reason=_NO_OFFLINE_SESSION,
            service_account_roles={
                "<realm>": [f"default-roles-{realm}"],
                "realm-management": ["manage-users", "view-users"],
            },
            withheld_service_account_roles={"realm-management": ["view-realm"]},
            withheld_service_account_reason=(
                "no Basetool call needs it; roles are " + RETIRED_APPLICATION_ROLES_REASON
            ),
            env_vars_to_fill=["KEYCLOAK_ADMIN_CLIENT_SECRET"],
            env_doc_hint=" (the backend's user sync authenticates with it)",
        ),
        ClientSpec(
            client_id="basetool-ingest-gateway",
            kind="confidential, service account (the gateway's own identity, ADR-0129)",
            fields=_flags(
                public=False,
                standard=False,
                service_accounts=True,
                full_scope=True,
                frontchannel_logout=True,
            ),
            create_only={"name": "Basetool Ingest Gateway"},
            attributes={
                **_CONFIDENTIAL_ATTRIBUTES,
                "oauth2.jwt.authorization.grant.enabled": "false",
            },
            redirect_uris=[],
            web_origins=[],
            default_scopes=[
                *_STANDARD_DEFAULT,
                "extractor-ingest",
                "extractor-ingest-only",
                "service_account",
            ],
            optional_scopes=list(_OPTIONAL_WITHOUT_OFFLINE),
            withheld_scopes=[OFFLINE_ACCESS],
            withheld_scope_reason=_NO_OFFLINE_SESSION,
            service_account_roles={"<realm>": [f"default-roles-{realm}"]},
            env_vars_to_fill=["BASETOOL_INGEST_SERVICE_ACCOUNT_CLIENT_SECRET"],
            env_doc_hint=(
                " together with the other four values of docs/archive/INGEST_KEYCLOAK_SETUP.md "
                "step 9b (BASETOOL_INGEST_PUBLIC_BASE_URL, "
                "BASETOOL_INGEST_SERVICE_ACCOUNT_TOKEN_URI, "
                "BASETOOL_INGEST_SERVICE_ACCOUNT_CLIENT_ID=basetool-ingest-gateway, and "
                "BASETOOL_INGEST_GATEWAY_CLIENT_IDS=basetool-ingest-gateway for the backend) - "
                "the gateway refuses to send until all five are set"
            ),
        ),
        ClientSpec(
            client_id="basetool-sc-extractor",
            kind="public, device grant, consent, DPoP-bound tokens, exchange scopes only (the SC Extractor)",
            fields=_flags(
                public=True,
                standard=False,
                service_accounts=False,
                full_scope=False,
                frontchannel_logout=True,
                consent=True,
            ),
            create_only={"name": "Basetool SC Extractor"},
            attributes={
                "access.token.header.type.rfc9068": "false",
                "acr.loa.map": "{}",
                "backchannel.logout.revoke.offline.tokens": "false",
                "backchannel.logout.session.required": "true",
                "client.introspection.response.allow.jwt.claim.enabled": "false",
                "client.offline.session.idle.timeout": str(EXCHANGE_OFFLINE_SESSION_IDLE_SECONDS),
                "client.offline.session.max.lifespan": str(EXCHANGE_OFFLINE_SESSION_MAX_SECONDS),
                "client.session.idle.timeout": str(EXCHANGE_SESSION_IDLE_SECONDS),
                "client.session.max.lifespan": str(EXCHANGE_SESSION_MAX_SECONDS),
                "client.use.lightweight.access.token.enabled": "false",
                "display.on.consent.screen": "false",
                "dpop.bound.access.tokens": "true",
                "frontchannel.logout.session.required": "true",
                "id.token.as.detached.signature": "false",
                "login_theme": "krt-theme",
                "logout.confirmation.enabled": "false",
                "oauth2.device.authorization.grant.enabled": "true",
                "oauth2.jwt.authorization.grant.enabled": "false",
                "oidc.ciba.grant.enabled": "false",
                "request.object.required": "not required",
                "require.pushed.authorization.requests": "false",
                "standard.token.exchange.enabled": "false",
                "token.response.type.bearer.lower-case": "false",
                "use.refresh.tokens": "true",
            },
            redirect_uris=[],
            web_origins=[],
            default_scopes=["basic"],
            optional_scopes=[*EXTRACTOR_EXCHANGE_SCOPES, "offline_access"],
            withheld_scopes=[
                "acr",
                "address",
                "email",
                "extractor-ingest",
                "extractor-ingest-only",
                "microprofile-jwt",
                "organization",
                "phone",
                "profile",
                "roles",
                "web-origins",
            ],
            withheld_redirect_uris=["http://127.0.0.1/*", "http://localhost/*"],
            withheld_reason="exchange-only since the extractor's 2.10.0 (H1, #2088); unused code flow retired 2026-09-22",
            exact_mappers=True,
        ),
    ]
    if grafana_origin:
        specs.append(
            ClientSpec(
                client_id="grafana",
                kind="confidential, authorization code (Grafana's OAuth login)",
                fields=_flags(
                    public=False,
                    standard=True,
                    service_accounts=False,
                    full_scope=True,
                    frontchannel_logout=True,
                ),
                attributes={
                    **_CONFIDENTIAL_ATTRIBUTES,
                    "display.on.consent.screen": "false",
                    "frontchannel.logout.session.required": "true",
                    "logout.confirmation.enabled": "false",
                    "oauth2.jwt.authorization.grant.enabled": "false",
                },
                redirect_uris=[f"{grafana_origin}/login/generic_oauth"],
                web_origins=["+"],
                default_scopes=list(_STANDARD_DEFAULT),
                optional_scopes=list(_OPTIONAL_WITHOUT_OFFLINE),
                withheld_scopes=[OFFLINE_ACCESS],
                withheld_scope_reason=_NO_OFFLINE_SESSION,
                mappers=[
                    {
                        "name": "client roles",
                        "protocolMapper": "oidc-usermodel-client-role-mapper",
                        "config": {
                            "access.token.claim": "true",
                            "claim.name": GRAFANA_ROLES_CLAIM,
                            "id.token.claim": "true",
                            "introspection.token.claim": "true",
                            "jsonType.label": "String",
                            "lightweight.claim": "false",
                            "multivalued": "true",
                            "usermodel.clientRoleMapping.clientId": "grafana",
                            "userinfo.token.claim": "true",
                        },
                    }
                ],
                exact_mappers=True,
                client_roles=[
                    {
                        "name": GRAFANA_ADMIN_ROLE,
                        "description": "Grafana server admin; assigned by hand to the "
                        "few Grafana admins",
                    }
                ],
                env_vars_to_fill=["GRAFANA_OAUTH_CLIENT_SECRET"],
                env_doc_hint=" (Grafana's generic_oauth login reads it)",
            )
        )
    if seed_client:
        specs.append(seed_client_spec(realm))
    specs.extend(external_client_spec(entry) for entry in (external_clients or []))
    return specs


def load_external_clients(path: Path) -> list[dict]:
    """Read and check the approved third-party clients, one `{clientId, name, description}` each.

    A browser extension adds `extensionOrigins` and `firefoxExtension` (ADR-0303).
    """
    try:
        entries = json.loads(path.read_text(encoding="utf-8"))
    except (OSError, ValueError) as error:
        raise SystemExit(f"cannot read the third-party client list {path}: {error}") from error
    if not isinstance(entries, list):
        raise SystemExit(f"{path}: expected a JSON list of clients")
    reserved = BUILTIN_CLIENTS | {
        "basetool-frontend",
        "backend-service",
        "basetool-ingest-gateway",
        "basetool-sc-extractor",
        "grafana",
        RETIRED_CLIENT_ID,
        SEED_CLIENT_ID,
    }
    seen: set[str] = set()
    for entry in entries:
        client_id = entry.get("clientId") if isinstance(entry, dict) else None
        if not isinstance(client_id, str) or not re.fullmatch(
            r"[a-z0-9][a-z0-9-]{1,62}", client_id
        ):
            raise SystemExit(
                f"{path}: every client needs a clientId of lower-case letters, "
                f"digits and hyphens (got {client_id!r})"
            )
        if client_id in reserved or client_id in seen:
            raise SystemExit(f"{path}: clientId '{client_id}' is reserved or listed twice")
        if not isinstance(entry.get("name"), str) or not entry["name"].strip():
            raise SystemExit(f"{path}: client '{client_id}' needs a name for the consent page")
        origins = entry.get("extensionOrigins", [])
        if not isinstance(origins, list) or not all(
            isinstance(o, str) and re.fullmatch(CHROMIUM_EXTENSION_ORIGIN, o) for o in origins
        ):
            raise SystemExit(
                f"{path}: client '{client_id}' lists extensionOrigins that are not "
                f"chrome-extension://<32 letters a-p> origins (ADR-0303)"
            )
        if not isinstance(entry.get("firefoxExtension", False), bool):
            raise SystemExit(f"{path}: client '{client_id}' needs a true or false firefoxExtension")
        seen.add(client_id)
    return entries


def external_web_origins(entry: dict) -> list[str]:
    """The Web Origins of a third-party client: its Chromium extension origins, `*` for Firefox."""
    origins = list(entry.get("extensionOrigins", []))
    if entry.get("firefoxExtension", False):
        origins.append("*")
    return origins


def is_browser_extension(entry: dict) -> bool:
    """Whether a third-party client has a browser-extension build (ADR-0303)."""
    return bool(entry.get("extensionOrigins")) or bool(entry.get("firefoxExtension", False))


def external_offline_idle_seconds(entry: dict) -> int:
    """The offline session idle timeout: 14 days for a browser extension, else 30 days."""
    if is_browser_extension(entry):
        return EXTENSION_SESSION_IDLE_SECONDS
    return EXCHANGE_OFFLINE_SESSION_IDLE_SECONDS


def external_session_idle_seconds(entry: dict) -> int:
    """The online session idle timeout: 14 days for a browser extension, else 30 days."""
    if is_browser_extension(entry):
        return EXTENSION_SESSION_IDLE_SECONDS
    return EXCHANGE_SESSION_IDLE_SECONDS


def external_client_spec(entry: dict) -> ClientSpec:
    """The template every approved third-party client follows (REQ-XCH-005, ADR-0217)."""
    return ClientSpec(
        client_id=entry["clientId"],
        kind="public, device grant, consent, DPoP-bound tokens (an approved third-party client)",
        fields={
            **_flags(
                public=True,
                standard=False,
                service_accounts=False,
                full_scope=False,
                frontchannel_logout=True,
                consent=True,
            ),
            "name": entry["name"],
            "description": entry.get("description", ""),
        },
        attributes={
            "access.token.header.type.rfc9068": "false",
            "backchannel.logout.revoke.offline.tokens": "false",
            "backchannel.logout.session.required": "true",
            "client.offline.session.idle.timeout": str(external_offline_idle_seconds(entry)),
            "client.offline.session.max.lifespan": str(EXCHANGE_OFFLINE_SESSION_MAX_SECONDS),
            "client.session.idle.timeout": str(external_session_idle_seconds(entry)),
            "client.session.max.lifespan": str(EXCHANGE_SESSION_MAX_SECONDS),
            "client.use.lightweight.access.token.enabled": "false",
            "display.on.consent.screen": "false",
            "dpop.bound.access.tokens": "true",
            "frontchannel.logout.session.required": "true",
            "login_theme": "krt-theme",
            "oauth2.device.authorization.grant.enabled": "true",
            "oauth2.jwt.authorization.grant.enabled": "false",
            "oidc.ciba.grant.enabled": "false",
            "standard.token.exchange.enabled": "false",
            "use.refresh.tokens": "true",
        },
        redirect_uris=[],
        web_origins=external_web_origins(entry),
        default_scopes=["basic"],
        optional_scopes=[*EXCHANGE_SCOPE_NAMES, "offline_access"],
        withheld_scopes=[
            "acr",
            "address",
            "email",
            "extractor-ingest",
            "extractor-ingest-only",
            "microprofile-jwt",
            "organization",
            "phone",
            "profile",
            "roles",
            "web-origins",
        ],
        withheld_reason="never offered to a third-party client, REQ-XCH-005",
        exact_mappers=True,
    )


class RealmKcadm(kcadm.Kcadm):
    """The shared kcadm wrapper plus realm updates and link PUTs."""

    def update_realm(self, payload: dict, what: str) -> None:
        """Partial update of the realm representation, which lives above the `-r` paths."""
        self._run(
            ["update", f"realms/{self.realm}", "-f", "-"],
            stdin=json.dumps(payload, indent=2, sort_keys=True),
        )
        print(f"  update realms/{self.realm} — {what}")

    def link(self, path: str, what: str) -> None:
        """PUT a link resource (a client-scope assignment).

        These paths answer no GET, so `-n` skips kcadm's merge; the body is an empty object.
        """
        self._run(["update", path, "-r", self.realm, "-n", "-f", "-"], stdin="{}")
        print(f"  update {path} — {what}")


@dataclass
class Change:
    """One planned write: the line the operator reads, and the closure that performs it."""

    text: str
    action: Callable[[], None]
    service_account: bool = False


def _normalise(value):
    """Normalise a value to a string: booleans lower-case, ``None`` empty."""
    if isinstance(value, bool):
        return str(value).lower()
    return "" if value is None else str(value)


def _equal(desired, live) -> bool:
    """Compare one managed value; an empty desired string also matches an absent value."""
    if desired == "" and live in (None, ""):
        return True
    return _normalise(desired) == _normalise(live)


def _webauthn_policy(key: str) -> str | None:
    """The WebAuthn policy prefix a realm key belongs to, or ``None`` for any other key."""
    return next((prefix for prefix in WEBAUTHN_POLICY_PREFIXES if key.startswith(prefix)), None)


def _realm_update_payload(diff: dict, live: dict) -> dict:
    """The realm update for ``diff``, carrying each WebAuthn policy it touches whole.

    Keycloak applies a WebAuthn policy only when the update names that policy's ``RpEntityName``,
    and then rebuilds it from the update alone, resetting every key the update leaves out.
    """
    touched = {_webauthn_policy(key) for key in diff} - {None}
    whole = {key: value for key, value in live.items() if _webauthn_policy(key) in touched}
    return {**whole, **diff}


def _redact(payload: dict) -> dict:
    """A client representation without `secret` and `registrationAccessToken`; Keycloak keeps the stored secret."""
    return {
        key: value
        for key, value in payload.items()
        if key not in {"secret", "registrationAccessToken"}
    }


class Planner:
    """Reads the live realm, compares it with the production shape, and lists what to write.

    Nothing is written while planning; each closure resolves ids when it runs.
    """

    def __init__(self, kc: RealmKcadm, realm: str, specs: list[ClientSpec]):
        self.kc = kc
        self.realm = realm
        self.specs = specs
        self.sections: list[tuple[str, list[Change]]] = []
        self.reports: list[str] = []
        self.problems: list[str] = []
        self.manual: list[str] = []
        self.followup_notes: list[str] = []
        self._scope_cache: dict[str, dict] | None = None

    def find_client(self, client_id: str) -> dict | None:
        found = self.kc.get("clients", {"clientId": client_id}) or []
        exact = [c for c in found if c.get("clientId") == client_id]
        return exact[0] if exact else None

    def client_uuid(self, client_id: str) -> str:
        client = self.find_client(client_id)
        if client is None:
            raise KcadmError(
                f"client '{client_id}' does not exist (it should have been created "
                f"earlier in this run)"
            )
        return client["id"]

    def scopes_by_name(self, refresh: bool = False) -> dict[str, dict]:
        """Every client scope of the realm by EXACT name; `-q name=` is not a filter there."""
        if self._scope_cache is None or refresh:
            self._scope_cache = {s.get("name"): s for s in (self.kc.get("client-scopes") or [])}
        return self._scope_cache

    def scope_id(self, name: str) -> str:
        scope = self.scopes_by_name().get(name) or self.scopes_by_name(refresh=True).get(name)
        if scope is None:
            raise KcadmError(f"client scope '{name}' does not exist in realm '{self.realm}'")
        return scope["id"]

    def section(self, title: str) -> list[Change]:
        changes: list[Change] = []
        self.sections.append((title, changes))
        return changes

    def plan(self) -> None:
        """Build the whole plan in write order."""
        self.preflight_builtin_scopes()
        if self.problems:
            return
        self.plan_realm_settings()
        self.plan_offline_access()
        self.plan_scopes()
        for spec in self.specs:
            self.plan_client(spec)
        self.plan_retired()
        self.plan_retired_realm_roles()
        self.plan_retired_application_roles()
        self.plan_reports()

    def preflight_builtin_scopes(self) -> None:
        """Report missing required Keycloak scopes before any managed realm write."""
        existing = self.scopes_by_name()
        managed = {scope.name for scope in SCOPES}
        for spec in self.specs:
            required = set(spec.default_scopes) | set(spec.optional_scopes)
            for name in sorted(required - existing.keys() - managed):
                self.problems.append(
                    f"{spec.client_id}: scope '{name}' does not exist in this realm. It is a "
                    f"Keycloak built-in; upgrade the realm to the required Keycloak version "
                    f"before assigning it. No built-in scope is created or modified."
                )

    def plan_realm_settings(self) -> None:
        changes = self.section("realm token and session settings")
        live = self.kc.get_realm()
        diff = {
            key: value for key, value in REALM_SETTINGS.items() if not _equal(value, live.get(key))
        }
        for key, value in diff.items():
            changes.append(
                Change(
                    f"~ {key}: {_normalise(live.get(key)) or '<absent>'} -> {_normalise(value)}",
                    lambda: None,
                )
            )
        if diff:
            payload = _realm_update_payload(diff, live)
            changes.append(
                Change(
                    "  (one partial update of the realm)",
                    lambda d=payload: self.kc.update_realm(d, "token settings"),
                )
            )

    def default_role_name(self) -> str:
        """The realm's default role, which every account the realm creates holds."""
        named = (self.kc.get_realm().get("defaultRole") or {}).get("name")
        return named or f"default-roles-{self.realm.lower()}"

    def plan_offline_access(self) -> None:
        """Let every member hold an offline session, ADR-0202 amendment 5.

        `offline_access` becomes a composite of the default role, and the `offline_access` client
        scope maps it, so a client with `fullScopeAllowed` off that requests the scope gets an
        offline token. Both are added, never taken away. The scope leaves the realm's default
        client scopes, so only a client whose spec names it is offered it.
        """
        changes = self.section(f"{OFFLINE_ACCESS} for every member — default role and client scope")
        self._plan_offline_grants(changes)
        changes += self._plan_offline_realm_defaults()

    def _plan_offline_grants(self, changes: list[Change]) -> None:
        """Plan the default-role composite and the client-scope mapping of `offline_access`."""
        roles = {role.get("name") for role in (self.kc.get("roles") or [])}
        default_role = self.default_role_name()
        for name in (OFFLINE_ACCESS, default_role):
            if name not in roles:
                self.problems.append(
                    f"realm role '{name}' does not exist in realm '{self.realm}'. Keycloak creates "
                    f"it with the realm; without it no member gets an offline token."
                )
        if OFFLINE_ACCESS not in roles:
            return
        if default_role in roles:
            held = {
                r.get("name") for r in (self.kc.get(f"roles/{default_role}/composites/realm") or [])
            }
            if OFFLINE_ACCESS not in held:
                changes.append(
                    Change(
                        f"+ default role '{default_role}': composite realm role '{OFFLINE_ACCESS}' "
                        f"(every member may hold an offline session)",
                        lambda r=default_role: self._add_offline_access(
                            f"roles/{r}/composites", f"'{OFFLINE_ACCESS}' added to '{r}'"
                        ),
                    )
                )
        scope = self.scopes_by_name().get(OFFLINE_ACCESS)
        if scope is None:
            self.problems.append(
                f"client scope '{OFFLINE_ACCESS}' does not exist in realm '{self.realm}'. It is a "
                f"Keycloak built-in; a realm without it predates the Keycloak version production "
                f"runs."
            )
            return
        mapped = {
            r.get("name")
            for r in (self.kc.get(f"client-scopes/{scope['id']}/scope-mappings/realm") or [])
        }
        if OFFLINE_ACCESS not in mapped:
            changes.append(
                Change(
                    f"+ client scope '{OFFLINE_ACCESS}': realm role '{OFFLINE_ACCESS}' mapped (a client "
                    f"with fullScopeAllowed off may then issue an offline token)",
                    lambda: self._add_offline_access(
                        f"client-scopes/{self.scope_id(OFFLINE_ACCESS)}/scope-mappings/realm",
                        f"'{OFFLINE_ACCESS}' mapped on client scope '{OFFLINE_ACCESS}'",
                    ),
                )
            )

    def _plan_offline_realm_defaults(self) -> list[Change]:
        """Plan the removal of `offline_access` from the realm's default and optional client scopes."""
        changes: list[Change] = []
        for kind in ("default", "optional"):
            for scope in self.kc.get(f"default-{kind}-client-scopes") or []:
                if scope.get("name") != OFFLINE_ACCESS:
                    continue
                changes.append(
                    Change(
                        f"- realm {kind} client scope '{OFFLINE_ACCESS}' removed (a client created by "
                        f"hand no longer inherits it; the exchange clients name it themselves)",
                        lambda k=kind, sid=scope["id"]: self.kc.delete(
                            f"default-{k}-client-scopes/{sid}",
                            f"'{OFFLINE_ACCESS}' removed from the realm's {k} client scopes",
                        ),
                    )
                )
        return changes

    def _add_offline_access(self, path: str, what: str) -> None:
        """Post the `offline_access` realm role, resolved by name when the write runs, to `path`."""
        role = next(
            (r for r in (self.kc.get("roles") or []) if r.get("name") == OFFLINE_ACCESS), None
        )
        if role is None:
            raise KcadmError(
                f"realm role '{OFFLINE_ACCESS}' does not exist in realm '{self.realm}'"
            )
        self.kc.write("create", path, [{"id": role["id"], "name": OFFLINE_ACCESS}], what)

    def plan_scopes(self) -> None:
        changes = self.section("client scopes and their audience mappers")
        live_scopes = self.scopes_by_name(refresh=True)
        for spec in SCOPES:
            live = live_scopes.get(spec.name)
            if live is None:
                changes.append(
                    Change(
                        f"+ create client scope '{spec.name}' "
                        f"(include.in.token.scope={spec.attributes['include.in.token.scope']})",
                        lambda s=spec: self._create_scope(s),
                    )
                )
                for mapper in spec.mappers:
                    changes.append(
                        Change(
                            f"+ {spec.name}: mapper '{mapper['name']}' -> "
                            f"{self._mapper_summary(mapper)}",
                            lambda s=spec, m=mapper: self._create_mapper(
                                f"client-scopes/{self.scope_id(s.name)}", m
                            ),
                        )
                    )
                continue
            attributes = live.get("attributes") or {}
            diff = {k: v for k, v in spec.attributes.items() if not _equal(v, attributes.get(k))}
            if diff or live.get("protocol") != "openid-connect":
                for key, value in diff.items():
                    changes.append(
                        Change(
                            f"~ {spec.name}: attribute {key}: "
                            f"{attributes.get(key, '<absent>')} -> {value!r}",
                            lambda: None,
                        )
                    )
                changes.append(
                    Change(
                        f"  (update of client scope '{spec.name}')",
                        lambda s=spec, lv=live: self._update_scope(s, lv),
                    )
                )
            base = f"client-scopes/{live['id']}"
            live_mappers = self.kc.get(f"{base}/protocol-mappers/models") or []
            changes += self._mapper_changes(spec.name, base, spec.mappers, live_mappers)

    def _create_scope(self, spec: ScopeSpec) -> None:
        self.kc.write(
            "create",
            "client-scopes",
            {"name": spec.name, "protocol": "openid-connect", "attributes": dict(spec.attributes)},
            f"client scope '{spec.name}' created",
        )
        self.scopes_by_name(refresh=True)

    def _update_scope(self, spec: ScopeSpec, live: dict) -> None:
        payload = dict(live)
        payload["protocol"] = "openid-connect"
        payload["attributes"] = {**(live.get("attributes") or {}), **spec.attributes}
        payload.pop("protocolMappers", None)
        self.kc.write(
            "update", f"client-scopes/{live['id']}", payload, f"client scope '{spec.name}' updated"
        )

    @staticmethod
    def _mapper_summary(mapper: dict) -> str:
        config = mapper.get("config") or {}
        target = (
            config.get("included.custom.audience")
            or config.get("included.client.audience")
            or config.get("claim.name")
            or ""
        )
        return f"{mapper.get('protocolMapper') or '<no type>'} {target}".strip()

    def _create_mapper(self, base: str, mapper: dict) -> None:
        self.kc.write(
            "create",
            f"{base}/protocol-mappers/models",
            {
                "name": mapper["name"],
                "protocol": "openid-connect",
                "protocolMapper": mapper["protocolMapper"],
                "config": dict(mapper["config"]),
            },
            f"mapper '{mapper['name']}' created",
        )

    def _mapper_changes(
        self,
        owner: str,
        base: str,
        desired: list[dict],
        live_mappers: list[dict],
        exact: bool = False,
    ) -> list[Change]:
        """Create missing mappers and correct drifted ones.

        With `exact`, every other live mapper is removed, a second one of a desired name included;
        without it, a mapper of any other name is reported and left alone.
        """
        changes: list[Change] = []
        by_name = {m.get("name"): m for m in live_mappers}
        for mapper in desired:
            live = by_name.get(mapper["name"])
            if live is None:
                changes.append(
                    Change(
                        f"+ {owner}: mapper '{mapper['name']}' -> {self._mapper_summary(mapper)}",
                        lambda m=mapper: self._create_mapper(base, m),
                    )
                )
                continue
            config = live.get("config") or {}
            drift = {k: v for k, v in mapper["config"].items() if not _equal(v, config.get(k))}
            if drift or live.get("protocolMapper") != mapper["protocolMapper"]:
                detail = ", ".join(
                    f"{k}: {config.get(k, '<absent>')} -> {v}" for k, v in drift.items()
                )
                if live.get("protocolMapper") != mapper["protocolMapper"]:
                    detail = f"type {live.get('protocolMapper')} -> {mapper['protocolMapper']}" + (
                        f", {detail}" if detail else ""
                    )
                changes.append(
                    Change(
                        f"~ {owner}: mapper '{mapper['name']}': {detail}",
                        lambda m=mapper, lv=live: self.kc.write(
                            "update",
                            f"{base}/protocol-mappers/models/{lv['id']}",
                            {
                                **lv,
                                "protocolMapper": m["protocolMapper"],
                                "config": {**(lv.get("config") or {}), **m["config"]},
                            },
                            f"mapper '{m['name']}' corrected",
                        ),
                    )
                )
        wanted = {m["name"] for m in desired}
        if exact:
            kept = {by_name[n].get("id") for n in wanted if n in by_name}
            for extra in sorted(
                (m for m in live_mappers if m.get("id") not in kept),
                key=lambda m: (str(m.get("name")), str(m.get("id"))),
            ):
                changes.append(
                    Change(
                        f"- {owner}: mapper '{extra.get('name')}' ({self._mapper_summary(extra)}) "
                        f"removed (not in this client's spec)",
                        lambda m=extra: self.kc.delete(
                            f"{base}/protocol-mappers/models/{m['id']}",
                            f"mapper '{m.get('name')}' removed",
                        ),
                    )
                )
            return changes
        for name in sorted(n for n in by_name if n not in wanted):
            self.reports.append(f"{owner}: mapper '{name}' is not in the production shape")
        return changes

    def plan_client(self, spec: ClientSpec) -> list[Change]:
        """Plan one client. Returns its changes, so the caller can see whether it needs a write."""
        changes = self.section(f"client '{spec.client_id}' — {spec.kind}")
        live = self.find_client(spec.client_id)
        if live is None:
            changes += self._plan_new_client(spec)
            return changes

        uuid = live["id"]
        field_diff = {
            k: v
            for k, v in spec.fields.items()
            if k not in spec.unmanaged_fields and not _equal(v, live.get(k))
        }
        if (
            spec.value_env
            and "publicClient" in field_diff
            and _normalise(live.get("publicClient")) == "true"
        ):
            if not os.environ.get(spec.value_env):
                self.problems.append(
                    f"{spec.client_id}: switching it to confidential needs ${spec.value_env} in "
                    f"this process's environment -- the value the frontend has in the host .env "
                    f"-- or Keycloak and the frontend would hold different secrets. Nothing about "
                    f"this client is written."
                )
            else:
                self.followup_notes.append(
                    f"'{spec.client_id}' becomes confidential with the secret from "
                    f"${spec.value_env} (not printed). The frontend must already send that value "
                    f"(docs/archive/OAUTH2_CONFIDENTIAL_CLIENT_MIGRATION.md)."
                )
        attributes = live.get("attributes") or {}
        attribute_diff = {
            k: v for k, v in spec.attributes.items() if not _equal(v, attributes.get(k))
        }
        missing_redirects = [
            u for u in spec.redirect_uris if u not in (live.get("redirectUris") or [])
        ]
        missing_origins = [o for o in spec.web_origins if o not in (live.get("webOrigins") or [])]
        retired_redirects = [
            u for u in spec.withheld_redirect_uris if u in (live.get("redirectUris") or [])
        ]
        retired_origins = [
            o for o in spec.withheld_web_origins if o in (live.get("webOrigins") or [])
        ]
        for key, value in field_diff.items():
            changes.append(
                Change(
                    f"~ {key}: {_normalise(live.get(key)) or '<absent>'} -> {_normalise(value)}",
                    lambda: None,
                )
            )
        if spec.value_env and "publicClient" in field_diff:
            changes.append(
                Change(
                    f"~ secret: set from ${spec.value_env} (the value is not printed)", lambda: None
                )
            )
        for key, value in attribute_diff.items():
            changes.append(
                Change(
                    f"~ attribute {key}: {attributes.get(key, '<absent>')} -> {value!r}",
                    lambda: None,
                )
            )
        for uri in missing_redirects:
            changes.append(Change(f"+ redirect URI {uri}", lambda: None))
        for origin in missing_origins:
            changes.append(Change(f"+ web origin {origin}", lambda: None))
        for uri in retired_redirects:
            reason = spec.withheld_redirect_uri_reasons.get(uri, spec.withheld_reason)
            changes.append(Change(f"- redirect URI {uri} withheld ({reason})", lambda: None))
        for origin in retired_origins:
            changes.append(
                Change(f"- web origin {origin} withheld ({spec.withheld_reason})", lambda: None)
            )
        if (
            field_diff
            or attribute_diff
            or missing_redirects
            or missing_origins
            or retired_redirects
            or retired_origins
        ):
            changes.append(
                Change(
                    "  (one update of the client representation)",
                    lambda lv=live: self._update_client(spec, lv),
                )
            )
        for uri in sorted(
            set(live.get("redirectUris") or [])
            - set(spec.redirect_uris)
            - set(spec.withheld_redirect_uris)
        ):
            self.reports.append(
                f"{spec.client_id}: redirect URI '{uri}' is not in the production shape"
            )
        for origin in sorted(
            set(live.get("webOrigins") or [])
            - set(spec.web_origins)
            - set(spec.withheld_web_origins)
        ):
            self.reports.append(
                f"{spec.client_id}: web origin '{origin}' is not in the production shape"
            )

        changes += self._plan_scope_assignments(spec, uuid)
        changes += self._mapper_changes(
            spec.client_id,
            f"clients/{uuid}",
            spec.mappers,
            self.kc.get(f"clients/{uuid}/protocol-mappers/models") or [],
            exact=spec.exact_mappers,
        )
        changes += self._plan_client_roles(spec, uuid)
        changes += self._plan_role_scope(spec, uuid)
        changes += self._plan_service_account_roles(spec, uuid)
        return changes

    def _plan_new_client(self, spec: ClientSpec) -> list[Change]:
        changes = [Change(f"+ create client '{spec.client_id}'", lambda: self._create_client(spec))]
        for uri in spec.redirect_uris:
            changes.append(Change(f"  redirect URI {uri}", lambda: None))
        for origin in spec.web_origins:
            changes.append(Change(f"  web origin {origin}", lambda: None))
        changes.append(
            Change(
                f"= default scopes [{', '.join(spec.default_scopes)}], optional scopes "
                f"[{', '.join(spec.optional_scopes)}] — exactly; the realm defaults Keycloak attaches "
                f"on creation are this run's own side effect and are replaced",
                lambda: self._converge_new_client_scopes(spec),
            )
        )
        for mapper in spec.mappers:
            changes.append(
                Change(
                    f"+ mapper '{mapper['name']}' -> {self._mapper_summary(mapper)}",
                    lambda m=mapper: self._create_mapper(
                        f"clients/{self.client_uuid(spec.client_id)}", m
                    ),
                )
            )
        for role in spec.client_roles:
            changes.append(
                Change(
                    f"+ client role '{role['name']}'",
                    lambda r=role: self.kc.write(
                        "create",
                        f"clients/{self.client_uuid(spec.client_id)}/roles",
                        dict(r),
                        f"client role '{r['name']}' created",
                    ),
                )
            )
        if spec.realm_role_scope is not None:
            changes.append(
                Change(
                    f"= realm-role scope exactly [{', '.join(spec.realm_role_scope)}] "
                    f"(fullScopeAllowed off, REQ-SEC-035)",
                    lambda: self._converge_role_scope(spec, self.client_uuid(spec.client_id)),
                )
            )
        if spec.service_account_roles:
            changes.append(
                Change(
                    f"+ service-account roles {self._role_summary(spec.service_account_roles)}",
                    lambda: self._grant_service_account_roles(
                        spec, self.client_uuid(spec.client_id), spec.service_account_roles
                    ),
                    service_account=True,
                )
            )
        if spec.env_vars_to_fill:
            self.followup_notes.append(self._confidential_client_note(spec))
        return changes

    @staticmethod
    def _role_summary(roles: dict[str, list[str]]) -> str:
        return ", ".join(
            f"{container}:{name}" for container, names in sorted(roles.items()) for name in names
        )

    def _confidential_client_note(self, spec: ClientSpec) -> str:
        if spec.credential_hint:
            return (
                f"'{spec.client_id}' is created confidential, so Keycloak generates its client "
                f"secret. It is NOT printed here: read it in the Admin Console -> Clients -> "
                f"{spec.client_id} -> Credentials; {spec.credential_hint}"
            )
        return (
            f"'{spec.client_id}' is created confidential, so Keycloak generates its client "
            f"secret. It is NOT printed here: read it in the Admin Console -> Clients -> "
            f"{spec.client_id} -> Credentials, and put it into "
            f"{', '.join(spec.env_vars_to_fill)} in the host .env{spec.env_doc_hint}, then "
            f"re-render env.d and restart the consumer."
        )

    def _create_client(self, spec: ClientSpec) -> None:
        payload = {
            "clientId": spec.client_id,
            **spec.create_only,
            **spec.fields,
            "attributes": dict(spec.attributes),
            "redirectUris": list(spec.redirect_uris),
            "webOrigins": list(spec.web_origins),
            "defaultClientScopes": list(spec.default_scopes),
            "optionalClientScopes": list(spec.optional_scopes),
        }
        if spec.value_env and os.environ.get(spec.value_env):
            payload["secret"] = os.environ[spec.value_env]
        self.kc.write("create", "clients", payload, f"client '{spec.client_id}' created")
        self._write_attributes_ignored_on_creation(spec)
        if spec.env_vars_to_fill and not (spec.value_env and os.environ.get(spec.value_env)):
            print(f"  NOTE: {self._confidential_client_note(spec)}")

    def _write_attributes_ignored_on_creation(self, spec: ClientSpec) -> None:
        """Update the attributes a create did not store; Keycloak 26 keeps its own
        `backchannel.logout.session.required` on creation."""
        created = self.find_client(spec.client_id)
        if created is None:
            return
        stored = created.get("attributes") or {}
        ignored = {k: v for k, v in spec.attributes.items() if not _equal(v, stored.get(k))}
        if ignored:
            self.kc.write(
                "update",
                f"clients/{created['id']}",
                _redact({**created, "attributes": {**stored, **ignored}}),
                f"client '{spec.client_id}': {', '.join(sorted(ignored))} set after creation",
            )

    def _update_client(self, spec: ClientSpec, planned_live: dict) -> None:
        live = self.find_client(spec.client_id) or planned_live
        switching_to_confidential = (
            spec.value_env is not None
            and _normalise(live.get("publicClient")) == "true"
            and not spec.fields.get("publicClient", True)
        )
        payload = dict(live)
        payload.update({k: v for k, v in spec.fields.items() if k not in spec.unmanaged_fields})
        payload["attributes"] = {**(live.get("attributes") or {}), **spec.attributes}
        payload["redirectUris"] = [
            u
            for u in list(live.get("redirectUris") or [])
            + [u for u in spec.redirect_uris if u not in (live.get("redirectUris") or [])]
            if u not in spec.withheld_redirect_uris
        ]
        payload["webOrigins"] = [
            o
            for o in list(live.get("webOrigins") or [])
            + [o for o in spec.web_origins if o not in (live.get("webOrigins") or [])]
            if o not in spec.withheld_web_origins
        ]
        payload = _redact(payload)
        if switching_to_confidential:
            payload["secret"] = os.environ[spec.value_env]
        self.kc.write(
            "update", f"clients/{live['id']}", payload, f"client '{spec.client_id}' updated"
        )

    def _assigned_scopes(self, uuid: str) -> tuple[dict[str, str], dict[str, str]]:
        """name -> id of the client's default and optional scopes."""
        default = {
            s.get("name"): s.get("id")
            for s in (self.kc.get(f"clients/{uuid}/default-client-scopes") or [])
        }
        optional = {
            s.get("name"): s.get("id")
            for s in (self.kc.get(f"clients/{uuid}/optional-client-scopes") or [])
        }
        return default, optional

    def _link_scope(self, uuid: str, kind: str, name: str) -> None:
        self.kc.link(
            f"clients/{uuid}/{kind}-client-scopes/{self.scope_id(name)}",
            f"'{name}' assigned as {kind}",
        )

    def _unlink_scope(self, uuid: str, kind: str, name: str, scope_id: str, why: str) -> None:
        self.kc.delete(f"clients/{uuid}/{kind}-client-scopes/{scope_id}", f"'{name}' {why}")

    def _converge_new_client_scopes(self, spec: ClientSpec) -> None:
        uuid = self.client_uuid(spec.client_id)
        default, optional = self._assigned_scopes(uuid)
        for name, scope_id in default.items():
            if name not in spec.default_scopes:
                self._unlink_scope(uuid, "default", name, scope_id, "removed (creation default)")
        for name, scope_id in optional.items():
            if name not in spec.optional_scopes:
                self._unlink_scope(uuid, "optional", name, scope_id, "removed (creation default)")
        for name in spec.default_scopes:
            if name not in default:
                self._link_scope(uuid, "default", name)
        for name in spec.optional_scopes:
            if name not in optional:
                self._link_scope(uuid, "optional", name)

    def _plan_scope_assignments(self, spec: ClientSpec, uuid: str) -> list[Change]:
        changes: list[Change] = []
        default, optional = self._assigned_scopes(uuid)
        for kind, wanted, have, other in (
            ("default", spec.default_scopes, default, optional),
            ("optional", spec.optional_scopes, optional, default),
        ):
            for name in wanted:
                if name in have:
                    continue
                if name in other:
                    changes.append(
                        Change(
                            f"~ scope '{name}': {'optional' if kind == 'default' else 'default'} "
                            f"-> {kind}",
                            lambda n=name, k=kind, sid=other[name]: (
                                self._unlink_scope(
                                    uuid,
                                    "optional" if k == "default" else "default",
                                    n,
                                    sid,
                                    "moved",
                                ),
                                self._link_scope(uuid, k, n),
                            ),
                        )
                    )
                else:
                    changes.append(
                        Change(
                            f"+ {kind} scope '{name}'",
                            lambda n=name, k=kind: self._link_scope(uuid, k, n),
                        )
                    )
        for name in spec.withheld_scopes:
            reason = (
                spec.withheld_scope_reasons.get(name)
                or spec.withheld_scope_reason
                or spec.withheld_reason
            )
            for kind, have in (("default", default), ("optional", optional)):
                if name in have:
                    changes.append(
                        Change(
                            f"- {kind} scope '{name}' withheld ({reason})",
                            lambda n=name, k=kind, sid=have[name]: self._unlink_scope(
                                uuid, k, n, sid, "withheld"
                            ),
                        )
                    )
        wanted_all = (
            set(spec.default_scopes) | set(spec.optional_scopes) | set(spec.withheld_scopes)
        )
        for kind, have in (("default", default), ("optional", optional)):
            for name in sorted(n for n in have if n not in wanted_all):
                self.reports.append(
                    f"{spec.client_id}: {kind} scope '{name}' is not in the production shape"
                )
        return changes

    def _plan_client_roles(self, spec: ClientSpec, uuid: str) -> list[Change]:
        if not spec.client_roles:
            return []
        present = {r.get("name") for r in (self.kc.get(f"clients/{uuid}/roles") or [])}
        return [
            Change(
                f"+ client role '{role['name']}'",
                lambda r=role: self.kc.write(
                    "create", f"clients/{uuid}/roles", dict(r), f"client role '{r['name']}' created"
                ),
            )
            for role in spec.client_roles
            if role["name"] not in present
        ]

    def _plan_role_scope(self, spec: ClientSpec, uuid: str) -> list[Change]:
        if spec.realm_role_scope is None:
            return []
        assigned = {
            r.get("name") for r in (self.kc.get(f"clients/{uuid}/scope-mappings/realm") or [])
        }
        missing = [n for n in spec.realm_role_scope if n not in assigned]
        surplus = sorted(assigned - set(spec.realm_role_scope))
        if not missing and not surplus:
            return []
        text = "= realm-role scope:"
        if missing:
            text += f" grant {', '.join(missing)}"
        if surplus:
            text += (
                f"{';' if missing else ''} take back {', '.join(surplus)} (REQ-SEC-035: a "
                f"role added by hand does not survive a provisioning run)"
            )
        return [Change(text, lambda: self._converge_role_scope(spec, uuid))]

    def _converge_role_scope(self, spec: ClientSpec, uuid: str) -> None:
        assigned = self.kc.get(f"clients/{uuid}/scope-mappings/realm") or []
        names = {r.get("name") for r in assigned}
        realm_roles = {r.get("name"): r for r in (self.kc.get("roles") or [])}
        missing = [n for n in spec.realm_role_scope if n not in names]
        unknown = [n for n in missing if n not in realm_roles]
        if unknown:
            raise KcadmError(
                f"the realm has no role(s) {unknown}; with fullScopeAllowed off the "
                f"token would carry nothing for them"
            )
        if missing:
            self.kc.write(
                "create",
                f"clients/{uuid}/scope-mappings/realm",
                [{"id": realm_roles[n]["id"], "name": n} for n in missing],
                f"realm roles granted to the client scope: {', '.join(missing)}",
            )
        surplus = [r for r in assigned if r.get("name") not in spec.realm_role_scope]
        if surplus:
            self.kc.delete(
                f"clients/{uuid}/scope-mappings/realm",
                "realm roles taken back: "
                + ", ".join(sorted(r.get("name") or "?" for r in surplus)),
                surplus,
            )

    def _service_account_state(self, uuid: str) -> tuple[str, dict[str, set[str]]]:
        """The service-account user's id and its realm role names, keyed `<realm>`."""
        user = self.kc.get(f"clients/{uuid}/service-account-user") or {}
        user_id = user["id"]
        held: dict[str, set[str]] = {
            "<realm>": {
                r.get("name") for r in (self.kc.get(f"users/{user_id}/role-mappings/realm") or [])
            }
        }
        return user_id, held

    def _held_client_roles(self, user_id: str, container: str) -> set[str]:
        container_uuid = self.client_uuid(container)
        return {
            r.get("name")
            for r in (self.kc.get(f"users/{user_id}/role-mappings/clients/{container_uuid}") or [])
        }

    def _manual_roles(
        self, spec: ClientSpec, roles: dict[str, list[str]], problem: str, instruction: str
    ) -> None:
        """Hand a role change the provisioning identity cannot make to the operator."""
        lines = [
            (
                f"{spec.client_id}: service-account roles could not be {problem} — this needs an "
                f"identity holding manage-users (the provisioning client deliberately does not). "
                f"By hand: Admin Console -> Clients -> {spec.client_id} -> Service account "
                f"roles -> {instruction}"
            )
        ]
        for container, names in sorted(roles.items()):
            for name in names:
                source = "realm role" if container == "<realm>" else f"client '{container}' role"
                lines.append(f"      {source} '{name}'")
        self.manual.append("\n".join(lines))

    def _manual_grant(self, spec: ClientSpec, missing: dict[str, list[str]], reason: str) -> None:
        self._manual_roles(spec, missing, reason, "Assign role:")

    def _manual_withdrawal(
        self, spec: ClientSpec, surplus: dict[str, list[str]], reason: str
    ) -> None:
        self._manual_roles(spec, surplus, reason, "select and Unassign, if held:")

    def _plan_service_account_roles(self, spec: ClientSpec, uuid: str) -> list[Change]:
        granted = spec.service_account_roles or {}
        withheld = spec.withheld_service_account_roles
        if not granted and not withheld:
            return []
        try:
            user_id, held = self._service_account_state(uuid)
            for container in {*granted, *withheld} - {"<realm>"}:
                held[container] = self._held_client_roles(user_id, container)
        except (KcadmError, KeyError):
            if granted:
                self._manual_grant(spec, granted, "read")
            if withheld:
                self._manual_withdrawal(spec, withheld, "read")
            return []
        missing = {
            c: [n for n in names if n not in held.get(c, set())] for c, names in granted.items()
        }
        missing = {c: names for c, names in missing.items() if names}
        surplus = {
            c: [n for n in names if n in held.get(c, set())] for c, names in withheld.items()
        }
        surplus = {c: names for c, names in surplus.items() if names}
        changes: list[Change] = []
        if missing:
            changes.append(
                Change(
                    f"+ service-account roles {self._role_summary(missing)}",
                    lambda: self._grant_service_account_roles(spec, uuid, missing),
                    service_account=True,
                )
            )
        if surplus:
            changes.append(
                Change(
                    f"- service-account roles {self._role_summary(surplus)} withdrawn "
                    f"({spec.withheld_service_account_reason})",
                    lambda: self._withdraw_service_account_roles(spec, uuid, surplus),
                    service_account=True,
                )
            )
        return changes

    def _role_container(
        self, user_id: str, container: str, held: dict[str, set[str]]
    ) -> tuple[dict[str, dict], str, set[str]]:
        """One container's roles by name, the user's role-mapping path there, and the names held."""
        if container == "<realm>":
            available = {r.get("name"): r for r in (self.kc.get("roles") or [])}
            return available, f"users/{user_id}/role-mappings/realm", held["<realm>"]
        container_uuid = self.client_uuid(container)
        available = {
            r.get("name"): r for r in (self.kc.get(f"clients/{container_uuid}/roles") or [])
        }
        return (
            available,
            f"users/{user_id}/role-mappings/clients/{container_uuid}",
            self._held_client_roles(user_id, container),
        )

    def _withdraw_service_account_roles(
        self, spec: ClientSpec, uuid: str, roles: dict[str, list[str]]
    ) -> None:
        try:
            user_id, held = self._service_account_state(uuid)
            for container, names in sorted(roles.items()):
                available, path, have = self._role_container(user_id, container, held)
                take = [available[n] for n in names if n in have and n in available]
                if take:
                    self.kc.delete(
                        path,
                        f"service-account roles withdrawn: {', '.join(r['name'] for r in take)}",
                        [{"id": r["id"], "name": r["name"]} for r in take],
                    )
        except (KcadmError, KeyError) as error:
            print(f"  could not withdraw: {str(error).splitlines()[0]}")
            self._manual_withdrawal(spec, roles, "withdrawn")

    def _grant_service_account_roles(
        self, spec: ClientSpec, uuid: str, roles: dict[str, list[str]]
    ) -> None:
        try:
            user_id, held = self._service_account_state(uuid)
            for container, names in sorted(roles.items()):
                available, path, have = self._role_container(user_id, container, held)
                grant = [available[n] for n in names if n not in have and n in available]
                absent = [n for n in names if n not in available]
                if absent:
                    raise KcadmError(f"container '{container}' has no role(s) {absent}")
                if grant:
                    self.kc.write(
                        "create",
                        path,
                        [{"id": r["id"], "name": r["name"]} for r in grant],
                        f"service-account roles granted: {', '.join(r['name'] for r in grant)}",
                    )
        except (KcadmError, KeyError) as error:
            print(f"  could not grant: {str(error).splitlines()[0]}")
            self._manual_grant(spec, roles, "granted")

    def plan_retired(self) -> None:
        """Delete the retired Android client and its DPoP policy and profile, ADR-0268.

        The policy goes first, so the profile is no longer referenced and the client no longer
        matched; every other policy and profile is carried forward.
        """
        changes = self.section(
            f"retired — '{RETIRED_CLIENT_ID}' and its DPoP policy and profile (ADR-0268)"
        )
        policies = kcadm.read_list(self.kc, "client-policies/policies", "policies")
        if any(p.get("name") == RETIRED_DPOP_POLICY for p in policies):
            changes.append(
                Change(
                    f"- policy '{RETIRED_DPOP_POLICY}' detached ({RETIRED_REASON}; "
                    f"{len(policies) - 1} other policy(ies) carried forward)",
                    lambda: self._remove_named(
                        "client-policies/policies", "policies", RETIRED_DPOP_POLICY
                    ),
                )
            )
        profiles = kcadm.read_list(self.kc, "client-policies/profiles", "profiles")
        if any(p.get("name") == RETIRED_DPOP_PROFILE for p in profiles):
            changes.append(
                Change(
                    f"- profile '{RETIRED_DPOP_PROFILE}' removed ({RETIRED_REASON}; "
                    f"{len(profiles) - 1} other profile(s) carried forward)",
                    lambda: self._remove_named(
                        "client-policies/profiles", "profiles", RETIRED_DPOP_PROFILE
                    ),
                )
            )
        if self.find_client(RETIRED_CLIENT_ID) is not None:
            changes.append(
                Change(
                    f"- client '{RETIRED_CLIENT_ID}' deleted with its roles, mappers and scope "
                    f"mappings ({RETIRED_REASON})",
                    self._delete_retired_client,
                )
            )

    def plan_retired_realm_roles(self) -> None:
        """Delete the retired `Officer` realm role, ADR-0300; Keycloak drops its user mappings."""
        changes = self.section(f"retired — realm role '{RETIRED_REALM_ROLE}' (ADR-0300)")
        present = {role.get("name") for role in (self.kc.get("roles") or [])}
        if RETIRED_REALM_ROLE in present:
            changes.append(
                Change(
                    f"- realm role '{RETIRED_REALM_ROLE}' deleted with its user mappings "
                    f"({RETIRED_ROLE_REASON})",
                    lambda: self.kc.delete(
                        f"roles/{RETIRED_REALM_ROLE}", f"realm role '{RETIRED_REALM_ROLE}' deleted"
                    ),
                )
            )

    def plan_retired_application_roles(self) -> None:
        """Delete the three retired application realm roles, ADR-0355, and keep `Admin`.

        Keycloak drops each role's user mappings and its place in the default-role composite, so
        no token carries it and a new account no longer holds KRT Member. The runbook's final
        roster sync must have run first; the rollback script recreates them from `user_roles`.
        The realm role `Admin` stays as the admin-OTP marker; a realm without it is a manual step.
        """
        changes = self.section("retired — the application realm roles (ADR-0355)")
        present = {role.get("name"): role for role in (self.kc.get("roles") or [])}
        if ADMIN_OTP_ROLE not in present:
            self.manual.append(
                f"realm role '{ADMIN_OTP_ROLE}' is missing: create it and map every Basetool admin "
                f"to it by hand, the admin OTP is conditioned on it (REQ-SEC-082)"
            )
        default_role = self.default_role_name()
        for name in RETIRED_APPLICATION_ROLES:
            if name in present:
                changes.append(
                    Change(
                        f"- realm role '{name}' deleted with its user mappings and its place in "
                        f"'{default_role}' ({RETIRED_APPLICATION_ROLES_REASON})",
                        lambda n=name, rid=present[name]["id"]: self.kc.delete(
                            f"roles-by-id/{rid}", f"realm role '{n}' deleted"
                        ),
                    )
                )

    def _remove_named(self, path: str, key: str, name: str) -> None:
        current = kcadm.read_list(self.kc, path, key)
        remaining = [entry for entry in current if entry.get("name") != name]
        if len(remaining) != len(current):
            self.kc.write("update", path, {key: remaining}, f"'{name}' removed")

    def _delete_retired_client(self) -> None:
        client = self.find_client(RETIRED_CLIENT_ID)
        if client is not None:
            self.kc.delete(f"clients/{client['id']}", f"client '{RETIRED_CLIENT_ID}' deleted")

    def plan_reports(self) -> None:
        managed = {s.client_id for s in self.specs} | {RETIRED_CLIENT_ID}
        for client in self.kc.get("clients") or []:
            client_id = client.get("clientId")
            if client_id in BUILTIN_CLIENTS or client_id in managed:
                continue
            hint = " (pass --grafana-origin to manage it)" if client_id == "grafana" else ""
            self.reports.append(f"client '{client_id}' is not in the production shape{hint}")
        foreign = [
            p.get("name")
            for p in kcadm.read_list(self.kc, "client-policies/policies", "policies")
            if p.get("name") != RETIRED_DPOP_POLICY
        ]
        if foreign:
            self.reports.append(
                f"client policies not in the production shape (kept): "
                f"{', '.join(sorted(str(n) for n in foreign))}"
            )
        realm_defaults = {
            s.get("name") for s in (self.kc.get("default-default-client-scopes") or [])
        }
        for name in AUDIENCE_SCOPES:
            if name in realm_defaults:
                self.reports.append(
                    f"'{name}' is a realm DEFAULT client scope — every client created from now "
                    f"on inherits its audience. Production removed it (hardening step 9a); remove "
                    f"it here by hand: Client scopes -> {name} -> Assigned type: None"
                )

    def change_count(self) -> int:
        """The differences the plan lists — detail and bookkeeping lines are not counted."""
        return sum(
            1 for _, section in self.sections for c in section if not c.text.startswith("  ")
        )

    def has_changes(self) -> bool:
        return any(section for _, section in self.sections)

    def print_plan(self) -> None:
        total = len(self.sections)
        for number, (title, section) in enumerate(self.sections, 1):
            print(f"[{number}/{total}] {title}")
            if not section:
                print("  in shape")
            for change in section:
                if not change.text.startswith("  ("):
                    print(f"  {change.text}")

    def print_tail(self) -> None:
        if self.reports:
            print("\n[only on this realm — reported, never deleted]")
            for line in self.reports:
                print(f"  - {line}")
        if self.followup_notes:
            print("\n[secrets]")
            for line in self.followup_notes:
                print(f"  - {line}")
        if self.manual:
            print("\n[manual]")
            for line in self.manual:
                print(f"  - {line}")
        if self.problems:
            print("\n[problems]")
            for line in self.problems:
                print(f"  PROBLEM: {line}")

    def execute(self) -> None:
        for title, section in self.sections:
            if section:
                print(f"-- {title}")
            for change in section:
                change.action()


def main() -> int:
    parser = argparse.ArgumentParser(
        description="Bring a Keycloak realm to the production shape of the Basetool's clients, "
        "scopes, policies and token settings. Dry run unless --apply."
    )
    parser.add_argument("--realm", default="basetool", help="target realm (default: basetool)")
    parser.add_argument(
        "--public-origin",
        required=True,
        help="the environment's web origin, e.g. https://basetool.example — "
        "feeds the frontend's and the app's redirect URIs and web origins",
    )
    parser.add_argument(
        "--grafana-origin",
        help="Grafana's origin; when given, the `grafana` OAuth client is "
        "managed too, otherwise it is left alone",
    )
    parser.add_argument(
        "--frontend-client",
        choices=("public", "confidential"),
        help="converge basetool-frontend's client type (ADR-0001); without it the "
        "type of an existing client is left as it is. `confidential` needs "
        "KEYCLOAK_FRONTEND_CLIENT_SECRET in the environment when it switches "
        "a public client",
    )
    parser.add_argument(
        "--external-clients",
        type=Path,
        default=EXTERNAL_CLIENTS_FILE,
        help="the approved third-party clients to create from the template "
        "(default: scripts/keycloak/external-clients.json)",
    )
    parser.add_argument(
        "--seed-client",
        action="store_true",
        help="also manage the testing-only `basetool-seed` client that "
        "scripts/seed-briefing.py signs in with; refused for a production "
        "origin (ADR-0279)",
    )
    parser.add_argument(
        "--apply",
        action="store_true",
        help="write the planned changes (default: dry run, writes nothing)",
    )
    parser.add_argument(
        "--container",
        default="keycloak",
        help="Keycloak container for the default `docker exec` prefix",
    )
    parser.add_argument(
        "--kcadm-command",
        help="the whole kcadm invocation, e.g. the rootless-Podman string of "
        "docs/keycloak/README.md (also used by the tests)",
    )
    args = parser.parse_args()

    public_origin = validate_origin(args.public_origin, "--public-origin")
    grafana_origin = (
        validate_origin(args.grafana_origin, "--grafana-origin") if args.grafana_origin else None
    )
    if args.seed_client:
        reject_production_origin(public_origin)
    prefix = (
        shlex.split(args.kcadm_command)
        if args.kcadm_command
        else ["docker", "exec", "-i", args.container, "/opt/keycloak/bin/kcadm.sh"]
    )
    kc = RealmKcadm(prefix, args.realm, dry_run=False)
    specs = client_specs(
        args.realm,
        public_origin,
        grafana_origin,
        args.frontend_client,
        load_external_clients(args.external_clients),
        args.seed_client,
    )

    mode = "APPLY" if args.apply else "DRY RUN — nothing is written"
    print(
        f"Keycloak realm '{args.realm}' -> production shape, public origin {public_origin} "
        f"[{mode}]\n"
    )
    try:
        planner = Planner(kc, args.realm, specs)
        planner.plan()
        planner.print_plan()
        if not args.apply:
            planner.print_tail()
            if planner.problems:
                return 1
            if planner.has_changes():
                print(
                    f"\n{planner.change_count()} change(s) planned. Review them, then re-run "
                    f"with --apply."
                )
                return 2
            print("\nThe realm is in the production shape. Nothing to do.")
            return 3 if planner.manual else 0
        if planner.problems:
            planner.print_tail()
            print("\nNot applying: fix the problems above first.", file=sys.stderr)
            return 1
        if not planner.has_changes():
            planner.print_tail()
            print("\nNo changes: the realm is already in the production shape.")
            return 3 if planner.manual else 0

        print("\n[apply]")
        planner.execute()
        print("\n[verify] re-planning against the realm as it is now")
        check = Planner(kc, args.realm, specs)
        check.plan()
        check.manual = []
        check.print_tail()
        remaining = [
            (title, change)
            for title, section in check.sections
            for change in section
            if not (change.service_account and planner.manual)
        ]
        if remaining or check.problems:
            for title, change in remaining:
                print(f"  STILL PLANNED ({title}): {change.text.strip()}")
            print("\nFAILED: the realm is not in shape after applying.", file=sys.stderr)
            return 1
        if planner.manual:
            print("\n[manual]")
            for line in planner.manual:
                print(f"  - {line}")
            print("\nApplied, except the service-account roles above.")
            return 3
        print("\nApplied. A second run reports no changes.")
        return 0
    except KcadmError as error:
        print(f"\nFAILED: {error}", file=sys.stderr)
        print("Fix the cause and re-run; the script is idempotent.", file=sys.stderr)
        return 1


if __name__ == "__main__":
    sys.exit(main())
