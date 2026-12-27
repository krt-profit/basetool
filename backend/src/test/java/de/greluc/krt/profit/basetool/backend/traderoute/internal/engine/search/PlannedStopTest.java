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

package de.greluc.krt.profit.basetool.backend.traderoute.internal.engine.search;

import static org.assertj.core.api.Assertions.assertThat;

import de.greluc.krt.profit.basetool.backend.traderoute.api.LoadingMode;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.engine.loading.BoxMix;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.engine.loading.LoadingJob;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.Test;

/** What a stop says about its loading (REQ-TRADE-015, REQ-TRADE-076). */
class PlannedStopTest {

  @Test
  void aStopNamesItsModesAndAddsUpTheFeesOfEveryShip() {
    PlannedStop stop =
        stop(
            new ShipHandling(
                job(LoadingMode.AUTO_LOAD, 100.4), job(LoadingMode.FREIGHT_ELEVATOR, null)),
            new ShipHandling(null, job(LoadingMode.AUTO_LOAD, 50.2)),
            new ShipHandling(null, null));

    assertThat(stop.loadingModes())
        .containsExactlyInAnyOrder(LoadingMode.AUTO_LOAD, LoadingMode.FREIGHT_ELEVATOR);
    assertThat(stop.autoLoadFee()).isEqualTo(151);
  }

  @Test
  void aStopWithoutAutoLoadHasNoFee() {
    assertThat(stop(new ShipHandling(null, job(LoadingMode.LOADING_DOCK, null))).autoLoadFee())
        .isNull();
    assertThat(stop().loadingModes()).isEmpty();
  }

  private static PlannedStop stop(ShipHandling... ships) {
    return new PlannedStop(UUID.randomUUID(), List.of(), List.of(ships), 0, 0);
  }

  private static LoadingJob job(LoadingMode mode, @Nullable Double fee) {
    return new LoadingJob(mode, new BoxMix(Map.of()), 60, fee, Set.of());
  }
}
