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

package de.greluc.krt.profit.basetool.backend.traderoute.internal;

import static org.assertj.core.api.Assertions.assertThat;

import de.greluc.krt.profit.basetool.backend.support.BoundProperties;
import de.greluc.krt.profit.basetool.backend.traderoute.api.KindMinutes;
import de.greluc.krt.profit.basetool.backend.traderoute.api.LocationKind;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.engine.StopOverheads;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/** The configured stop times and how a member's own replace them (REQ-TRADE-014, REQ-TRADE-038). */
class StopOverheadsTest {

  private static final KindMinutes NOTHING = new KindMinutes(null, null, null, null);

  @ParameterizedTest
  @CsvSource({"SPACE_STATION,240,60", "OUTPOST,300,60", "CITY,600,120", "OTHER,300,60"})
  void theDefaultsAreTheSpecifiedOnes(LocationKind kind, int overhead, int surcharge) {
    RouteTimeSettings settings = BoundProperties.defaults(TradeRouteProperties.class).time();
    StopOverheads times =
        StopOverheads.of(settings.stopOverhead().minutes(), settings.convoySurcharge().minutes());

    assertThat(times.overheadSeconds(kind)).isEqualTo(overhead);
    assertThat(times.convoySurchargeSeconds(kind)).isEqualTo(surcharge);
  }

  @Test
  void anOwnValueReplacesItsDefaultAloneAndZeroIsAValue() {
    KindMinutes own = new KindMinutes(null, 0, 7, null);

    assertThat(own.orElse(new KindMinutes(1, 2, 3, 4))).isEqualTo(new KindMinutes(1, 0, 7, 4));
    assertThat(NOTHING.orElse(own)).isEqualTo(own);
  }

  @Test
  void aConfiguredValueIsBound() {
    TradeRouteProperties bound =
        BoundProperties.bind(
            TradeRouteProperties.class,
            Map.of("time.stop-overhead.city", 12, "time.convoy-surcharge.city", 3));

    assertThat(bound.time().stopOverhead().minutes()).isEqualTo(new KindMinutes(4, 5, 12, 5));
    assertThat(bound.time().convoySurcharge().minutes()).isEqualTo(new KindMinutes(1, 1, 3, 1));
  }
}
