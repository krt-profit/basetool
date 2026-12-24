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

package de.greluc.krt.profit.basetool.backend.traderoute.internal.engine;

import static org.assertj.core.api.Assertions.assertThat;

import de.greluc.krt.profit.basetool.backend.traderoute.api.RatingAggregate;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RatingObject;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteOfferFilters;
import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** The rating thresholds of a request (REQ-TRADE-026, REQ-TRADE-128). */
class RatingAdmissionTest {

  private final RatingAdmission limited =
      new RatingAdmission(
          new RouteOfferFilters(false, new BigDecimal("3"), new BigDecimal("2.5"), 50));

  @Test
  @DisplayName("a threshold keeps a value at the limit and refuses one beyond it")
  void aThresholdRefusesBeyondTheLimit() {
    assertThat(limited.admitsDanger(rated("3.0"))).isTrue();
    assertThat(limited.admitsDanger(rated("3.1"))).isFalse();
    assertThat(limited.admitsBugs(rated("2.5"))).isTrue();
    assertThat(limited.admitsBugs(rated("2.6"))).isFalse();
    assertThat(limited.admitsAvailability(rated("50"))).isTrue();
    assertThat(limited.admitsAvailability(rated("49.9"))).isFalse();
  }

  @Test
  @DisplayName("a threshold leaves an object with too few ratings, or none, alone")
  void aThresholdNeedsEnoughMembers() {
    RatingAggregate thin = rated("5", false);

    assertThat(limited.admitsDanger(thin)).isTrue();
    assertThat(limited.admitsBugs(thin)).isTrue();
    assertThat(limited.admitsAvailability(thin)).isTrue();
    assertThat(limited.admitsDanger(null)).isTrue();
    assertThat(limited.admitsBugs(null)).isTrue();
    assertThat(limited.admitsAvailability(null)).isTrue();
  }

  @Test
  @DisplayName("without thresholds every value passes")
  void withoutThresholdsEverythingPasses() {
    RatingAdmission open = new RatingAdmission(RouteOfferFilters.DEFAULT);

    assertThat(open.admitsDanger(rated("5"))).isTrue();
    assertThat(open.admitsBugs(rated("5"))).isTrue();
    assertThat(open.admitsAvailability(rated("0"))).isTrue();
  }

  private static RatingAggregate rated(String value) {
    return rated(value, true);
  }

  private static RatingAggregate rated(String value, boolean conclusive) {
    return new RatingAggregate(
        RatingObject.bugs(new UUID(0, 1)), new BigDecimal(value), 2, conclusive, 0, List.of());
  }
}
