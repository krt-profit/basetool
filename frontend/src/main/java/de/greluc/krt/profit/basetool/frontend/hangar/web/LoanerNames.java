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

package de.greluc.krt.profit.basetool.frontend.hangar.web;

import de.greluc.krt.profit.basetool.frontend.catalogue.model.ShipTypeNameDto;
import java.util.List;
import java.util.Locale;
import java.util.stream.Collectors;
import org.jetbrains.annotations.Contract;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.springframework.stereotype.Component;

/**
 * Template bean ({@code @loanerNames}) that writes the ship types of a loaner relation as the
 * hangar pages name them (REQ-HANGAR-042): the tag „Loaner für …" with its first names and the
 * count of the rest, the full list of its tooltip and the dialog, and the line „→ Loaner: …" of a
 * granting ship and the type picker's concept hint.
 */
@Component("loanerNames")
public class LoanerNames {

  /** How many granting types the tag „Loaner für …" names before it counts the rest. */
  static final int TAG_NAMES = 2;

  /** Separates the names of a list a sentence carries. */
  private static final String LIST_SEPARATOR = ", ";

  /** Separates the loaners of the line „→ Loaner: …" and of the concept hint. */
  private static final String LINE_SEPARATOR = " · ";

  /**
   * Names the types the tag shows: the first {@value #TAG_NAMES}, the others counted by {@link
   * #rest(List)}.
   *
   * @param types the types in name order, or {@code null} for none
   * @param locale the page locale
   * @return the shown names, comma-separated, empty without types
   */
  public @NotNull String shown(@Nullable List<ShipTypeNameDto> types, @Nullable Locale locale) {
    return types == null
        ? ""
        : join(types.stream().limit(TAG_NAMES).toList(), locale, LIST_SEPARATOR);
  }

  /**
   * Counts the types the tag leaves to its tooltip.
   *
   * @param types the types, or {@code null} for none
   * @return the number beyond the first {@value #TAG_NAMES}, zero when the tag names them all
   */
  public int rest(@Nullable List<ShipTypeNameDto> types) {
    return types == null ? 0 : Math.max(0, types.size() - TAG_NAMES);
  }

  /**
   * Names every type, for the tooltip of the tag and the loaner dialog.
   *
   * @param types the types in name order, or {@code null} for none
   * @param locale the page locale
   * @return the names, comma-separated, empty without types
   */
  public @NotNull String all(@Nullable List<ShipTypeNameDto> types, @Nullable Locale locale) {
    return types == null ? "" : join(types, locale, LIST_SEPARATOR);
  }

  /**
   * Names the loaners of a granting type as one line.
   *
   * @param types the loaner types in name order, or {@code null} for none
   * @param locale the page locale
   * @return the names separated by a middle dot, or {@code null} when there is none
   */
  @Contract("null, _ -> null")
  public @Nullable String line(@Nullable List<ShipTypeNameDto> types, @Nullable Locale locale) {
    return types == null || types.isEmpty() ? null : join(types, locale, LINE_SEPARATOR);
  }

  /**
   * Joins the localized names of ship types.
   *
   * @param types the types
   * @param locale the page locale
   * @param separator what stands between two names
   * @return the joined names
   */
  private static @NotNull String join(
      @NotNull List<ShipTypeNameDto> types, @Nullable Locale locale, @NotNull String separator) {
    return types.stream()
        .map(type -> type.displayName(locale))
        .collect(Collectors.joining(separator));
  }
}
