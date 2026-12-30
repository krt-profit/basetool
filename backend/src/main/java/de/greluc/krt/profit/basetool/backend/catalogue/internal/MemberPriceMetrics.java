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
import de.greluc.krt.profit.basetool.backend.platform.api.MetricNames;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import org.jetbrains.annotations.NotNull;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/** Counts the prices members entered by whether they count for a range (REQ-TRADE-199). */
@Component
class MemberPriceMetrics {

  private final Counter counted;
  private final Counter outOfBounds;

  /**
   * Registers both series, so that each starts at zero.
   *
   * @param registry the meters of the application
   */
  MemberPriceMetrics(@NotNull MeterRegistry registry) {
    counted = reports(registry, CatalogueMetricNames.MEMBER_PRICE_COUNTED);
    outOfBounds = reports(registry, CatalogueMetricNames.MEMBER_PRICE_OUT_OF_BOUNDS);
  }

  @NotNull
  private static Counter reports(@NotNull MeterRegistry registry, @NotNull String outcome) {
    return Counter.builder(CatalogueMetricNames.MEMBER_PRICE_REPORTS)
        .description("Prices members entered in a flight other than planned.")
        .tag(MetricNames.TAG_OUTCOME, outcome)
        .register(registry);
  }

  /**
   * Counts some prices once the transaction is committed.
   *
   * @param taken how many widen a range
   * @param leftOut how many are left out
   */
  void countCommitted(int taken, int leftOut) {
    TransactionSynchronizationManager.registerSynchronization(
        new TransactionSynchronization() {
          @Override
          public void afterCommit() {
            counted.increment(taken);
            outOfBounds.increment(leftOut);
          }
        });
  }
}
