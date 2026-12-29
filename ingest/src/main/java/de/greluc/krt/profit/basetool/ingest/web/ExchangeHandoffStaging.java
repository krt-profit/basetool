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

package de.greluc.krt.profit.basetool.ingest.web;

import de.greluc.krt.profit.basetool.ingest.config.IngestProperties;
import de.greluc.krt.profit.basetool.ingest.gate.ExchangeRequestContext;
import de.greluc.krt.profit.basetool.ingest.handoff.HandoffStagingService;
import de.greluc.krt.profit.basetool.ingest.observability.ExchangeRefusals;
import de.greluc.krt.profit.basetool.ingest.observability.MetricNames;
import de.greluc.krt.profit.basetool.ingest.registry.ExchangeUnavailableException;
import de.greluc.krt.profit.basetool.ingest.store.ExchangeBudget;
import de.greluc.krt.profit.basetool.ingest.store.ExchangeQuotas;
import io.micrometer.core.instrument.MeterRegistry;
import jakarta.servlet.http.HttpServletRequest;
import java.time.Duration;
import java.util.UUID;
import java.util.function.Function;
import java.util.function.Supplier;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.springframework.dao.DataAccessException;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Component;

/**
 * Stages a draft or a held change set as a handoff within the exchange's byte budget (REQ-XCH-023)
 * and answers a staging the budget refuses or the store cannot take.
 */
@Slf4j
@Component
@RequiredArgsConstructor
class ExchangeHandoffStaging {

  /** Seconds a client waits after the staging store failed. */
  private static final long RETRY_AFTER_SECONDS = 60;

  /** The detail of a staging the byte budget refused. */
  private static final String BUDGET_EXHAUSTED_DETAIL =
      "The exchange's storage budget is full; try again later.";

  private final ExchangeBudget budget;
  private final ExchangeQuotas quotas;
  private final IngestProperties ingestProperties;
  private final MeterRegistry meterRegistry;

  /** Shapes the refusal of a staging that cannot complete. */
  private final ExchangeRelayResponses responses;

  /** What a handoff holds, which names it in the failure's log line and answer. */
  @RequiredArgsConstructor
  enum Subject {
    /** A draft staged for the member's review in the browser. */
    DRAFT("draft", "The draft cannot be staged; try again later."),

    /** A change set the mass-change guard held back for the member's confirmation. */
    MASS_CHANGE("mass change", "The confirmation cannot be prepared; try again later.");

    /** The noun a failed staging is logged with. */
    private final String noun;

    /** The detail of the {@code 503} a failed staging answers with. */
    private final String unavailableDetail;
  }

  /**
   * Stages a handoff within the byte budget and turns the staged handoff into the client's answer.
   *
   * @param subject what the handoff holds
   * @param context the admitted request
   * @param request the write, whose quota count a budget refusal gives back
   * @param bytes the size the handoff will be staged with
   * @param stage stages the handoff
   * @param answer turns the staged handoff into the client's answer
   * @return the answer; {@code 503 EXCHANGE_BUDGET_EXHAUSTED} when the handoff does not fit the
   *     budget; {@code 503 SERVICE_UNAVAILABLE} when the budget or the store cannot be reached
   */
  @NotNull
  ResponseEntity<?> stage(
      @NotNull Subject subject,
      @NotNull ExchangeRequestContext context,
      @NotNull HttpServletRequest request,
      long bytes,
      @NotNull Supplier<HandoffStagingService.Staged> stage,
      @NotNull Function<HandoffStagingService.Staged, ResponseEntity<?>> answer) {
    HandoffStagingService.Staged staged;
    try {
      Duration ttl =
          switch (subject) {
            case DRAFT -> ingestProperties.handoffTtl();
            case MASS_CHANGE -> ingestProperties.massChangeTtl();
          };
      staged = withinBudget(context, bytes, ttl, stage);
      if (staged == null) {
        return budgetExhausted(context, request, bytes);
      }
    } catch (ExchangeUnavailableException | DataAccessException e) {
      log.warn("A {} could not be staged: {}", subject.noun, e.getClass().getSimpleName());
      countStagingFailure();
      return responses.unavailable(
          ExchangeRefusals.SERVICE_UNAVAILABLE, subject.unavailableDetail, RETRY_AFTER_SECONDS);
    }
    return answer.apply(staged);
  }

  /**
   * Reserves the handoff's size atomically, stages it and settles the reservation on the staged
   * key, or frees the reservation when staging fails.
   *
   * @param context the admitted request
   * @param bytes the size the handoff will be staged with
   * @param ttl how long to count the handoff against the budget
   * @param stage stages the handoff
   * @return the staged handoff, or {@code null} when it does not fit the budget
   * @throws ExchangeUnavailableException if the budget cannot be reached
   */
  private @Nullable HandoffStagingService.Staged withinBudget(
      @NotNull ExchangeRequestContext context,
      long bytes,
      @NotNull Duration ttl,
      @NotNull Supplier<HandoffStagingService.Staged> stage) {
    String pending = ExchangeBudget.PENDING_PREFIX + UUID.randomUUID();
    if (!budget.reserve(context.clientId(), context.member(), pending, bytes, ttl)) {
      return null;
    }
    HandoffStagingService.Staged staged;
    try {
      staged = stage.get();
    } catch (RuntimeException e) {
      budget.release(context.clientId(), context.member(), pending, bytes);
      throw e;
    }
    if (!budget.settle(
        context.clientId(), context.member(), pending, bytes, staged.key(), staged.bytes(), ttl)) {
      log.warn("A staged handoff stays counted under its reservation");
    }
    return staged;
  }

  /**
   * Answers a staging the byte budget refused: gives the write's quota count back and tells the
   * client to retry once enough of the budget has expired to hold the staged bytes.
   *
   * @param context the admitted request
   * @param request the write
   * @param bytes the size the handoff would have been staged with
   * @return {@code 503 EXCHANGE_BUDGET_EXHAUSTED} with {@code Retry-After}
   */
  private @NotNull ResponseEntity<?> budgetExhausted(
      @NotNull ExchangeRequestContext context, @NotNull HttpServletRequest request, long bytes) {
    quotas.refundCounted(request);
    return responses.unavailable(
        ExchangeRefusals.EXCHANGE_BUDGET_EXHAUSTED,
        BUDGET_EXHAUSTED_DETAIL,
        budget.retryAfterSeconds(context.clientId(), context.member(), bytes));
  }

  /**
   * Counts a draft or change set that could not be staged on {@code
   * basetool_ingest_handoff_errors_total{reason="staging_unavailable"}}, the series {@code
   * IngestStagingUnavailable} reads.
   */
  private void countStagingFailure() {
    meterRegistry
        .counter(
            MetricNames.INGEST_HANDOFF_ERRORS,
            MetricNames.TAG_REASON,
            MetricNames.REASON_STAGING_UNAVAILABLE)
        .increment();
  }
}
