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

package de.greluc.krt.profit.basetool.backend.traderoute.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import de.greluc.krt.profit.basetool.backend.traderoute.api.FlightHistoryDetail;
import de.greluc.krt.profit.basetool.backend.traderoute.api.MemberFlight;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteJob;
import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeRoute;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.AnswerPriceRanges;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.RandomRoutes;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.mission.MissionRouteDetail;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.mission.MissionRouteSummary;
import org.junit.jupiter.api.Test;

/** Which answers tell price ranges (REQ-TRADE-199). */
class PriceRangeAdviceTest {

  private final AnswerPriceRanges ranges = mock(AnswerPriceRanges.class);
  private final PriceRangeAdvice advice = new PriceRangeAdvice(ranges);

  @Test
  void whatCanStillBeFlownTellsThem_andAnEndedFlightDoesNot() {
    assertThat(advice.changes(RouteJob.class)).isTrue();
    assertThat(advice.changes(MemberFlight.class)).isTrue();
    assertThat(advice.changes(MissionRouteDetail.class)).isTrue();
    assertThat(advice.changes(FlightHistoryDetail.class)).isFalse();
  }

  @Test
  void theRouteOfAnEndedMissionStaysAsItWasPlanned() {
    MissionRouteDetail over = mission(true);

    assertThat(advice.changed(over)).isSameAs(over);
    verifyNoInteractions(ranges);
  }

  @Test
  void theRouteOfAnOpenMissionTellsThem() {
    MissionRouteDetail told = mission(false);
    when(ranges.in(any(), any())).thenReturn(told);

    assertThat(advice.changed(mission(false))).isSameAs(told);
  }

  private static MissionRouteDetail mission(boolean frozen) {
    TradeRoute plan = new RandomRoutes().route();
    return new MissionRouteDetail(mock(MissionRouteSummary.class), plan, 3, frozen);
  }
}
