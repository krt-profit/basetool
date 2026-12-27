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

package de.greluc.krt.profit.basetool.backend.traderoute.internal.engine.loading;

import static org.assertj.core.api.Assertions.assertThat;

import de.greluc.krt.profit.basetool.backend.traderoute.api.LoadingMode;
import de.greluc.krt.profit.basetool.backend.traderoute.api.LocationKind;
import de.greluc.krt.profit.basetool.backend.traderoute.api.StopEstimate;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.engine.RouteShip;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.engine.RouteTerminal;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.Test;

/** The time and the fee of a loading job (REQ-TRADE-015, REQ-TRADE-016). */
class LoadingTimesTest {

  private static final Set<LoadingMode> EVERY_MODE = Set.of(LoadingMode.values());
  private static final List<Integer> BOXES = List.of(1, 2, 4, 8, 16, 24, 32);

  private final LoadingTimes times = new LoadingTimes(rules(false), EVERY_MODE);

  @Test
  void anAutoLoadJobTakesItsBaseAndTheTimeOfEachBox() {
    LoadingJob job = times.at(terminal(32, LoadingMode.AUTO_LOAD), ship(BOXES)).load(75, 10);

    assertThat(job.mode()).isEqualTo(LoadingMode.AUTO_LOAD);
    assertThat(job.boxes().boxes()).isEqualTo(Map.of(32, 2, 8, 2, 2, 2, 1, 1));
    assertThat(job.seconds()).isEqualTo(120 + 2 * 18 + 2 * 8 + 2 * 3 + 2);
    assertThat(job.fee()).isEqualTo(150 + 2 * 680 + 2 * 190 + 2 * 55 + 30);
    assertThat(job.estimates()).isEmpty();
  }

  @Test
  void unloadingHasItsOwnTimes() {
    ShipLoading loading = times.at(terminal(32, LoadingMode.AUTO_LOAD), ship(BOXES));

    assertThat(loading.unload(32).seconds()).isEqualTo(90 + 9);
  }

  @Test
  void theSecondsAloneAreThoseOfTheJob() {
    ShipLoading loading = times.at(terminal(32, LoadingMode.values()), ship(BOXES));

    for (int scu : new int[] {1, 31, 64, 700, 3200}) {
      assertThat(loading.loadSeconds(scu, 5)).isEqualTo(loading.load(scu, 5).seconds());
      assertThat(loading.unloadSeconds(scu, 5)).isEqualTo(loading.unload(scu, 5).seconds());
    }
  }

  @Test
  void theTerminalAndTheShipBothLimitTheBoxes() {
    assertThat(boxesOf(8, List.of(1, 2, 4, 8, 16))).isEqualTo(Map.of(8, 4));
    assertThat(boxesOf(32, List.of(1, 2, 4))).isEqualTo(Map.of(4, 8));
  }

  @Test
  void anUnknownTerminalSizeLeavesTheShipsAndIsNoEstimate() {
    LoadingJob job = times.at(terminal(null, LoadingMode.AUTO_LOAD), ship(List.of(1, 16))).load(32);

    assertThat(job.boxes().boxes()).isEqualTo(Map.of(16, 2));
    assertThat(job.estimates()).isEmpty();
  }

  @Test
  void aShipWithoutSizesTakesTheTerminalsAndIsMarked() {
    LoadingJob job = times.at(terminal(16, LoadingMode.FREIGHT_ELEVATOR), ship(List.of())).load(32);

    assertThat(job.boxes().boxes()).isEqualTo(Map.of(16, 2));
    assertThat(job.estimates()).containsExactly(StopEstimate.MISSING_BOX_SIZES);
  }

  @Test
  void aLoadingDockNeedsNeitherBoxSizesNorTheRecord() {
    LoadingTimes defaults = new LoadingTimes(rules(true), EVERY_MODE);

    assertThat(
            defaults
                .at(terminal(32, LoadingMode.LOADING_DOCK), ship(List.of()))
                .load(1)
                .estimates())
        .isEmpty();
  }

  @Test
  void defaultValuesMarkAnAutoLoadJobAlone() {
    LoadingTimes defaults = new LoadingTimes(rules(true), EVERY_MODE);

    assertThat(defaults.at(terminal(32, LoadingMode.AUTO_LOAD), ship(BOXES)).load(1).estimates())
        .containsExactly(StopEstimate.DEFAULT_LOADING_VALUES);
    assertThat(
            defaults
                .at(terminal(32, LoadingMode.FREIGHT_ELEVATOR), ship(BOXES))
                .load(1)
                .estimates())
        .isEmpty();
  }

  @Test
  void theFastestAllowedModeCountsAndOnlyAutoLoadCostsAFee() {
    ShipLoading any = times.at(terminal(32, LoadingMode.values()), ship(BOXES));

    LoadingJob twoBoxes = any.load(64);
    assertThat(twoBoxes.mode()).isEqualTo(LoadingMode.FREIGHT_ELEVATOR);
    assertThat(twoBoxes.seconds()).isEqualTo(40);
    assertThat(twoBoxes.fee()).isNull();
    assertThat(any.load(32 * 9 + 1 + 2 + 4 + 8).mode()).isEqualTo(LoadingMode.FREIGHT_ELEVATOR);
    assertThat(any.load(3200).mode()).isEqualTo(LoadingMode.LOADING_DOCK);
    assertThat(any.load(3200).seconds()).isEqualTo(300);
  }

  @Test
  void aModeTheRequestDoesNotAllowIsUsedOnlyWhereNothingElseIs() {
    LoadingTimes dockOnly = new LoadingTimes(rules(false), Set.of(LoadingMode.LOADING_DOCK));

    assertThat(dockOnly.at(terminal(32, LoadingMode.values()), ship(BOXES)).load(64).mode())
        .isEqualTo(LoadingMode.LOADING_DOCK);
    assertThat(dockOnly.at(terminal(32, LoadingMode.AUTO_LOAD), ship(BOXES)).load(64).mode())
        .isEqualTo(LoadingMode.AUTO_LOAD);
  }

  private Map<Integer, Integer> boxesOf(int terminalSize, List<Integer> shipSizes) {
    return times
        .at(terminal(terminalSize, LoadingMode.AUTO_LOAD), ship(shipSizes))
        .load(32)
        .boxes()
        .boxes();
  }

  private static LoadingRules rules(boolean defaults) {
    return new LoadingRules(
        new BoxRate(120, Map.of(1, 2.0, 2, 3.0, 4, 5.0, 8, 8.0, 16, 12.0, 24, 15.0, 32, 18.0)),
        new BoxRate(90, Map.of(1, 1.0, 32, 9.0)),
        new BoxRate(150, Map.of(1, 30.0, 2, 55.0, 4, 100.0, 8, 190.0, 16, 360.0, 32, 680.0)),
        defaults,
        20,
        300);
  }

  private static RouteTerminal terminal(@Nullable Integer maxContainerScu, LoadingMode... modes) {
    return new RouteTerminal(
        UUID.randomUUID(),
        null,
        null,
        LocationKind.CITY,
        Set.of(modes),
        maxContainerScu,
        false,
        null,
        null);
  }

  private static RouteShip ship(List<Integer> containerSizes) {
    return new RouteShip(UUID.randomUUID(), 4_000, null, true, containerSizes);
  }
}
