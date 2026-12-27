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

package de.greluc.krt.profit.basetool.ingest.relay;

import de.greluc.krt.profit.basetool.ingest.contract.AreaSwitch;
import de.greluc.krt.profit.basetool.ingest.contract.TradeRouteRefusal;
import java.util.Arrays;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import lombok.experimental.UtilityClass;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Unmodifiable;

/**
 * Adds the problem codes that whole enums name to the tables {@link ExchangeRelay} keeps by code.
 */
@UtilityClass
class CodeFamilies {

  /**
   * Adds the area switches and the trade-route refusals to values by code.
   *
   * @param others the other codes' values
   * @param areaValue the value of an area switch
   * @param refusalValue the value of a trade-route refusal
   * @param <V> the value's type
   * @return the values of every code
   * @throws IllegalStateException when a code of a family is among the others
   */
  static <V> @NotNull @Unmodifiable Map<String, V> withFamilies(
      @NotNull Map<String, V> others,
      @NotNull Function<AreaSwitch, V> areaValue,
      @NotNull Function<TradeRouteRefusal, V> refusalValue) {
    return withTradeRoutes(withAreaSwitches(others, areaValue), refusalValue);
  }

  /**
   * Adds the trade-route refusals to values by code (REQ-TXCH-021).
   *
   * @param others the other codes' values
   * @param value the value of a trade-route refusal
   * @param <V> the value's type
   * @return the values of every code
   * @throws IllegalStateException when a trade-route code is among the others
   */
  static <V> @NotNull @Unmodifiable Map<String, V> withTradeRoutes(
      @NotNull Map<String, V> others, @NotNull Function<TradeRouteRefusal, V> value) {
    return with(others, TradeRouteRefusal.values(), TradeRouteRefusal::name, value);
  }

  /**
   * Adds the area switches to values by code.
   *
   * @param others the other codes' values
   * @param value the value of an area switch
   * @param <V> the value's type
   * @return the values of every code
   * @throws IllegalStateException when an area switch's code is among the others
   */
  static <V> @NotNull @Unmodifiable Map<String, V> withAreaSwitches(
      @NotNull Map<String, V> others, @NotNull Function<AreaSwitch, V> value) {
    return with(others, AreaSwitch.values(), AreaSwitch::getCode, value);
  }

  /**
   * Tells whether a code belongs to the trade-route family.
   *
   * @param code the code
   * @return {@code true} for a code of {@link TradeRouteRefusal}
   */
  static boolean fromTradeRoutes(@NotNull String code) {
    return Arrays.stream(TradeRouteRefusal.values())
        .anyMatch(refusal -> refusal.name().equals(code));
  }

  /**
   * Adds one family to values by code.
   *
   * @param others the other codes' values
   * @param family the members of the family
   * @param code names a member's code
   * @param value names a member's value
   * @param <F> the family's type
   * @param <V> the value's type
   * @return the values of every code
   */
  private static <F, V> @NotNull @Unmodifiable Map<String, V> with(
      @NotNull Map<String, V> others,
      F @NotNull [] family,
      @NotNull Function<F, String> code,
      @NotNull Function<F, V> value) {
    return Stream.concat(
            others.entrySet().stream(),
            Arrays.stream(family).map(member -> Map.entry(code.apply(member), value.apply(member))))
        .collect(Collectors.toUnmodifiableMap(Map.Entry::getKey, Map.Entry::getValue));
  }
}
