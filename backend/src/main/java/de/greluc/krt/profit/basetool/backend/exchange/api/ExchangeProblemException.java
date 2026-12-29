/*
 * Profit Basetool - squadron-management web app.
 * Copyright (C) 2026 Lucas Greuloch
 *
 * SPDX-License-Identifier: GPL-3.0-only
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, version 3.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program.  If not, see <https://www.gnu.org/licenses/>.
 */

package de.greluc.krt.profit.basetool.backend.exchange.api;

import de.greluc.krt.profit.basetool.backend.kernel.DomainProblem;
import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeRouteProblemCode;
import java.util.Map;
import java.util.Set;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Unmodifiable;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;

/**
 * A refusal of the exchange layer carrying a code of the exchange error registry, which the ingest
 * gateway passes on to the client unchanged (REQ-XCH-011, REQ-XCH-025); the gate's refusals carry
 * the code and status the gateway's own gate answers for the same situation.
 *
 * <p>The status and code are per instance; the title and detail come from {@code
 * problem.<code>.title} and {@code .detail}.
 */
public final class ExchangeProblemException extends DomainProblem {

  /** A feed cursor older than the retained changes, or not one the server issued. */
  public static final String CURSOR_EXPIRED = "CURSOR_EXPIRED";

  /** A member without a bank role, a grant and a request waiting for their approval. */
  public static final String NOT_BANK_STAFF = "NOT_BANK_STAFF";

  /** A change set that removes more than the mass-change guard allows without confirmation. */
  public static final String MASS_CHANGE_CONFIRMATION_REQUIRED =
      "MASS_CHANGE_CONFIRMATION_REQUIRED";

  /** An idempotency key that stands for another request of the client (REQ-XCH-045). */
  public static final String IDEMPOTENCY_KEY_REUSED = "IDEMPOTENCY_KEY_REUSED";

  /** The global exchange switch is off. */
  public static final String EXCHANGE_DISABLED = "EXCHANGE_DISABLED";

  /** The bank switch is off while the global switch is on (REQ-BXCH-006). */
  public static final String BANK_EXCHANGE_DISABLED = "BANK_EXCHANGE_DISABLED";

  /** The job-order family switch is off while the global switch is on (REQ-OXCH-009). */
  public static final String JOB_ORDER_EXCHANGE_DISABLED = "JOB_ORDER_EXCHANGE_DISABLED";

  /** The job-order writes switch is off while the family switch is on (REQ-OXCH-009). */
  public static final String JOB_ORDER_WRITES_DISABLED = "JOB_ORDER_WRITES_DISABLED";

  /**
   * A job-order create names a pair the member may not create for: an unknown unit, a requesting
   * unit the member does not write for, or a responsible unit that is not an eligible Profit unit
   * (REQ-OXCH-004).
   */
  public static final String JOB_ORDER_UNITS_NOT_OFFERED = "JOB_ORDER_UNITS_NOT_OFFERED";

  /**
   * A job-order create while the member holds the open-order cap of open orders they created
   * through clients (REQ-OXCH-009).
   */
  public static final String JOB_ORDER_OPEN_ORDER_CAP = "JOB_ORDER_OPEN_ORDER_CAP";

  /**
   * A job-order create once the member created the daily create cap of orders through clients
   * within the UTC day (REQ-OXCH-009).
   */
  public static final String JOB_ORDER_DAILY_CREATE_CAP = "JOB_ORDER_DAILY_CREATE_CAP";

  /**
   * A client write on an existing job order whose responsibility no longer fits the Profit
   * hierarchy (REQ-OXCH-005, REQ-ORDERS-055).
   */
  public static final String JOB_ORDER_RESPONSIBILITY_INVALID = "JOB_ORDER_RESPONSIBILITY_INVALID";

  /** A client write on an existing job order whose status does not admit it (REQ-OXCH-005). */
  public static final String JOB_ORDER_CLOSED = "JOB_ORDER_CLOSED";

  /**
   * A client's cancel of a job order a money operation of which was accepted already
   * (REQ-OXCH-006).
   */
  public static final String JOB_ORDER_MONEY_STARTED = "JOB_ORDER_MONEY_STARTED";

  /**
   * A client's target change of a job order to an amount at or below its net handover
   * (REQ-OXCH-007).
   */
  public static final String JOB_ORDER_TARGET_TOO_LOW = "JOB_ORDER_TARGET_TOO_LOW";

  /** A share code opens no trade route. */
  public static final String TRADE_ROUTE_SHARE_NOT_FOUND = "TRADE_ROUTE_SHARE_NOT_FOUND";

  /** The member has no saved trade route with the id. */
  public static final String TRADE_ROUTE_NOT_FOUND = "TRADE_ROUTE_NOT_FOUND";

  /** The problem member that points at the refused reference. */
  public static final String POINTER = "pointer";

  /** The relayed client is not in the registry. */
  public static final String CLIENT_NOT_ALLOWED = "CLIENT_NOT_ALLOWED";

  /** The relayed client is suspended in the registry. */
  public static final String CLIENT_SUSPENDED = "CLIENT_SUSPENDED";

  /** The member disconnected the calling installation. */
  public static final String INSTALLATION_REVOKED = "INSTALLATION_REVOKED";

  /** The member disconnected the client at or after the relayed connection time. */
  public static final String CLIENT_REVOKED = "CLIENT_REVOKED";

  /** The needed capability was not relayed or is not granted to the client. */
  public static final String SCOPE_MISSING = "SCOPE_MISSING";

  /** A catalogue snapshot version that expired or was purged (REQ-CATX-007). */
  public static final String CATALOG_VERSION_EXPIRED = "CATALOG_VERSION_EXPIRED";

  /** A catalogue domain whose first snapshot is not built yet (REQ-CATX-004). */
  public static final String CATALOG_NOT_READY = "CATALOG_NOT_READY";

  /** A loadout on a ship whose type carries none at present (REQ-LXCH-004, REQ-LXCH-011). */
  public static final String LOADOUT_DORMANT = "LOADOUT_DORMANT";

  /** A code that opens nothing: unknown, malformed and ended alike (REQ-LXCH-011). */
  public static final String SHARE_NOT_FOUND = "SHARE_NOT_FOUND";

  /** A take-over onto a ship of another type than the shared loadout's (REQ-LXCH-011). */
  public static final String SHIP_TYPE_MISMATCH = "SHIP_TYPE_MISMATCH";

  /** A take-over of a loadout with a stale entry or paint (REQ-LXCH-011). */
  public static final String SHARE_NOT_COPYABLE = "SHARE_NOT_COPYABLE";

  /** The seconds a client waits before asking again for a domain that is not ready. */
  static final long CATALOG_RETRY_AFTER_SECONDS = 900;

  /** The registry mirror or the revocations cannot be read, so the request fails closed. */
  public static final String REGISTRY_UNAVAILABLE = "REGISTRY_UNAVAILABLE";

  /**
   * The codes a correctly behaving client receives on every poll, as its documented answer rather
   * than a fault (REQ-OBS-001).
   */
  private static final Set<String> ROUTINE_CODES = Set.of(NOT_BANK_STAFF);

  private final HttpStatus status;
  private final String code;
  private final Map<String, String> headers;
  private final Map<String, Object> properties;

  /**
   * Creates the refusal.
   *
   * @param status the HTTP status
   * @param code the exchange error code
   * @param message the log message, never shown to the client
   */
  public ExchangeProblemException(
      @NotNull HttpStatus status, @NotNull String code, @NotNull String message) {
    this(status, code, message, Map.of(), Map.of());
  }

  /**
   * Creates the refusal with headers the answer carries.
   *
   * @param status the HTTP status
   * @param code the exchange error code
   * @param message the log message, never shown to the client
   * @param headers the response headers
   */
  private ExchangeProblemException(
      @NotNull HttpStatus status,
      @NotNull String code,
      @NotNull String message,
      @NotNull Map<String, String> headers,
      @NotNull Map<String, Object> properties) {
    super(message);
    this.status = status;
    this.code = code;
    this.headers = Map.copyOf(headers);
    this.properties = Map.copyOf(properties);
  }

  /**
   * Creates the refusal with the failure behind it, kept for the log only.
   *
   * @param status the HTTP status
   * @param code the exchange error code
   * @param message the log message, never shown to the client
   * @param cause the failure behind the refusal
   */
  public ExchangeProblemException(
      @NotNull HttpStatus status,
      @NotNull String code,
      @NotNull String message,
      @NotNull Throwable cause) {
    super(message, cause);
    this.status = status;
    this.code = code;
    this.headers = Map.of();
    this.properties = Map.of();
  }

  /**
   * The refusal while the global exchange switch is off.
   *
   * @return the {@code 503 EXCHANGE_DISABLED} refusal
   */
  public static @NotNull ExchangeProblemException exchangeDisabled() {
    return new ExchangeProblemException(
        HttpStatus.SERVICE_UNAVAILABLE, EXCHANGE_DISABLED, "The exchange is switched off.");
  }

  /**
   * The refusal of a bank route while the bank switch is off.
   *
   * @return the {@code 503 BANK_EXCHANGE_DISABLED} refusal
   */
  public static @NotNull ExchangeProblemException bankExchangeDisabled() {
    return new ExchangeProblemException(
        HttpStatus.SERVICE_UNAVAILABLE,
        BANK_EXCHANGE_DISABLED,
        "The bank is switched off on the exchange.");
  }

  /**
   * The refusal of a job-order route while the job-order family switch is off.
   *
   * @return the {@code 503 JOB_ORDER_EXCHANGE_DISABLED} refusal
   */
  public static @NotNull ExchangeProblemException jobOrderExchangeDisabled() {
    return new ExchangeProblemException(
        HttpStatus.SERVICE_UNAVAILABLE,
        JOB_ORDER_EXCHANGE_DISABLED,
        "Job orders are switched off on the exchange.");
  }

  /**
   * The refusal of a job-order write while the job-order writes switch is off.
   *
   * @return the {@code 503 JOB_ORDER_WRITES_DISABLED} refusal
   */
  public static @NotNull ExchangeProblemException jobOrderWritesDisabled() {
    return new ExchangeProblemException(
        HttpStatus.SERVICE_UNAVAILABLE,
        JOB_ORDER_WRITES_DISABLED,
        "Job-order writes are switched off on the exchange.");
  }

  /**
   * The refusal of a trade-route request while the route tool is switched off.
   *
   * @return the {@code 404 TRADE_ROUTES_DISABLED} refusal
   */
  public static @NotNull ExchangeProblemException tradeRoutesDisabled() {
    return new ExchangeProblemException(
        HttpStatus.NOT_FOUND,
        TradeRouteProblemCode.TRADE_ROUTES_DISABLED.code(),
        "The route tool is switched off.");
  }

  /**
   * The refusal of a job-order create whose pair the member may not create for, naming no side.
   *
   * @param cause the create command's refusal, kept for the log only
   * @return the {@code 400 JOB_ORDER_UNITS_NOT_OFFERED} refusal
   */
  public static @NotNull ExchangeProblemException jobOrderUnitsNotOffered(
      @NotNull Throwable cause) {
    return new ExchangeProblemException(
        HttpStatus.BAD_REQUEST,
        JOB_ORDER_UNITS_NOT_OFFERED,
        "The job-order pair is not among the create options.",
        cause);
  }

  /**
   * The refusal of a job-order create while the member holds the open-order cap.
   *
   * @param cause the create command's refusal, kept for the log only
   * @return the {@code 409 JOB_ORDER_OPEN_ORDER_CAP} refusal
   */
  public static @NotNull ExchangeProblemException jobOrderOpenOrderCap(@NotNull Throwable cause) {
    return new ExchangeProblemException(
        HttpStatus.CONFLICT,
        JOB_ORDER_OPEN_ORDER_CAP,
        "The member holds the open-order cap of client-created job orders.",
        cause);
  }

  /**
   * The refusal of a job-order create once the member reached the daily create cap.
   *
   * @param cause the create command's refusal, kept for the log only
   * @return the {@code 409 JOB_ORDER_DAILY_CREATE_CAP} refusal
   */
  public static @NotNull ExchangeProblemException jobOrderDailyCreateCap(@NotNull Throwable cause) {
    return new ExchangeProblemException(
        HttpStatus.CONFLICT,
        JOB_ORDER_DAILY_CREATE_CAP,
        "The member reached the daily create cap of client-created job orders.",
        cause);
  }

  /**
   * The refusal of a client write on a job order whose responsibility is invalid.
   *
   * @param cause the command's refusal, kept for the log only
   * @return the {@code 409 JOB_ORDER_RESPONSIBILITY_INVALID} refusal
   */
  public static @NotNull ExchangeProblemException jobOrderResponsibilityInvalid(
      @NotNull Throwable cause) {
    return new ExchangeProblemException(
        HttpStatus.CONFLICT,
        JOB_ORDER_RESPONSIBILITY_INVALID,
        "The job order's responsibility is invalid.",
        cause);
  }

  /**
   * The refusal of a client write on a job order whose status does not admit it.
   *
   * @param cause the command's refusal, kept for the log only
   * @return the {@code 409 JOB_ORDER_CLOSED} refusal
   */
  public static @NotNull ExchangeProblemException jobOrderClosed(@NotNull Throwable cause) {
    return new ExchangeProblemException(
        HttpStatus.CONFLICT,
        JOB_ORDER_CLOSED,
        "The job order's status does not admit the write.",
        cause);
  }

  /**
   * The refusal of a client's cancel once a money operation of the order was accepted.
   *
   * @param cause the command's refusal, kept for the log only
   * @return the {@code 409 JOB_ORDER_MONEY_STARTED} refusal
   */
  public static @NotNull ExchangeProblemException jobOrderMoneyStarted(@NotNull Throwable cause) {
    return new ExchangeProblemException(
        HttpStatus.CONFLICT,
        JOB_ORDER_MONEY_STARTED,
        "A money operation of the job order was accepted already.",
        cause);
  }

  /**
   * The refusal of a client's target change to an amount at or below the order's net handover.
   *
   * @param cause the command's refusal, kept for the log only
   * @return the {@code 409 JOB_ORDER_TARGET_TOO_LOW} refusal
   */
  public static @NotNull ExchangeProblemException jobOrderTargetTooLow(@NotNull Throwable cause) {
    return new ExchangeProblemException(
        HttpStatus.CONFLICT,
        JOB_ORDER_TARGET_TOO_LOW,
        "The new target does not lie above the job order's net handover.",
        cause);
  }

  /**
   * The refusal of a client the registry does not list.
   *
   * @return the {@code 403 CLIENT_NOT_ALLOWED} refusal
   */
  public static @NotNull ExchangeProblemException clientNotAllowed() {
    return new ExchangeProblemException(
        HttpStatus.FORBIDDEN, CLIENT_NOT_ALLOWED, "The client is not in the exchange registry.");
  }

  /**
   * The refusal of a suspended client.
   *
   * @return the {@code 403 CLIENT_SUSPENDED} refusal
   */
  public static @NotNull ExchangeProblemException clientSuspended() {
    return new ExchangeProblemException(
        HttpStatus.FORBIDDEN, CLIENT_SUSPENDED, "The client is suspended.");
  }

  /**
   * The refusal of an installation the member disconnected.
   *
   * @return the {@code 401 INSTALLATION_REVOKED} refusal
   */
  public static @NotNull ExchangeProblemException installationRevoked() {
    return new ExchangeProblemException(
        HttpStatus.UNAUTHORIZED, INSTALLATION_REVOKED, "The installation was disconnected.");
  }

  /**
   * The refusal of a connection made at or before the member's disconnect of the client.
   *
   * @return the {@code 401 CLIENT_REVOKED} refusal
   */
  public static @NotNull ExchangeProblemException clientRevoked() {
    return new ExchangeProblemException(
        HttpStatus.UNAUTHORIZED,
        CLIENT_REVOKED,
        "The member disconnected the client after this connection was made.");
  }

  /**
   * The refusal of a capability that was not relayed or is not granted.
   *
   * @return the {@code 403 SCOPE_MISSING} refusal
   */
  public static @NotNull ExchangeProblemException scopeMissing() {
    return new ExchangeProblemException(
        HttpStatus.FORBIDDEN, SCOPE_MISSING, "The needed capability is not relayed and granted.");
  }

  /**
   * The refusal while the exchange state the check needs cannot be read.
   *
   * @param cause the failed read
   * @return the {@code 503 REGISTRY_UNAVAILABLE} refusal
   */
  public static @NotNull ExchangeProblemException registryUnavailable(@NotNull Throwable cause) {
    return new ExchangeProblemException(
        HttpStatus.SERVICE_UNAVAILABLE,
        REGISTRY_UNAVAILABLE,
        "The exchange revocations could not be read.",
        cause);
  }

  /**
   * The refusal of a feed cursor the server can no longer serve.
   *
   * @return the {@code 410 CURSOR_EXPIRED} refusal
   */
  public static @NotNull ExchangeProblemException cursorExpired() {
    return new ExchangeProblemException(
        HttpStatus.GONE, CURSOR_EXPIRED, "The feed cursor is older than the retained changes.");
  }

  /**
   * The refusal of the staff queue for a member without a bank role, a grant and a request waiting
   * for their approval (REQ-BXCH-005).
   *
   * @return the {@code 403 NOT_BANK_STAFF} refusal
   */
  public static @NotNull ExchangeProblemException notBankStaff() {
    return new ExchangeProblemException(
        HttpStatus.FORBIDDEN, NOT_BANK_STAFF, "The member is no bank staff and approves nothing.");
  }

  /**
   * The refusal of a change set the member must confirm in the browser; nothing was written.
   *
   * @return the {@code 409 MASS_CHANGE_CONFIRMATION_REQUIRED} refusal
   */
  public static @NotNull ExchangeProblemException massChangeConfirmationRequired() {
    return new ExchangeProblemException(
        HttpStatus.CONFLICT,
        MASS_CHANGE_CONFIRMATION_REQUIRED,
        "The change set removes more than the mass-change guard allows.");
  }

  /**
   * The refusal of a write whose idempotency key the client used for another request; nothing was
   * written.
   *
   * @return the {@code 422 IDEMPOTENCY_KEY_REUSED} refusal
   */
  public static @NotNull ExchangeProblemException idempotencyKeyReused() {
    return new ExchangeProblemException(
        HttpStatus.UNPROCESSABLE_CONTENT,
        IDEMPOTENCY_KEY_REUSED,
        "The idempotency key stands for a request of the client with other content.");
  }

  /**
   * The refusal of a catalogue snapshot version that expired or was purged.
   *
   * @return the {@code 410 CATALOG_VERSION_EXPIRED} refusal
   */
  public static @NotNull ExchangeProblemException catalogVersionExpired() {
    return new ExchangeProblemException(
        HttpStatus.GONE, CATALOG_VERSION_EXPIRED, "The catalogue snapshot version expired.");
  }

  /**
   * The refusal of a catalogue domain whose first snapshot is not built yet, asking the client to
   * retry after fifteen minutes.
   *
   * @return the {@code 503 CATALOG_NOT_READY} refusal with {@code Retry-After}
   */
  public static @NotNull ExchangeProblemException catalogNotReady() {
    return new ExchangeProblemException(
        HttpStatus.SERVICE_UNAVAILABLE,
        CATALOG_NOT_READY,
        "The catalogue domain has no snapshot yet.",
        Map.of(HttpHeaders.RETRY_AFTER, Long.toString(CATALOG_RETRY_AFTER_SECONDS)),
        Map.of());
  }

  /**
   * Builds the refusal of a saved trade route the member does not have (REQ-TXCH-021).
   *
   * @return the refusal
   */
  public static @NotNull ExchangeProblemException tradeRouteNotFound() {
    return new ExchangeProblemException(
        HttpStatus.NOT_FOUND, TRADE_ROUTE_NOT_FOUND, "No such saved trade route.");
  }

  /**
   * Builds the refusal of a share code that opens no trade route (REQ-TXCH-021).
   *
   * @return the refusal, the same for an unknown and a revoked code
   */
  public static @NotNull ExchangeProblemException tradeRouteShareNotFound() {
    return new ExchangeProblemException(
        HttpStatus.NOT_FOUND, TRADE_ROUTE_SHARE_NOT_FOUND, "The share code opens no trade route.");
  }

  /**
   * Builds the refusal of a trade-route request that names a row that does not exist
   * (REQ-TXCH-004).
   *
   * @param pointer the JSON pointer of the reference in the client's request
   * @return the refusal
   */
  public static @NotNull ExchangeProblemException tradeRouteUnknownReference(
      @NotNull String pointer) {
    return new ExchangeProblemException(
        HttpStatus.BAD_REQUEST,
        TradeRouteProblemCode.TRADE_ROUTE_UNKNOWN_REFERENCE.code(),
        "A reference of the request names no known row.",
        Map.of(),
        Map.of(POINTER, pointer));
  }

  /**
   * Refuses the resolved view of a dormant loadout.
   *
   * @return the {@code 409 LOADOUT_DORMANT} refusal
   */
  public static @NotNull ExchangeProblemException loadoutDormant() {
    return new ExchangeProblemException(
        HttpStatus.CONFLICT, LOADOUT_DORMANT, "The loadout's ship type carries no loadouts.");
  }

  /**
   * Refuses a code that opens nothing.
   *
   * @return the {@code 404 SHARE_NOT_FOUND} refusal
   */
  public static @NotNull ExchangeProblemException shareNotFound() {
    return new ExchangeProblemException(
        HttpStatus.NOT_FOUND, SHARE_NOT_FOUND, "The share code opens nothing.");
  }

  /**
   * Refuses a take-over onto a ship of another type.
   *
   * @param cause the refusal of the loadout module
   * @return the {@code 409 SHIP_TYPE_MISMATCH} refusal
   */
  public static @NotNull ExchangeProblemException shipTypeMismatch(@NotNull Throwable cause) {
    return new ExchangeProblemException(
        HttpStatus.CONFLICT, SHIP_TYPE_MISMATCH, "The ship is of another type.", cause);
  }

  /**
   * Refuses a take-over of a loadout that no longer holds as a whole.
   *
   * @param cause the refusal of the loadout module
   * @return the {@code 409 SHARE_NOT_COPYABLE} refusal
   */
  public static @NotNull ExchangeProblemException shareNotCopyable(@NotNull Throwable cause) {
    return new ExchangeProblemException(
        HttpStatus.CONFLICT, SHARE_NOT_COPYABLE, "The shared loadout has a stale part.", cause);
  }

  @Override
  public HttpStatus status() {
    return status;
  }

  @Override
  public String code() {
    return code;
  }

  @NotNull
  @Override
  public String logLabel() {
    return "Exchange refusal";
  }

  /**
   * Whether the code is one a client polling within its contract receives routinely: {@code
   * NOT_BANK_STAFF}, which a staff-queue client gets on every pass for a member who is no bank
   * staff and which {@code basetool_exchange_bank_refused_total} counts (REQ-OBS-024).
   *
   * @return {@code true} for {@link #NOT_BANK_STAFF}
   */
  @Override
  public boolean routineAnswer() {
    return ROUTINE_CODES.contains(code);
  }

  @NotNull
  @Unmodifiable
  @Override
  public Map<String, Object> extraProperties() {
    return properties;
  }

  @NotNull
  @Unmodifiable
  @Override
  public Map<String, String> responseHeaders() {
    return headers;
  }

  @NotNull
  @Unmodifiable
  @Override
  public Map<String, ?> logExtra() {
    return Map.of("exchangeCode", code);
  }
}
