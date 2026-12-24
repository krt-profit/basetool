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

package de.greluc.krt.profit.basetool.backend.catalogue.internal;

import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kText;
import de.greluc.krt.profit.basetool.backend.kernel.StringNormalization;
import java.util.Map;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/** Reads the descriptions of a Wiki record, which the Wiki takes from the game files. */
final class ScWikiDescriptions {

  private static final String ENGLISH = "en_EN";

  private static final String GERMAN = "de_DE";

  /** Non-instantiable holder of static helpers. */
  private ScWikiDescriptions() {}

  /**
   * Reads the English description.
   *
   * @param byLocale the record's texts by locale, or {@code null}
   * @return the text, or {@code null} when it is missing, blank or a marker of the game files
   *     (REQ-P4K-121)
   */
  @Nullable
  static String english(@Nullable Map<String, String> byLocale) {
    return text(byLocale, ENGLISH);
  }

  /**
   * Reads the German description.
   *
   * @param byLocale the record's texts by locale, or {@code null}
   * @return the text, or {@code null} when it is missing, blank or a marker of the game files
   *     (REQ-P4K-121)
   */
  @Nullable
  static String german(@Nullable Map<String, String> byLocale) {
    return text(byLocale, GERMAN);
  }

  @Nullable
  private static String text(@Nullable Map<String, String> byLocale, @NotNull String locale) {
    return byLocale == null
        ? null
        : StringNormalization.blankToNull(P4kText.display(byLocale.get(locale)));
  }
}
