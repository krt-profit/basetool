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

package de.greluc.krt.profit.basetool.ingest.relay;

import de.greluc.krt.profit.basetool.ingest.config.LoggingProperties;
import de.greluc.krt.profit.basetool.ingest.contract.AreaSwitch;
import de.greluc.krt.profit.basetool.ingest.contract.TradeRouteRefusal;
import de.greluc.krt.profit.basetool.ingest.gate.ExchangeGateFilter;
import de.greluc.krt.profit.basetool.ingest.gate.ExchangeRequestContext;
import de.greluc.krt.profit.basetool.ingest.observability.ExchangeRefusals;
import de.greluc.krt.profit.basetool.ingest.observability.MetricNames;
import de.greluc.krt.profit.basetool.technical.ObservationPrivacy;
import io.github.resilience4j.bulkhead.Bulkhead;
import io.github.resilience4j.bulkhead.BulkheadRegistry;
import io.github.resilience4j.circuitbreaker.CallNotPermittedException;
import io.github.resilience4j.circuitbreaker.CircuitBreaker;
import io.github.resilience4j.circuitbreaker.CircuitBreakerRegistry;
import io.micrometer.core.instrument.MeterRegistry;
import jakarta.annotation.PostConstruct;
import java.io.IOException;
import java.io.InputStream;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeSet;
import java.util.function.Function;
import java.util.function.LongSupplier;
import java.util.function.Supplier;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import lombok.extern.slf4j.Slf4j;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.slf4j.MDC;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

/**
 * Relays an admitted exchange request to the backend's exchange layer as the gateway, naming the
 * member, the client, the relayed capabilities and the installation key (REQ-XCH-009, REQ-XCH-010),
 * and turns the backend's answer into what the exchange contract allows.
 *
 * <p>A backend refusal passes through only with a code of the exchange error registry and that
 * code's fixed detail, never the backend's own detail text (REQ-XCH-025); a code of the registry
 * gate passes only with the status the gateway's gate answers it with, so a client sees one code
 * and status whichever side refuses; the backend's generic codes are translated, everything else
 * becomes {@code 502 BACKEND_RELAY_FAILED}.
 *
 * <p>The relay has its own backend client, circuit breaker ({@value #BREAKER}) and, for large
 * change sets, bulkhead ({@value #LARGE_CHANGE_SETS}) (REQ-XCH-023).
 */
@Slf4j
@Service
public class ExchangeRelay {

  /**
   * The header naming the member the gateway acts for (ADR-0129).
   *
   * <p>The backend honours it only from the gateway's service account and declares the same
   * literal, kept in step by a parity test.
   */
  public static final String ON_BEHALF_OF_HEADER = "X-Ingest-On-Behalf-Of";

  /** The longest {@code Accept-Language} the relay passes on; a longer one is dropped. */
  private static final int MAX_ACCEPT_LANGUAGE_LENGTH = 100;

  /** The characters a relayed {@code Accept-Language} may hold; excludes CR and LF. */
  private static final Pattern ACCEPT_LANGUAGE_PATTERN = Pattern.compile("[A-Za-z0-9*,;=. _-]+");

  /** The header naming the relayed client. */
  public static final String CLIENT_HEADER = "X-Exchange-Client";

  /** The header listing the relayed capabilities, comma-separated. */
  public static final String CAPABILITIES_HEADER = "X-Exchange-Capabilities";

  /** The header carrying the installation's DPoP key thumbprint. */
  public static final String INSTALLATION_HEADER = "X-Exchange-Installation";

  /**
   * The header carrying, in epoch seconds, the connection time the gate compares with a client
   * revocation, so the backend can check it with the same time (REQ-XCH-008); absent when the token
   * lacks the claim.
   */
  public static final String CONNECTED_AT_HEADER = "X-Exchange-Connected-At";

  /**
   * The header carrying the client's {@code Idempotency-Key} of a bank raise, a job-order create or
   * an org-stock change set, which the idempotency filter admitted, so the backend can answer a
   * retry with what it wrote first (REQ-BXCH-004, REQ-OXCH-004, REQ-XCH-045).
   */
  public static final String IDEMPOTENCY_KEY_HEADER = "X-Exchange-Idempotency-Key";

  /** The code of a relay failure. */
  public static final String RELAY_FAILED = "BACKEND_RELAY_FAILED";

  /** The name of the exchange relay's circuit breaker. */
  public static final String BREAKER = "exchange";

  /** The name of the bulkhead that bounds how many large change sets are relayed at once. */
  public static final String LARGE_CHANGE_SETS = "exchangeLargeChangeSets";

  /** The seconds a client waits after {@code RELAY_BUSY}. */
  static final String BUSY_RETRY_AFTER_SECONDS = "10";

  /**
   * The backend's refusal of a job-order create once the member reached the daily create cap; its
   * wait runs to the next UTC midnight, when the day's count starts over (REQ-OXCH-009).
   */
  static final String JOB_ORDER_DAILY_CREATE_CAP = "JOB_ORDER_DAILY_CREATE_CAP";

  /**
   * The backend's refusal of a write while another change, such as a catalogue update or a patch
   * change, holds the member's ships or loaners past the backend's bounded wait; nothing was
   * written (REQ-HANGAR-036).
   */
  static final String HANGAR_LOANERS_BUSY = "HANGAR_LOANERS_BUSY";

  /**
   * The backend's refusal of a catalogue page whose snapshot version is past its retention; the
   * client reads the entry point again (REQ-CATX-007).
   */
  static final String CATALOG_VERSION_EXPIRED = "CATALOG_VERSION_EXPIRED";

  /** The backend's refusal of a catalogue domain whose first snapshot is not built yet. */
  public static final String CATALOG_NOT_READY = "CATALOG_NOT_READY";

  /** The seconds a client waits after {@link #CATALOG_NOT_READY}, one snapshot build cycle. */
  static final String CATALOG_NOT_READY_RETRY_AFTER_SECONDS = "900";

  /**
   * Contract codes outside the gate that arrive with one fixed status, each with that status; a
   * contract code not listed here passes only below {@code 500}.
   */
  static final Map<String, Integer> FIXED_STATUSES =
      withTradeRoutes(
          Map.of(
              CATALOG_VERSION_EXPIRED,
              HttpStatus.GONE.value(),
              CATALOG_NOT_READY,
              HttpStatus.SERVICE_UNAVAILABLE.value(),
              ExchangeRefusals.RATE_LIMITED,
              HttpStatus.TOO_MANY_REQUESTS.value(),
              ExchangeRefusals.IDEMPOTENCY_KEY_REUSED,
              HttpStatus.UNPROCESSABLE_CONTENT.value()),
          refusal -> refusal.getStatus().value());

  /**
   * The ceiling on a backend answer the relay reads; the relay client's own cap, {@code
   * app.ingest.max-payload-bytes} (2 MiB by default), refuses a larger answer first, so this bound
   * applies only when that cap is configured above it.
   */
  static final int MAX_RESPONSE_BYTES = 4 * 1024 * 1024;

  /** Backend codes that mean the same as a registry code. */
  static final Map<String, String> TRANSLATED =
      Map.of(
          "ACCESS_DENIED",
          "NOT_PERMITTED",
          "VALIDATION_FAILED",
          "SCHEMA_INVALID",
          "BAD_REQUEST",
          "SCHEMA_INVALID",
          "OPTIMISTIC_LOCK",
          "VERSION_CONFLICT",
          "CONSTRAINT_VIOLATION",
          "SCHEMA_INVALID",
          "RATE_LIMIT_EXCEEDED",
          ExchangeRefusals.RATE_LIMITED);

  /**
   * The codes of the gateway's registry gate, each with the only status it may arrive with: the
   * backend's exchange gate answers the same situation with the same code and status (REQ-XCH-025);
   * every {@link AreaSwitch} adds its code with the status of its refusal.
   */
  static final Map<String, Integer> GATE_STATUSES =
      withAreaSwitches(
          Map.ofEntries(
              Map.entry(ExchangeRefusals.EXCHANGE_DISABLED, HttpStatus.SERVICE_UNAVAILABLE.value()),
              Map.entry(
                  ExchangeRefusals.REGISTRY_UNAVAILABLE, HttpStatus.SERVICE_UNAVAILABLE.value()),
              Map.entry(ExchangeRefusals.CLIENT_NOT_ALLOWED, HttpStatus.FORBIDDEN.value()),
              Map.entry(ExchangeRefusals.CLIENT_SUSPENDED, HttpStatus.FORBIDDEN.value()),
              Map.entry(ExchangeRefusals.INSTALLATION_REVOKED, HttpStatus.UNAUTHORIZED.value()),
              Map.entry(ExchangeRefusals.CLIENT_REVOKED, HttpStatus.UNAUTHORIZED.value()),
              Map.entry(ExchangeRefusals.SCOPE_MISSING, HttpStatus.FORBIDDEN.value())),
          area -> area.getRefusal().getStatus().value());

  /**
   * The registry codes a backend refusal may reach a client with, each with the fixed detail the
   * client sees in place of the backend's; a gate code carries the gateway gate's own detail, and
   * every {@link AreaSwitch} adds its code with its detail.
   */
  static final Map<String, String> DETAILS =
      withFamilies(
          Map.ofEntries(
              Map.entry(
                  "TERMS_NOT_ACCEPTED",
                  "The member has not accepted the current terms of use; they accept them in the"
                      + " Basetool."),
              Map.entry(
                  "PENDING_APPROVAL", "The member's registration is still awaiting approval."),
              Map.entry("NO_ROLE", "The member holds no role in the Basetool."),
              Map.entry(
                  ExchangeRefusals.RATE_LIMITED,
                  "The member used up a budget of the Basetool; retry after Retry-After."),
              Map.entry(
                  "ACTING_MEMBER_REFUSED",
                  "The Basetool refused the member this request acts for."),
              Map.entry("NOT_PERMITTED", "The member may not do this."),
              Map.entry(
                  ExchangeRefusals.NOT_FOUND,
                  "No such resource, or the member may not see it; both answer alike."),
              Map.entry(
                  "NOT_BANK_STAFF",
                  "The member holds no bank role and no grant, and no request waits for their"
                      + " approval."),
              Map.entry(
                  "SCHEMA_INVALID", "The Basetool refused the request's content as malformed."),
              Map.entry(
                  "VERSION_CONFLICT",
                  "The entry changed since it was read; pull, merge and retry."),
              Map.entry(
                  "PESSIMISTIC_LOCK",
                  "Another write held an entry the request needs; nothing was applied, retry"
                      + " it."),
              Map.entry(
                  ExchangeRefusals.IDEMPOTENCY_KEY_REUSED,
                  "This Idempotency-Key belongs to a request with other content; this request wrote"
                      + " nothing. If it was meant as a repeat, read the entries first and send"
                      + " only what is missing under a new key."),
              Map.entry(
                  HANGAR_LOANERS_BUSY,
                  "Another change holds the member's ships and loaners; nothing was applied, retry"
                      + " the same request in a few seconds."),
              Map.entry(
                  "CURSOR_EXPIRED",
                  "The cursor is older than the retained changes; reconcile against a full"
                      + " snapshot."),
              Map.entry(
                  "MASS_CHANGE_CONFIRMATION_REQUIRED",
                  "The change set removes more than the mass-change guard allows without"
                      + " confirmation."),
              Map.entry(
                  "RELOCATION_PENDING",
                  "A stock lot or ship from before the patch change stays locked until its holder"
                      + " has chosen a new home location in the Basetool; nothing was applied."),
              Map.entry(
                  "HOME_LOCATION_NOT_ASKED",
                  "No open home-location phase asks the member for a choice; nothing was moved."),
              Map.entry(
                  "HOME_LOCATION_ALREADY_CHOSEN",
                  "The member has chosen the home location for this patch change already; the"
                      + " choice is final."),
              Map.entry(
                  "HOME_LOCATION_PHASE_CHANGED",
                  "Another home-location phase is open than the one the choice names; read the"
                      + " patch change again; nothing was moved."),
              Map.entry(
                  "HOME_LOCATION_NOT_OFFERED",
                  "The location is not one of the home locations on offer; nothing was moved."),
              Map.entry(
                  "BANK_JUSTIFICATION_REQUIRED",
                  "A withdrawal or transfer from this account needs a justification."),
              Map.entry(
                  "BANK_SELF_TRANSFER",
                  "Source and destination account of a transfer must differ."),
              Map.entry("BANK_REQUEST_NOT_PENDING", "The booking request is no longer pending."),
              Map.entry(
                  "BANK_REQUEST_ALREADY_APPROVED",
                  "The booking request was approved already; cancel it and raise a new one."),
              Map.entry(
                  "BANK_OPEN_REQUEST_CAP",
                  "The member holds the most pending booking requests a client may add to."),
              Map.entry(
                  "JOB_ORDER_UNITS_NOT_OFFERED",
                  "The requesting and responsible unit are not a pair the create options offer;"
                      + " read them again and let the member choose; nothing was created."),
              Map.entry(
                  "JOB_ORDER_OPEN_ORDER_CAP",
                  "The member holds the most open orders created through clients; create again once"
                      + " one of them closes; nothing was created."),
              Map.entry(
                  JOB_ORDER_DAILY_CREATE_CAP,
                  "The member created the most orders through clients allowed for this UTC day;"
                      + " create again after Retry-After; nothing was created."),
              Map.entry(
                  "JOB_ORDER_RESPONSIBILITY_INVALID",
                  "The order's responsibility no longer fits the Profit hierarchy; it takes no"
                      + " write through a client until it is set anew in the Basetool; nothing was"
                      + " written."),
              Map.entry(
                  "JOB_ORDER_CLOSED",
                  "The order's status does not admit the write; read the order again; nothing was"
                      + " written."),
              Map.entry(
                  "JOB_ORDER_MONEY_STARTED",
                  "Money was accepted for the order already, so it is cancelled only in the"
                      + " Basetool; nothing was written."),
              Map.entry(
                  CATALOG_VERSION_EXPIRED,
                  "The catalogue version expired; fetch the entry point again."),
              Map.entry(
                  CATALOG_NOT_READY,
                  "The catalogue domain has no snapshot yet; retry after Retry-After."),
              Map.entry(
                  "JOB_ORDER_TARGET_TOO_LOW",
                  "The new target does not lie above the order's net handover; read netHandedOver"
                      + " again, and complete the order in the Basetool; nothing was written."),
              Map.entry(
                  ExchangeRefusals.EXCHANGE_DISABLED, ExchangeGateFilter.EXCHANGE_DISABLED_DETAIL),
              Map.entry(
                  ExchangeRefusals.REGISTRY_UNAVAILABLE,
                  ExchangeGateFilter.REGISTRY_UNAVAILABLE_DETAIL),
              Map.entry(
                  ExchangeRefusals.CLIENT_NOT_ALLOWED,
                  ExchangeGateFilter.CLIENT_NOT_ALLOWED_DETAIL),
              Map.entry(
                  ExchangeRefusals.CLIENT_SUSPENDED, ExchangeGateFilter.CLIENT_SUSPENDED_DETAIL),
              Map.entry(
                  ExchangeRefusals.INSTALLATION_REVOKED,
                  ExchangeGateFilter.INSTALLATION_REVOKED_DETAIL),
              Map.entry(ExchangeRefusals.CLIENT_REVOKED, ExchangeGateFilter.CLIENT_REVOKED_DETAIL),
              Map.entry(ExchangeRefusals.SCOPE_MISSING, ExchangeGateFilter.SCOPE_MISSING_DETAIL)),
          AreaSwitch::getDetail,
          TradeRouteRefusal::getDetail);

  /** Backend codes the exchange contract names and a client may see as they are. */
  static final Set<String> PASSED_THROUGH = DETAILS.keySet();

  /** The {@code Retry-After} of the area switches whose refusal names a wait, by their code. */
  private static final Map<String, String> AREA_WAITS =
      Arrays.stream(AreaSwitch.values())
          .filter(area -> area.getRefusal().getRetryAfterSeconds() != null)
          .collect(
              Collectors.toUnmodifiableMap(
                  AreaSwitch::getCode,
                  area -> Objects.requireNonNull(area.getRefusal().getRetryAfterSeconds())));

  /** Outcome: the backend answered 2xx and the gateway passed the answer on. */
  static final String OUTCOME_OK = "ok";

  /** Outcome: the backend refused with a code the client may see. */
  static final String OUTCOME_REFUSED = "refused";

  /** Outcome: the relay failed, answered {@code 502}. */
  static final String OUTCOME_FAILED = "failed";

  /**
   * Outcome: the backend answered 2xx, but the answer broke its response schema or carried a
   * property the schema does not declare, so the gateway answered {@code 502} (REQ-XCH-050).
   */
  static final String OUTCOME_ANSWER_CONTRACT_BROKEN = "answer_contract_broken";

  private final RestClient backendRestClient;
  private final ServiceAccountTokenProvider tokenProvider;
  private final CircuitBreaker circuitBreaker;
  private final Bulkhead largeChangeSets;
  private final ExchangeRefusals refusals;
  private final ObjectMapper objectMapper;
  private final MeterRegistry meterRegistry;
  private final LoggingProperties loggingProperties;

  /**
   * Creates the relay on the exchange's own backend client, breaker and bulkhead.
   *
   * @param exchangeRestClient the exchange relay's backend client
   * @param tokenProvider the gateway's own backend identity
   * @param circuitBreakerRegistry supplies the {@value #BREAKER} breaker
   * @param bulkheadRegistry supplies the {@value #LARGE_CHANGE_SETS} bulkhead
   * @param refusals counts a large change set refused for want of a slot
   * @param objectMapper parses the backend's answers
   * @param meterRegistry counts the outcomes
   * @param loggingProperties names the correlation header and MDC key
   */
  public ExchangeRelay(
      @Qualifier("exchangeRestClient") @NotNull RestClient exchangeRestClient,
      @NotNull ServiceAccountTokenProvider tokenProvider,
      @NotNull CircuitBreakerRegistry circuitBreakerRegistry,
      @NotNull BulkheadRegistry bulkheadRegistry,
      @NotNull ExchangeRefusals refusals,
      @NotNull ObjectMapper objectMapper,
      @NotNull MeterRegistry meterRegistry,
      @NotNull LoggingProperties loggingProperties) {
    this.backendRestClient = exchangeRestClient;
    this.tokenProvider = tokenProvider;
    this.circuitBreaker = circuitBreakerRegistry.circuitBreaker(BREAKER);
    this.largeChangeSets = bulkheadRegistry.bulkhead(LARGE_CHANGE_SETS);
    this.refusals = refusals;
    this.objectMapper = objectMapper;
    this.meterRegistry = meterRegistry;
    this.loggingProperties = loggingProperties;
  }

  /** Registers the outcome counter at zero. */
  @PostConstruct
  void register() {
    for (String outcome :
        new String[] {
          OUTCOME_OK, OUTCOME_REFUSED, OUTCOME_FAILED, OUTCOME_ANSWER_CONTRACT_BROKEN
        }) {
      meterRegistry.counter(
          MetricNames.EXCHANGE_RELAY,
          MetricNames.TAG_OUTCOME,
          outcome,
          MetricNames.TAG_CLIENT_ID,
          MetricNames.EXCHANGE_CLIENT_NONE);
    }
  }

  /**
   * Relays one request.
   *
   * @param method the method
   * @param backendPath the backend path, e.g. {@code /api/v1/exchange/catalog/locations}
   * @param body the JSON body, or {@code null} for none
   * @param context what the gate established
   * @param acceptLanguage the caller's {@code Accept-Language}, or {@code null}
   * @return the backend's answer as the exchange contract allows it
   */
  public @NotNull Result forward(
      @NotNull HttpMethod method,
      @NotNull String backendPath,
      @Nullable JsonNode body,
      @NotNull ExchangeRequestContext context,
      @Nullable String acceptLanguage) {
    return forward(method, backendPath, body, context, acceptLanguage, null);
  }

  /**
   * Relays one write together with the client's {@code Idempotency-Key}, which the backend keeps
   * with what the write did, so a retry after a lost answer finds it (REQ-BXCH-004, REQ-XCH-045).
   *
   * @param method the method
   * @param backendPath the backend path
   * @param body the JSON body, or {@code null} for none
   * @param context what the gate established
   * @param acceptLanguage the caller's {@code Accept-Language}, or {@code null}
   * @param idempotencyKey the key the idempotency filter admitted, or {@code null} to relay none
   * @return the backend's answer as the exchange contract allows it
   */
  public @NotNull Result forward(
      @NotNull HttpMethod method,
      @NotNull String backendPath,
      @Nullable JsonNode body,
      @NotNull ExchangeRequestContext context,
      @Nullable String acceptLanguage,
      @Nullable String idempotencyKey) {
    return send(
        () -> call(method, backendPath, body, context, acceptLanguage, idempotencyKey),
        backendPath,
        context.clientId());
  }

  /**
   * Relays one {@code GET} in the gateway's own name, for no member and no client: it sends the
   * gateway's bearer token, {@code Accept} and the correlation id, nothing else (REQ-CATX-016).
   *
   * @param backendPath the backend path, without a query
   * @param breaker the circuit breaker of the route the read belongs to
   * @return the backend's answer as the exchange contract allows it
   */
  public @NotNull Result forwardAsGateway(
      @NotNull String backendPath, @NotNull CircuitBreaker breaker) {
    return send(
        () -> callAsGateway(backendPath, breaker), backendPath, MetricNames.EXCHANGE_CLIENT_NONE);
  }

  /**
   * Sends one request and interprets the answer, counting a backend that cannot be reached.
   *
   * @param call sends the request and returns the backend's raw answer
   * @param backendPath the backend path
   * @param client the client id the outcome is counted for
   * @return the backend's answer as the exchange contract allows it
   */
  private @NotNull Result send(
      @NotNull Supplier<Raw> call, @NotNull String backendPath, @NotNull String client) {
    Raw raw;
    try {
      raw = call.get();
    } catch (RestClientException
        | CallNotPermittedException
        | ServiceAccountTokenProvider.ServiceAccountTokenException e) {
      log.warn(
          "Exchange relay to {} could not reach the backend: {}",
          ObservationPrivacy.scrub(backendPath),
          e.getClass().getSimpleName());
      count(OUTCOME_FAILED, client);
      return Result.failed();
    }
    return interpret(raw, backendPath, client);
  }

  /**
   * Sends one {@code GET} in the gateway's own name through the given circuit breaker.
   *
   * @param backendPath the backend path
   * @param breaker the circuit breaker
   * @return the backend's raw answer
   * @throws RestClientException if the backend cannot be reached or its answer read
   * @throws CallNotPermittedException if the circuit breaker is open
   * @throws ServiceAccountTokenProvider.ServiceAccountTokenException if the gateway has no token
   */
  private @NotNull Raw callAsGateway(@NotNull String backendPath, @NotNull CircuitBreaker breaker) {
    String token = tokenProvider.currentToken();
    String correlationId = MDC.get(loggingProperties.correlationIdMdcKey());
    return breaker.executeSupplier(() ->
        backendRestClient
            .get()
            .uri(backendPath)
            .headers(headers -> {
              headers.setBearerAuth(token);
              headers.setAccept(
                  List.of(MediaType.APPLICATION_JSON, MediaType.APPLICATION_PROBLEM_JSON));
              if (correlationId != null && !correlationId.isBlank()) {
                headers.set(loggingProperties.correlationIdHeader(), correlationId);
              }
            })
            .exchange((_, res) -> new Raw(res.getStatusCode().value(), read(res.getBody()))));
  }

  /**
   * Relays one large change set within the {@value #LARGE_CHANGE_SETS} bulkhead; when every slot is
   * taken the set is not relayed but refused and counted.
   *
   * @param method the method
   * @param backendPath the backend path
   * @param body the change set
   * @param context what the gate established
   * @param acceptLanguage the caller's {@code Accept-Language}, or {@code null}
   * @param idempotencyKey the key the idempotency filter admitted, or {@code null} to relay none
   * @return the backend's answer as the exchange contract allows it, or {@code 503 RELAY_BUSY}
   */
  public @NotNull Result forwardLarge(
      @NotNull HttpMethod method,
      @NotNull String backendPath,
      @NotNull JsonNode body,
      @NotNull ExchangeRequestContext context,
      @Nullable String acceptLanguage,
      @Nullable String idempotencyKey) {
    if (!largeChangeSets.tryAcquirePermission()) {
      refusals.count(ExchangeRefusals.RELAY_BUSY, context.clientId());
      return Result.busy();
    }
    try {
      return forward(method, backendPath, body, context, acceptLanguage, idempotencyKey);
    } finally {
      largeChangeSets.onComplete();
    }
  }

  /**
   * Sends one request to the backend through the circuit breaker.
   *
   * @param method the method
   * @param backendPath the backend path
   * @param body the JSON body, or {@code null} for none
   * @param context what the gate established
   * @param acceptLanguage the caller's {@code Accept-Language}, or {@code null}
   * @param idempotencyKey the client's key of the write, or {@code null} to relay none
   * @return the backend's raw answer
   * @throws RestClientException if the backend cannot be reached or its answer read
   * @throws CallNotPermittedException if the circuit breaker is open
   * @throws ServiceAccountTokenProvider.ServiceAccountTokenException if the gateway has no token
   */
  private @NotNull Raw call(
      @NotNull HttpMethod method,
      @NotNull String backendPath,
      @Nullable JsonNode body,
      @NotNull ExchangeRequestContext context,
      @Nullable String acceptLanguage,
      @Nullable String idempotencyKey) {
    String token = tokenProvider.currentToken();
    String correlationId = MDC.get(loggingProperties.correlationIdMdcKey());
    String language = sanitizedAcceptLanguage(acceptLanguage);
    return circuitBreaker.executeSupplier(() -> {
      RestClient.RequestBodySpec request =
          backendRestClient
              .method(method)
              .uri(backendPath)
              .headers(headers -> {
                headers.setBearerAuth(token);
                headers.set(ON_BEHALF_OF_HEADER, context.member());
                headers.set(CLIENT_HEADER, context.clientId());
                headers.set(
                    CAPABILITIES_HEADER, String.join(",", new TreeSet<>(context.capabilities())));
                headers.set(INSTALLATION_HEADER, context.keyThumbprint());
                if (context.connectedAt() != null) {
                  headers.set(CONNECTED_AT_HEADER, Long.toString(context.connectedAt()));
                }
                if (idempotencyKey != null) {
                  headers.set(IDEMPOTENCY_KEY_HEADER, idempotencyKey);
                }
                headers.setAccept(
                    List.of(MediaType.APPLICATION_JSON, MediaType.APPLICATION_PROBLEM_JSON));
                if (language != null) {
                  headers.set(HttpHeaders.ACCEPT_LANGUAGE, language);
                }
                if (correlationId != null && !correlationId.isBlank()) {
                  headers.set(loggingProperties.correlationIdHeader(), correlationId);
                }
              });
      if (body != null) {
        request.contentType(MediaType.APPLICATION_JSON).body(body);
      }
      return request.exchange((_, res) ->
          new Raw(
              res.getStatusCode().value(),
              read(res.getBody()),
              res.getHeaders().getFirst(HttpHeaders.RETRY_AFTER)));
    });
  }

  /**
   * Checks a client-supplied {@code Accept-Language} against the RFC 5646 characters and a length
   * bound, dropping it rather than repairing it.
   *
   * @param acceptLanguage the inbound value, or {@code null}
   * @return the value when it is well-formed and short enough, otherwise {@code null}
   */
  public static @Nullable String sanitizedAcceptLanguage(@Nullable String acceptLanguage) {
    if (acceptLanguage == null
        || acceptLanguage.isBlank()
        || acceptLanguage.length() > MAX_ACCEPT_LANGUAGE_LENGTH) {
      return null;
    }
    return ACCEPT_LANGUAGE_PATTERN.matcher(acceptLanguage).matches() ? acceptLanguage : null;
  }

  /**
   * Turns the backend's raw answer into a result.
   *
   * <p>A {@code 401} or {@code 403} without a code the client may see refuses the gateway's own
   * identity (ADR-0129), so the cached service-account token is dropped and the next relay mints a
   * fresh one; a refusal with such a code concerns the member or the client and keeps it. A usable
   * answer is not counted here: the caller settles it with {@link #countPassedOn} or {@link
   * #countContractBroken} once it has checked the answer's contract.
   *
   * @param raw the answer
   * @param backendPath the backend path, logged without its query and with its ids collapsed
   * @param client the admitted request's registry client id, the counter's {@code client_id}
   * @return the result
   */
  @NotNull
  Result interpret(@NotNull Raw raw, @NotNull String backendPath, @NotNull String client) {
    JsonNode node = parse(raw.body());
    if (raw.status() >= 200 && raw.status() < 300 && node != null) {
      return Result.ok(node);
    }
    if (raw.status() >= 400 && raw.status() < 600 && node != null && node.isObject()) {
      JsonNode code = node.get("code");
      String backendCode = code != null && code.isString() ? code.stringValue() : null;
      String exchangeCode =
          backendCode == null ? null : TRANSLATED.getOrDefault(backendCode, backendCode);
      String detail = exchangeCode == null ? null : DETAILS.get(exchangeCode);
      Integer fixedStatus = exchangeCode == null ? null : fixedStatus(exchangeCode);
      boolean statusFits =
          fixedStatus == null ? raw.status() < 500 : fixedStatus.intValue() == raw.status();
      if (detail != null && statusFits) {
        count(OUTCOME_REFUSED, client);
        if (TradeRouteRefusal.TRADE_ROUTE_SEARCH_BUSY.name().equals(exchangeCode)) {
          refusals.count(exchangeCode, client);
        }
        return new Result(
            raw.status(),
            null,
            exchangeCode,
            detail,
            fromTradeRoutes(exchangeCode) || ExchangeRefusals.RATE_LIMITED.equals(exchangeCode)
                ? RefusalHints.of(node, raw.retryAfter())
                : RefusalHints.NONE);
      }
    }
    log.warn(
        "Exchange relay to {} failed: status={} usableBody={}",
        ObservationPrivacy.scrub(backendPath),
        raw.status(),
        node != null);
    if (raw.status() == HttpStatus.UNAUTHORIZED.value()
        || raw.status() == HttpStatus.FORBIDDEN.value()) {
      log.warn(
          "The backend refused the gateway's own identity with {}; dropping the cached"
              + " service-account token",
          raw.status());
      tokenProvider.invalidate();
    }
    count(OUTCOME_FAILED, client);
    return Result.failed();
  }

  /**
   * Tells whether a code is one a backend refusal reaches a client with: a code of the registry
   * gate or a code the exchange contract names, such as {@code TERMS_NOT_ACCEPTED}.
   *
   * @param code a problem code, or {@code null}
   * @return {@code true} for a code of {@link #PASSED_THROUGH}; {@code false} for a relay failure
   */
  public static boolean passesThrough(@Nullable String code) {
    return code != null && PASSED_THROUGH.contains(code);
  }

  /**
   * Returns the {@code Retry-After} a relay result carries: for {@code JOB_ORDER_DAILY_CREATE_CAP}
   * the seconds until UTC midnight, the day boundary of the daily caps, and every other code's
   * fixed wait of {@link #retryAfterSeconds(String)}.
   *
   * @param code a problem code, or {@code null}
   * @param secondsUntilNextUtcDay the seconds until the next UTC day, asked only for a code that
   *     waits for it
   * @return the seconds, or {@code null} when the code carries none
   */
  public static @Nullable String retryAfterSeconds(
      @Nullable String code, @NotNull LongSupplier secondsUntilNextUtcDay) {
    return JOB_ORDER_DAILY_CREATE_CAP.equals(code)
        ? String.valueOf(secondsUntilNextUtcDay.getAsLong())
        : retryAfterSeconds(code);
  }

  /**
   * Returns the fixed {@code Retry-After} of a code: for a relayed refusal the same the gateway's
   * gate sends with that code, for {@code RELAY_BUSY} {@value #BUSY_RETRY_AFTER_SECONDS}, for
   * {@code CATALOG_NOT_READY} {@value #CATALOG_NOT_READY_RETRY_AFTER_SECONDS} and for the code of
   * every {@link AreaSwitch} what its refusal names.
   *
   * @param code a problem code, or {@code null}
   * @return the seconds, or {@code null} when the code carries no fixed wait
   */
  static @Nullable String retryAfterSeconds(@Nullable String code) {
    if (ExchangeRefusals.RELAY_BUSY.equals(code)) {
      return BUSY_RETRY_AFTER_SECONDS;
    }
    if (CATALOG_NOT_READY.equals(code)) {
      return CATALOG_NOT_READY_RETRY_AFTER_SECONDS;
    }
    if (code != null && AREA_WAITS.containsKey(code)) {
      return AREA_WAITS.get(code);
    }
    return ExchangeRefusals.EXCHANGE_DISABLED.equals(code)
            || ExchangeRefusals.REGISTRY_UNAVAILABLE.equals(code)
        ? ExchangeGateFilter.RETRY_AFTER_SECONDS
        : null;
  }

  /**
   * Returns the only status a relayed code may arrive with: a gate code's from {@link
   * #GATE_STATUSES}, a contract code's from {@link #FIXED_STATUSES}.
   *
   * @param code the exchange code
   * @return the status, or {@code null} when the code passes with any status below {@code 500}
   */
  private static @Nullable Integer fixedStatus(@NotNull String code) {
    Integer gateStatus = GATE_STATUSES.get(code);
    return gateStatus != null ? gateStatus : FIXED_STATUSES.get(code);
  }

  /**
   * Adds the area switches and the trade-route refusals to values by code.
   *
   * @param others the other codes' values
   * @param areaValue the value of an area switch
   * @param refusalValue the value of a trade-route refusal
   * @param <V> the value's type
   * @return the values of every code
   */
  private static <V> @NotNull Map<String, V> withFamilies(
      @NotNull Map<String, V> others,
      @NotNull Function<AreaSwitch, V> areaValue,
      @NotNull Function<TradeRouteRefusal, V> refusalValue) {
    return withTradeRoutes(withAreaSwitches(others, areaValue), refusalValue);
  }

  /**
   * Adds the trade-route refusals to values by code (REQ-TXCH-021).
   *
   * @param others the other codes' values
   * @param value the value of a trade-route refusal
   * @param <V> the value's type
   * @return the values of every code
   */
  private static <V> @NotNull Map<String, V> withTradeRoutes(
      @NotNull Map<String, V> others, @NotNull Function<TradeRouteRefusal, V> value) {
    return Stream.concat(
            others.entrySet().stream(),
            Arrays.stream(TradeRouteRefusal.values())
                .map(refusal -> Map.entry(refusal.name(), value.apply(refusal))))
        .collect(Collectors.toUnmodifiableMap(Map.Entry::getKey, Map.Entry::getValue));
  }

  /**
   * Tells whether a code belongs to the trade-route family.
   *
   * @param code the code
   * @return {@code true} for a code of {@link TradeRouteRefusal}
   */
  private static boolean fromTradeRoutes(@NotNull String code) {
    return Arrays.stream(TradeRouteRefusal.values())
        .anyMatch(refusal -> refusal.name().equals(code));
  }

  /**
   * Adds one entry per {@link AreaSwitch}, keyed by its problem code, to the entries of every other
   * code.
   *
   * @param others the entries of every other code
   * @param value the value of an area switch's entry
   * @param <V> the value type
   * @return the combined map
   * @throws IllegalStateException when an area switch's code is among the others
   */
  private static <V> @NotNull Map<String, V> withAreaSwitches(
      @NotNull Map<String, V> others, @NotNull Function<AreaSwitch, V> value) {
    return Stream.concat(
            others.entrySet().stream(),
            Arrays.stream(AreaSwitch.values())
                .map(area -> Map.entry(area.getCode(), value.apply(area))))
        .collect(Collectors.toUnmodifiableMap(Map.Entry::getKey, Map.Entry::getValue));
  }

  /**
   * Counts a usable answer the gateway passed on as {@code ok}.
   *
   * @param client the admitted request's registry client id
   */
  public void countPassedOn(@NotNull String client) {
    count(OUTCOME_OK, client);
  }

  /**
   * Counts a usable answer the gateway refused because it broke its contract as {@code
   * answer_contract_broken} (REQ-XCH-050).
   *
   * @param client the admitted request's registry client id
   */
  public void countContractBroken(@NotNull String client) {
    count(OUTCOME_ANSWER_CONTRACT_BROKEN, client);
  }

  /**
   * Counts one outcome.
   *
   * @param outcome the outcome
   * @param client the admitted request's registry client id
   */
  private void count(@NotNull String outcome, @NotNull String client) {
    meterRegistry
        .counter(
            MetricNames.EXCHANGE_RELAY,
            MetricNames.TAG_OUTCOME,
            outcome,
            MetricNames.TAG_CLIENT_ID,
            client)
        .increment();
  }

  /**
   * Reads a bounded answer body.
   *
   * @param in the body stream
   * @return the bytes
   * @throws IOException if reading fails or the body is too large
   */
  private static byte @NotNull [] read(@NotNull InputStream in) throws IOException {
    byte[] bytes = in.readNBytes(MAX_RESPONSE_BYTES + 1);
    if (bytes.length > MAX_RESPONSE_BYTES) {
      throw new IOException("The backend answer exceeds " + MAX_RESPONSE_BYTES + " bytes");
    }
    return bytes;
  }

  /**
   * Parses an answer body.
   *
   * @param body the bytes
   * @return the JSON, or {@code null} when it is empty or not JSON
   */
  private @Nullable JsonNode parse(byte @NotNull [] body) {
    if (body.length == 0) {
      return null;
    }
    try {
      return objectMapper.readTree(body);
    } catch (RuntimeException _) {
      return null;
    }
  }

  /**
   * What the backend answered.
   *
   * @param status the HTTP status
   * @param body the body
   * @param retryAfter its {@code Retry-After}, or {@code null}
   */
  record Raw(int status, byte @NotNull [] body, @Nullable String retryAfter) {

    /**
     * An answer without {@code Retry-After}.
     *
     * @param status the HTTP status
     * @param body the body
     */
    Raw(int status, byte @NotNull [] body) {
      this(status, body, null);
    }
  }

  /**
   * What the relay produced.
   *
   * @param status the status to answer with
   * @param body the answer on success, or {@code null}
   * @param code the problem code on a refusal or failure, or {@code null}
   * @param detail the problem detail, or {@code null}
   * @param hints what a refusal tells beside its code
   */
  public record Result(
      int status,
      @Nullable JsonNode body,
      @Nullable String code,
      @Nullable String detail,
      @NotNull RefusalHints hints) {

    /**
     * A result without hints.
     *
     * @param status the HTTP status
     * @param body the checked body, or {@code null} for a refusal
     * @param code the refusal's code, or {@code null}
     * @param detail the refusal's text, or {@code null}
     */
    public Result(
        int status, @Nullable JsonNode body, @Nullable String code, @Nullable String detail) {
      this(status, body, code, detail, RefusalHints.NONE);
    }

    /**
     * A usable answer.
     *
     * @param body the answer
     * @return the result
     */
    static @NotNull Result ok(@NotNull JsonNode body) {
      return new Result(HttpStatus.OK.value(), body, null, null);
    }

    /**
     * A relay failure.
     *
     * @return the result
     */
    public static @NotNull Result failed() {
      return new Result(
          HttpStatus.BAD_GATEWAY.value(),
          null,
          RELAY_FAILED,
          "The Basetool did not answer usably; try again later.");
    }

    /**
     * A large change set refused because the gateway already relays as many as it admits at once.
     *
     * @return the result
     */
    public static @NotNull Result busy() {
      return new Result(
          HttpStatus.SERVICE_UNAVAILABLE.value(),
          null,
          ExchangeRefusals.RELAY_BUSY,
          "The gateway is relaying as many large change sets as it admits at once; retry after"
              + " Retry-After or send smaller change sets.");
    }

    /**
     * Whether the relay produced a usable answer.
     *
     * @return {@code true} for a 2xx answer
     */
    public boolean isOk() {
      return body != null;
    }
  }
}
