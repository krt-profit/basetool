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

package de.greluc.krt.profit.basetool.ingest.limits;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Arrays;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/** The bounded outcome of a catalogue read, from its status and noted code (REQ-CATX-014). */
class ExchangeCatalogOutcomeTest {

  @ParameterizedTest
  @CsvSource(
      nullValues = "null",
      value = {
        "200, null, ok",
        "304, null, not_modified",
        "429, RATE_LIMITED, rate_limited",
        "429, QUOTA_EXCEEDED, quota_exceeded",
        "410, CATALOG_VERSION_EXPIRED, expired",
        "404, NOT_FOUND, not_found",
        "503, CATALOG_NOT_READY, not_ready",
        "503, SERVICE_UNAVAILABLE, failed",
        "502, BACKEND_RELAY_FAILED, failed",
        "500, null, failed",
        "299, null, failed"
      })
  void eachAnswerHasItsOutcome(int status, String code, String label) {
    assertThat(ExchangeCatalogOutcome.of(status, code).getLabel()).isEqualTo(label);
  }

  @Test
  void theLabelsAreTheEightTheAlertAndTheDashboardRead() {
    assertThat(Arrays.stream(ExchangeCatalogOutcome.values()).map(ExchangeCatalogOutcome::getLabel))
        .containsExactly(
            "ok",
            "not_modified",
            "rate_limited",
            "quota_exceeded",
            "expired",
            "not_found",
            "not_ready",
            "failed");
  }
}
