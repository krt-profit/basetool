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

package de.greluc.krt.profit.basetool.backend.catalogue.internal.loaner;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import de.greluc.krt.profit.basetool.backend.catalogue.api.CatalogueMetricNames;
import de.greluc.krt.profit.basetool.backend.platform.api.MetricNames;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * The waiting revision's gauges read its age on the series of its reason and its open texts, and 0
 * while none waits (REQ-HANGAR-033, REQ-OBS-011).
 */
class LoanerMatrixWaitingGaugesTest {

  private static final Instant FIRST_READ = Instant.parse("2026-11-20T06:00:00Z");
  private static final Instant NOW = FIRST_READ.plus(Duration.ofDays(8));

  private final LoanerMatrixStates states = mock(LoanerMatrixStates.class);
  private final SimpleMeterRegistry registry = new SimpleMeterRegistry();
  private LoanerMatrixWaitingGauges gauges;

  @BeforeEach
  void setUp() {
    gauges = new LoanerMatrixWaitingGauges(states, Clock.fixed(NOW, ZoneOffset.UTC));
    gauges.register(registry);
  }

  @Test
  void everySeriesStartsAtZero() {
    assertThat(age("open_texts")).isZero();
    assertThat(age("row_threshold")).isZero();
    assertThat(openTexts()).isZero();
  }

  @Test
  void aRevisionWaitingForConfirmationsReadsItsAgeAndItsOpenTexts() {
    when(states.current()).thenReturn(waiting(3, LoanerWaitingReason.OPEN_TEXTS));

    gauges.sample();

    assertThat(age("open_texts")).isEqualTo(Duration.ofDays(8).toSeconds());
    assertThat(age("row_threshold")).isZero();
    assertThat(openTexts()).isEqualTo(3.0);
  }

  @Test
  void aRevisionWaitingPastTheThresholdReadsItsAgeOnItsOwnSeries() {
    when(states.current()).thenReturn(waiting(0, LoanerWaitingReason.ROW_THRESHOLD));

    gauges.sample();

    assertThat(age("row_threshold")).isEqualTo(Duration.ofDays(8).toSeconds());
    assertThat(age("open_texts")).isZero();
    assertThat(openTexts()).isZero();
  }

  @Test
  void aPendingRevisionThatMayApplyWaitsOnNoSeries() {
    when(states.current()).thenReturn(waiting(0, null));

    gauges.sample();

    assertThat(age("open_texts")).isZero();
    assertThat(age("row_threshold")).isZero();
  }

  @Test
  void theGaugesFallBackToZeroOnceNoRevisionWaits() {
    when(states.current())
        .thenReturn(waiting(3, LoanerWaitingReason.OPEN_TEXTS), new LoanerMatrixState(null, null));
    gauges.sample();

    gauges.sample();

    assertThat(age("open_texts")).isZero();
    assertThat(openTexts()).isZero();
  }

  private double age(@NotNull String reason) {
    return registry
        .get(CatalogueMetricNames.LOANER_MATRIX_REVISION_WAITING_AGE)
        .tag(MetricNames.TAG_REASON, reason)
        .gauge()
        .value();
  }

  private double openTexts() {
    return registry.get(CatalogueMetricNames.LOANER_MATRIX_OPEN_TEXTS).gauge().value();
  }

  /**
   * Builds a matrix whose newest revision, first read 8 days ago, is pending.
   *
   * @param open how many of its texts are open
   * @param reason why it waits, or {@code null} when it may apply
   * @return the matrix with no revision in force and that one pending
   */
  private static @NotNull LoanerMatrixState waiting(
      int open, @Nullable LoanerWaitingReason reason) {
    LoanerMatrixRevision revision = new LoanerMatrixRevision();
    revision.setId(UUID.randomUUID());
    revision.setFirstReadAt(FIRST_READ);
    revision.setLastReadAt(FIRST_READ);
    revision.setArticleUpdatedAt(FIRST_READ);
    revision.setRowCount(1);
    return new LoanerMatrixState(
        null,
        new LoanerMatrixState.Pending(
            revision,
            new ResolvedLoanerMatrix(List.of(), open),
            new LoanerRowDiff(List.of(), List.of()),
            reason));
  }
}
