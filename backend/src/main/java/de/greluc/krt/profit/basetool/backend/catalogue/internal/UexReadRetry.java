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

package de.greluc.krt.profit.basetool.backend.catalogue.internal;

import de.greluc.krt.profit.basetool.backend.catalogue.api.CatalogueMetricNames;
import de.greluc.krt.profit.basetool.backend.platform.api.ResponseSizeLimitInterceptor;
import de.greluc.krt.profit.basetool.logging.LogSafe;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import java.io.IOException;
import java.time.Duration;
import java.util.Set;
import java.util.function.Supplier;
import lombok.extern.slf4j.Slf4j;
import org.jetbrains.annotations.NotNull;
import org.springframework.boot.http.client.FilteredHostException;
import org.springframework.core.NestedExceptionUtils;
import org.springframework.core.retry.RetryException;
import org.springframework.core.retry.RetryListener;
import org.springframework.core.retry.RetryPolicy;
import org.springframework.core.retry.RetryState;
import org.springframework.core.retry.RetryTemplate;
import org.springframework.core.retry.Retryable;
import org.springframework.web.client.RestClientResponseException;

/**
 * Repeats a UEX read that failed in transit, with a doubling pause between the attempts
 * (REQ-DATA-052).
 *
 * <p>In transit means an I/O failure while connecting, waiting for the answer or reading its body,
 * the read timeout included, or a {@code 502}, {@code 503} or {@code 504} answer. A body past the
 * size cap, a refused address, any other status and a body that does not decode fail at once.
 */
@Slf4j
final class UexReadRetry {

  /** Factor between two consecutive pauses. */
  private static final double BACKOFF_MULTIPLIER = 2.0;

  /** Gateway and availability statuses a repeated read can get past. */
  private static final Set<Integer> TRANSIENT_STATUSES = Set.of(502, 503, 504);

  /**
   * Cap for the failure text in the retry log line; a status failure carries part of the upstream
   * body, which is third-party text.
   */
  private static final int MAX_CAUSE_LOG_LENGTH = 300;

  /** Runs one read with the bounded policy and reports each repetition. */
  private final RetryTemplate template;

  /**
   * Builds the policy from the configuration and registers the retry counter.
   *
   * @param properties the {@code krt.uex.*} configuration with the attempt bound and first pause
   * @param meterRegistry the registry of {@link CatalogueMetricNames#EXTERNAL_FETCH_RETRIES}
   */
  UexReadRetry(@NotNull UexProperties properties, @NotNull MeterRegistry meterRegistry) {
    int maxAttempts = properties.maxAttempts();
    this.template =
        new RetryTemplate(
            RetryPolicy.builder()
                .maxRetries(maxAttempts - 1L)
                .delay(Duration.ofMillis(properties.retryDelayMillis()))
                .multiplier(BACKOFF_MULTIPLIER)
                .predicate(UexReadRetry::failedInTransit)
                .build());
    this.template.setRetryListener(
        new RetryLogger(
            meterRegistry.counter(
                CatalogueMetricNames.EXTERNAL_FETCH_RETRIES,
                CatalogueMetricNames.TAG_SOURCE,
                CatalogueMetricNames.SOURCE_UEX),
            maxAttempts));
  }

  /**
   * Runs a read and repeats it while it fails in transit and attempts remain.
   *
   * @param <T> the decoded body type
   * @param resourceLabel the label of the read in log lines
   * @param read one HTTP read
   * @return the first successful result
   * @throws RuntimeException the failure of the last attempt, or the first failure that is not in
   *     transit
   */
  <T> T read(String resourceLabel, @NotNull Supplier<T> read) {
    try {
      return template.execute(new LabelledRead<>(resourceLabel, read));
    } catch (RetryException e) {
      Throwable last = e.getCause();
      if (last instanceof RuntimeException failure) {
        throw failure;
      }
      if (last instanceof Error error) {
        throw error;
      }
      throw new IllegalStateException("UEX read of " + resourceLabel + " failed", e);
    }
  }

  /**
   * Tells a failure in transit from a deterministic refusal.
   *
   * @param failure what the read threw
   * @return {@code true} for a transient status, or for an I/O failure in the cause chain that is
   *     neither the size cap nor the address filter
   */
  static boolean failedInTransit(@NotNull Throwable failure) {
    if (failure instanceof RestClientResponseException response) {
      return TRANSIENT_STATUSES.contains(response.getStatusCode().value());
    }
    boolean io = false;
    for (Throwable cause = failure; cause != null; cause = cause.getCause()) {
      if (cause instanceof ResponseSizeLimitInterceptor.LimitExceededException
          || cause instanceof FilteredHostException) {
        return false;
      }
      io |= cause instanceof IOException;
    }
    return io;
  }

  /**
   * One UEX read under its log label.
   *
   * @param <T> the decoded body type
   * @param label the label of the read in log lines
   * @param read one HTTP read
   */
  private record LabelledRead<T>(String label, Supplier<T> read) implements Retryable<T> {

    /**
     * Runs the HTTP read once.
     *
     * @return the decoded body
     */
    @Override
    public T execute() {
      return read.get();
    }

    /**
     * Names the read for the retry log line.
     *
     * @return the resource label
     */
    @Override
    public String getName() {
      return label;
    }
  }

  /**
   * Logs and counts each repetition before it runs.
   *
   * @param retries the counter of {@link CatalogueMetricNames#EXTERNAL_FETCH_RETRIES}
   * @param maxAttempts the attempts per read, the first one included
   */
  private record RetryLogger(Counter retries, int maxAttempts) implements RetryListener {

    /**
     * Counts the repetition about to run and logs the failure that caused it.
     *
     * @param policy the active policy
     * @param retryable the read about to run again
     * @param state the failures so far; its retry count numbers this repetition from 1
     */
    @Override
    public void beforeRetry(
        RetryPolicy policy, @NotNull Retryable<?> retryable, @NotNull RetryState state) {
      retries.increment();
      log.warn(
          "UEX read of {} failed in transit, attempt {} of {} follows: {}",
          retryable.getName(),
          state.getRetryCount() + 1,
          maxAttempts,
          LogSafe.text(
              NestedExceptionUtils.getMostSpecificCause(state.getLastException()).toString(),
              MAX_CAUSE_LOG_LENGTH));
    }
  }
}
