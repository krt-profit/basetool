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

import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeLoadingAdvice;
import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeLoadingConcern;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.Unmodifiable;

/** Combines loading checks at one stop without combining the boxes of separate lots. */
final class StopLoadingAdvice {
  /** One ship's total for a commodity at this stop. */
  private record Share(int ship, @NotNull UUID commodity) {}

  /** The planned and packable SCU summed over the individual lots. */
  private record Quantity(int planned, int whole, boolean hasCommonSize) {
    @NotNull
    Quantity plus(@NotNull Quantity more) {
      return new Quantity(
          planned + more.planned, whole + more.whole, hasCommonSize || more.hasCommonSize);
    }
  }

  private final Set<TradeLoadingAdvice> warnings = new LinkedHashSet<>();
  private final Map<Share, Quantity> quantities = new LinkedHashMap<>();

  void warn(int ship, @Nullable UUID commodity, @NotNull TradeLoadingConcern concern) {
    warnings.add(new TradeLoadingAdvice(ship, commodity, concern, null, null));
  }

  void count(int ship, @NotNull UUID commodity, int planned, int whole, boolean hasCommonSize) {
    quantities.merge(
        new Share(ship, commodity), new Quantity(planned, whole, hasCommonSize), Quantity::plus);
    if (!hasCommonSize) {
      warn(ship, commodity, TradeLoadingConcern.BOXES_INCOMPATIBLE);
    }
  }

  @NotNull
  @Unmodifiable
  List<TradeLoadingAdvice> checks() {
    List<TradeLoadingAdvice> result = new ArrayList<>(warnings);
    quantities.forEach((share, quantity) -> {
      if (quantity.hasCommonSize() && quantity.whole() < quantity.planned()) {
        result.add(
            new TradeLoadingAdvice(
                share.ship(),
                share.commodity(),
                TradeLoadingConcern.PARTIAL_BOX,
                quantity.planned(),
                quantity.whole()));
      }
    });
    return List.copyOf(result);
  }
}
