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

import de.greluc.krt.profit.basetool.backend.catalogue.api.CargoBoxValue;
import de.greluc.krt.profit.basetool.backend.catalogue.api.CargoLoadingFacts;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.engine.loading.BoxRate;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.engine.loading.LoadingRules;
import java.util.List;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.springframework.stereotype.Component;

/**
 * Takes the loading values from the game's records, or the configured defaults while those are not
 * imported (REQ-TRADE-015, REQ-TRADE-016).
 */
@Component
@RequiredArgsConstructor
class CatalogueLoadingRules {

  private final TradeRouteProperties properties;

  /**
   * Builds the values. The times are taken together or not at all, the fee on its own.
   *
   * @param facts what the game's records state
   * @return the values the engine computes with
   */
  @NotNull
  LoadingRules from(@NotNull CargoLoadingFacts facts) {
    RouteTimeSettings.AutoLoad defaults = properties.time().autoLoad();
    BoxRate imported = rate(facts.baseFee(), facts.boxFees());
    BoxRate fee = imported == null ? defaults.fee() : imported;
    BoxRate loading = rate(facts.baseLoadingSeconds(), facts.boxLoadingSeconds());
    BoxRate unloading = rate(facts.baseUnloadingSeconds(), facts.boxUnloadingSeconds());
    return loading == null || unloading == null
        ? rules(defaults.seconds(), defaults.seconds(), fee, true)
        : rules(loading, unloading, fee, false);
  }

  @NotNull
  private LoadingRules rules(
      @NotNull BoxRate loading,
      @NotNull BoxRate unloading,
      @NotNull BoxRate fee,
      boolean defaults) {
    RouteTimeSettings time = properties.time();
    return new LoadingRules(
        loading,
        unloading,
        fee,
        defaults,
        Math.toIntExact(time.elevatorPerBox().toSeconds()),
        Math.toIntExact(time.dockPerTransfer().toSeconds()));
  }

  /** Joins a base with the values of whole boxes; cargo is traded in whole SCU. */
  @Nullable
  private static BoxRate rate(@Nullable Double base, @Nullable List<CargoBoxValue> perBox) {
    List<CargoBoxValue> whole =
        Stream.ofNullable(perBox).flatMap(List::stream).filter(box -> box.boxScu() >= 1).toList();
    return base == null || whole.isEmpty()
        ? null
        : new BoxRate(
            base,
            whole.stream()
                .collect(
                    Collectors.toMap(
                        box -> (int) box.boxScu(), CargoBoxValue::value, (first, _) -> first)));
  }
}
