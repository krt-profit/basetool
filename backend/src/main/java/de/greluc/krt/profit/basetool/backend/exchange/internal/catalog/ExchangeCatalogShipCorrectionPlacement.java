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

import de.greluc.krt.profit.basetool.backend.catalogue.api.CatalogueAttested;
import de.greluc.krt.profit.basetool.backend.catalogue.api.CatalogueCorrection;
import de.greluc.krt.profit.basetool.backend.catalogue.api.CatalogueShipFacts;
import java.util.Map;
import java.util.function.Function;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Places a correction of a P4K ship record in one variant of its row (REQ-CATX-015): a column, or
 * an entry of a list column, which marks the whole list. Any other path, a game text among them, is
 * not placed.
 *
 * @param ship the ship type
 * @param publicOnly whether a column is delivered only when attested as unencrypted
 */
record ExchangeCatalogShipCorrectionPlacement(@NotNull CatalogueShipFacts ship, boolean publicOnly)
    implements ExchangeCatalogCorrections.Placement {

  /** The p4kx paths of the scalar columns, each with the row's pointer and the column it fills. */
  private static final Map<String, Column> COLUMNS =
      Map.ofEntries(
          Map.entry("className", new Column("/className", CatalogueShipFacts::className)),
          Map.entry(
              "manufacturerGuid",
              new Column("/manufacturerGuid", CatalogueShipFacts::manufacturerId)),
          Map.entry("vehicleKind", new Column("/vehicleKind", CatalogueShipFacts::vehicleKind)),
          Map.entry(
              "variantOf", new Column("/variantOfGuid", CatalogueShipFacts::variantOfP4kUuid)),
          Map.entry("size", new Column("/size", CatalogueShipFacts::size)),
          Map.entry("crewSize", new Column("/crewSize", CatalogueShipFacts::crewSize)),
          Map.entry("mass", new Column("/mass", CatalogueShipFacts::mass)),
          Map.entry("hullHealth", new Column("/hullHealth", CatalogueShipFacts::hullHealth)),
          Map.entry("cargoScu", new Column("/cargoScu", CatalogueShipFacts::cargoScu)),
          Map.entry(
              "cargo.installedScu", new Column("/installedScu", CatalogueShipFacts::installedScu)),
          Map.entry(
              "cargo.craftingScu", new Column("/craftingScu", CatalogueShipFacts::craftingScu)),
          Map.entry("cargo.miningScu", new Column("/miningScu", CatalogueShipFacts::miningScu)));

  /** The p4kx paths of the list columns, each corrected one entry at a time. */
  private static final Map<String, Column> LISTS =
      Map.of(
          "itemPortTags",
          new Column("/itemPortTags", CatalogueShipFacts::itemPortTags),
          "requiredItemTags",
          new Column("/requiredItemTags", CatalogueShipFacts::requiredItemTags),
          "cargoContainerScu",
          new Column("/cargoContainerScu", CatalogueShipFacts::cargoContainerScu));

  @Nullable
  @Override
  public String pointer(@NotNull CatalogueCorrection correction) {
    Column column = (correction.index() == null ? COLUMNS : LISTS).get(correction.exportPath());
    if (column == null) {
      return null;
    }
    return !publicOnly || column.value().apply(ship).unencrypted() ? column.pointer() : null;
  }

  /**
   * A column a correction can address.
   *
   * @param pointer the JSON pointer of the column in the row
   * @param value reads the column's value with its origin
   */
  private record Column(
      @NotNull String pointer, @NotNull Function<CatalogueShipFacts, CatalogueAttested<?>> value) {}
}
