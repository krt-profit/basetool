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

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;

import de.greluc.krt.profit.basetool.backend.exchange.internal.catalog.ExchangeCatalogBlueprintRows;
import de.greluc.krt.profit.basetool.backend.exchange.internal.catalog.ExchangeCatalogItemRows;
import de.greluc.krt.profit.basetool.backend.exchange.internal.catalog.ExchangeCatalogRowSource;
import de.greluc.krt.profit.basetool.backend.exchange.internal.catalog.ExchangeCatalogVariant;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeCatalogBlueprintDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeCatalogItemDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeCatalogRow;
import java.util.UUID;
import java.util.function.Function;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/** Selects the unique member row for an imported catalogue record. */
final class P4kTestMemberRows {

  private P4kTestMemberRows() {}

  /** Finds the item delivered for the exported item GUID. */
  @NotNull
  static ExchangeCatalogItemDto item(@NotNull ExchangeCatalogItemRows source, @NotNull UUID guid) {
    return member(source, ExchangeCatalogItemDto.class, ExchangeCatalogItemDto::guid, guid);
  }

  /** Finds the blueprint delivered for the exported recipe GUID. */
  @NotNull
  static ExchangeCatalogBlueprintDto blueprint(
      @NotNull ExchangeCatalogBlueprintRows source, @NotNull UUID guid) {
    return member(
        source, ExchangeCatalogBlueprintDto.class, ExchangeCatalogBlueprintDto::guid, guid);
  }

  @NotNull
  private static <T extends ExchangeCatalogRow> T member(
      @NotNull ExchangeCatalogRowSource source,
      @NotNull Class<T> type,
      @NotNull Function<T, @Nullable UUID> guidOf,
      @NotNull UUID guid) {
    var matches =
        source.rows(ExchangeCatalogVariant.MEMBER).stream()
            .map(row -> assertInstanceOf(type, row))
            .filter(row -> guid.equals(guidOf.apply(row)))
            .toList();
    assertThat(matches).as("member row for %s", guid).hasSize(1);
    return matches.getFirst();
  }
}
