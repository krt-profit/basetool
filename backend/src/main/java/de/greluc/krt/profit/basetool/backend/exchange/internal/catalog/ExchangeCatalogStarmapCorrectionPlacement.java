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
import de.greluc.krt.profit.basetool.backend.catalogue.api.CatalogueStarmapObjectFacts;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Places a correction of a P4K starmap object record in one variant of its row (REQ-CATX-015): a
 * column, a field of the storage registration or one coordinate of the position. Any other path,
 * the name and the {@code hideInStarmap} flag among them, is not placed.
 *
 * @param object the starmap object
 * @param publicOnly whether a column is delivered only when attested as unencrypted
 */
record ExchangeCatalogStarmapCorrectionPlacement(
    @NotNull CatalogueStarmapObjectFacts object, boolean publicOnly)
    implements ExchangeCatalogCorrections.Placement {

  /** The p4kx paths of the scalar columns, each with the row's pointer and the column it fills. */
  private static final Map<String, Column> COLUMNS =
      Map.of(
          "className",
          new Column("/className", CatalogueStarmapObjectFacts::className),
          "recordPath",
          new Column("/recordPath", CatalogueStarmapObjectFacts::recordPath),
          "type",
          new Column("/type", CatalogueStarmapObjectFacts::type),
          "system",
          new Column("/starSystem", CatalogueStarmapObjectFacts::starSystem),
          "parentGuid",
          new Column("/parentGuid", CatalogueStarmapObjectFacts::parentId),
          "storage.slots",
          new Column("/storageSlots", CatalogueStarmapObjectFacts::storageSlots),
          "storage.visibleToPlayer",
          new Column(
              "/storageVisibleToPlayer", CatalogueStarmapObjectFacts::storageVisibleToPlayer),
          "storage.lawful",
          new Column("/storageLawful", CatalogueStarmapObjectFacts::storageLawful),
          "storage.impoundLocation",
          new Column(
              "/storageImpoundLocation", CatalogueStarmapObjectFacts::storageImpoundLocation),
          "storageInventoryGuid",
          new Column("/storageInventoryGuid", CatalogueStarmapObjectFacts::storageInventoryId));

  /** The p4kx path of the position, a list of the x, y and z coordinates. */
  private static final String POSITION = "position";

  /** The coordinates of the position, by list index. */
  private static final List<Column> COORDINATES =
      List.of(
          new Column("/positionX", CatalogueStarmapObjectFacts::positionX),
          new Column("/positionY", CatalogueStarmapObjectFacts::positionY),
          new Column("/positionZ", CatalogueStarmapObjectFacts::positionZ));

  @Nullable
  @Override
  public String pointer(@NotNull CatalogueCorrection correction) {
    Column column = columnOf(correction);
    if (column == null) {
      return null;
    }
    return !publicOnly || column.value().apply(object).unencrypted() ? column.pointer() : null;
  }

  /**
   * Finds the column a correction addresses.
   *
   * @param correction the correction
   * @return the column, or {@code null} for a path the row does not carry
   */
  @Nullable
  private static Column columnOf(@NotNull CatalogueCorrection correction) {
    Integer index = correction.index();
    if (index == null) {
      return COLUMNS.get(correction.exportPath());
    }
    boolean coordinate =
        POSITION.equals(correction.exportPath()) && index >= 0 && index < COORDINATES.size();
    return coordinate ? COORDINATES.get(index) : null;
  }

  /**
   * A column a correction can address.
   *
   * @param pointer the JSON pointer of the column in the row
   * @param value reads the column's value with its origin
   */
  private record Column(
      @NotNull String pointer,
      @NotNull Function<CatalogueStarmapObjectFacts, CatalogueAttested<?>> value) {}
}
