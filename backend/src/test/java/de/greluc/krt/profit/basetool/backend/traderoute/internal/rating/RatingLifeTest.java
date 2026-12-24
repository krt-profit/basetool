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

package de.greluc.krt.profit.basetool.backend.traderoute.internal.rating;

import static org.assertj.core.api.Assertions.assertThat;

import de.greluc.krt.profit.basetool.backend.support.BoundProperties;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RatingScale;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.TradeRouteProperties;
import java.time.Duration;
import java.time.Instant;
import org.junit.jupiter.api.Test;

/** How long a report counts and how much (REQ-TRADE-121, REQ-TRADE-122). */
class RatingLifeTest {

  private static final Instant NOW = Instant.parse("2954-06-15T12:00:00Z");
  private static final TradeRouteProperties.Ratings SETTINGS =
      BoundProperties.defaults(TradeRouteProperties.class).ratings();

  private final RatingLife life = new RatingLife(SETTINGS, NOW, null);

  @Test
  void aReportWeighsHalfAfterItsScalesHalfLife() {
    assertThat(life.weight(RatingScale.DANGER, NOW)).isEqualTo(1);
    assertThat(life.weight(RatingScale.DANGER, daysAgo(14))).isEqualTo(0.5);
    assertThat(life.weight(RatingScale.BUGS, daysAgo(30))).isEqualTo(0.5);
    assertThat(life.weight(RatingScale.AVAILABILITY, daysAgo(14))).isEqualTo(0.25);
  }

  @Test
  void aReportStopsCountingAfterFourHalfLives() {
    assertThat(life.counts(RatingScale.DANGER, daysAgo(56))).isTrue();
    assertThat(life.counts(RatingScale.DANGER, daysAgo(57))).isFalse();
    assertThat(life.counts(RatingScale.BUGS, daysAgo(120))).isTrue();
    assertThat(life.counts(RatingScale.BUGS, daysAgo(121))).isFalse();
    assertThat(life.counts(RatingScale.AVAILABILITY, daysAgo(28))).isTrue();
    assertThat(life.counts(RatingScale.AVAILABILITY, daysAgo(29))).isFalse();
    assertThat(life.until(RatingScale.DANGER, NOW)).isEqualTo(NOW.plus(Duration.ofDays(56)));
  }

  @Test
  void aPatchChangeEndsBugAndAvailabilityReportsButNotDanger() {
    RatingLife patched = new RatingLife(SETTINGS, NOW, daysAgo(2));

    assertThat(patched.counts(RatingScale.BUGS, daysAgo(3))).isFalse();
    assertThat(patched.counts(RatingScale.AVAILABILITY, daysAgo(3))).isFalse();
    assertThat(patched.counts(RatingScale.DANGER, daysAgo(3))).isTrue();
    assertThat(patched.counts(RatingScale.BUGS, daysAgo(2))).isTrue();
    assertThat(patched.counts(RatingScale.BUGS, daysAgo(1))).isTrue();
  }

  private static Instant daysAgo(int days) {
    return NOW.minus(Duration.ofDays(days));
  }
}
