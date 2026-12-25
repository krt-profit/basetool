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

package de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.reduced;

import de.greluc.krt.profit.basetool.backend.catalogue.api.CargoBoxValue;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kCargoLoadingRuleDto;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kGap;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kSourced;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.Unmodifiable;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.node.StringNode;

/** Reads the game's global records of the cargo loading times and fees (REQ-P4K-120). */
final class P4kReducedCargoLoading {

  /** The global record of the loading times. */
  private static final String LOADING = "configurations.cargoLoadingGlobals";

  /** The global record of the automatic loading fees. */
  private static final String SHOP_COMMODITIES = "configurations.shopCommodityGlobals";

  /** The datasets this part reads. */
  static final Set<String> PATHS = Set.of(LOADING, SHOP_COMMODITIES);

  private final List<P4kCargoLoadingRuleDto> rules = new ArrayList<>();

  /**
   * Takes one row; about a field the row's dataset does not hold it tells nothing.
   *
   * @param row the row
   */
  void accept(@NotNull JsonNode row) {
    rules.add(
        new P4kCargoLoadingRuleDto(
            P4kReducedCells.text(row.get("guid")),
            P4kReducedCells.text(row.get("className")),
            P4kReducedCells.text(row.get("recordPath")),
            P4kReducedCells.identityOrigin(row),
            P4kReducedCells.sourcedNumber(row.get("autoLoadingBaseLoadingTime")),
            P4kReducedCells.sourcedNumber(row.get("autoLoadingBaseUnloadingTime")),
            P4kReducedCells.sourcedNumber(row.get("cargoDeckLoadingTimePerSCU")),
            byBox(row.get("autoLoadingBoxSizeLoadingTime")),
            byBox(row.get("autoLoadingBoxSizeUnloadingTime")),
            P4kReducedCells.sourcedNumber(row.get("autoLoadingBasePrice")),
            byBox(row.get("autoLoadingBoxSizePrices"))));
  }

  /**
   * Returns the records.
   *
   * @return the records in the order of the catalogue
   */
  @NotNull
  @Unmodifiable
  List<P4kCargoLoadingRuleDto> build() {
    return List.copyOf(rules);
  }

  /**
   * Reads the values per box size.
   *
   * @param cell the cell holding them, or {@code null}
   * @return the stated values by ascending size with the strictest origin of the cell; the absent
   *     value when the cell states none, and the gap of the cell or {@link P4kGap#UNREADABLE} when
   *     it or one of its values cannot be read
   */
  @NotNull
  private static P4kSourced<List<CargoBoxValue>> byBox(@Nullable JsonNode cell) {
    JsonNode boxes = P4kReducedCells.field(cell, "byScu");
    if (!boxes.isObject()) {
      return P4kSourced.missing(
          P4kReducedCells.gap(
              P4kReducedCells.value(cell).isObject()
                  ? P4kReducedCells.child(cell, "byScu")
                  : cell));
    }
    List<CargoBoxValue> values = new ArrayList<>();
    for (Map.Entry<String, JsonNode> box : boxes.properties()) {
      Double boxScu = P4kReducedCells.number(StringNode.valueOf(box.getKey()));
      P4kSourced<Double> value = P4kReducedCells.sourcedNumber(box.getValue());
      if (boxScu == null || value.gap() == P4kGap.UNREADABLE) {
        return P4kSourced.missing(P4kGap.UNREADABLE);
      }
      if (value.value() != null) {
        values.add(new CargoBoxValue(boxScu, value.value()));
      }
    }
    values.sort(Comparator.comparingDouble(CargoBoxValue::boxScu));
    return values.isEmpty()
        ? P4kSourced.absent()
        : new P4kSourced<>(List.copyOf(values), P4kReducedCells.strictest(cell));
  }
}
