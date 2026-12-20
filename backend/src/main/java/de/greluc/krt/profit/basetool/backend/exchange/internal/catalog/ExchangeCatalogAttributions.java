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

package de.greluc.krt.profit.basetool.backend.exchange.internal.catalog;

import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeCatalogAttributionDto;
import java.util.List;
import lombok.AccessLevel;
import lombok.NoArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Unmodifiable;

/** The credit every catalogue entry point carries per variant (REQ-CATX-009). */
@NoArgsConstructor(access = AccessLevel.PRIVATE)
final class ExchangeCatalogAttributions {

  /** CIG's fan-content terms, both the page and the terms the game data is used under. */
  private static final String CIG_FANKIT_FAQ =
      "https://support.robertsspaceindustries.com/hc/en-us/articles/"
          + "360006895793-Star-Citizen-Fankit-and-Fandom-FAQ";

  /** The game data of the P4K. */
  private static final ExchangeCatalogAttributionDto P4K =
      new ExchangeCatalogAttributionDto(
          ExchangeCatalogDataSource.P4K.name(),
          "Star Citizen®, Cloud Imperium Games",
          CIG_FANKIT_FAQ,
          CIG_FANKIT_FAQ);

  /** The values of the Star Citizen Wiki. */
  private static final ExchangeCatalogAttributionDto SC_WIKI =
      new ExchangeCatalogAttributionDto(
          ExchangeCatalogDataSource.SC_WIKI.name(),
          "Star Citizen Wiki contributors (star-citizen.wiki)",
          "https://api.star-citizen.wiki",
          "CC-BY-NC-SA-4.0");

  /**
   * Returns the credit of a variant: the public variant carries only P4K values, the member variant
   * also those of the Star Citizen Wiki.
   *
   * @param variant the variant
   * @return the attribution entries
   */
  @NotNull
  @Unmodifiable
  static List<ExchangeCatalogAttributionDto> of(@NotNull ExchangeCatalogVariant variant) {
    return switch (variant) {
      case PUBLIC -> List.of(P4K);
      case MEMBER -> List.of(P4K, SC_WIKI);
    };
  }
}
