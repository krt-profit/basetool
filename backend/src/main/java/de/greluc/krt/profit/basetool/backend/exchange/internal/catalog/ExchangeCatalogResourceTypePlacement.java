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

import de.greluc.krt.profit.basetool.backend.catalogue.api.CatalogueCorrection;
import de.greluc.krt.profit.basetool.backend.catalogue.api.CatalogueResourceTypeFacts;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.Unmodifiable;

/**
 * Places a correction of a P4K resource type record in the commodity row that delivers the type
 * (REQ-CATX-015): its cargo box check at its field, a container's slot or entity class at the row's
 * entry for that container.
 *
 * @param type the resource type
 * @param delivered the container indices the row delivers, in row order
 * @param publicOnly whether the cargo box check is delivered only when attested as unencrypted
 */
record ExchangeCatalogResourceTypePlacement(
    @NotNull CatalogueResourceTypeFacts type,
    @NotNull @Unmodifiable List<Integer> delivered,
    boolean publicOnly)
    implements ExchangeCatalogCorrections.Placement {

  /** A container's field: group 1 the container index, group 2 the field. */
  private static final Pattern CONTAINER =
      Pattern.compile("cargoContainers\\[(\\d{1,9})]\\.(slot|entityClassGuid)");

  /** The p4kx path of the cargo box check. */
  private static final String VALIDATE = "validateDefaultCargoBox";

  /** The JSON Pointer of the resource type in a commodity row. */
  private static final String TYPE = "/resourceType";

  /**
   * Copies the delivered container indices.
   *
   * @param type the resource type
   * @param delivered the delivered container indices
   * @param publicOnly whether the row is of the public variant
   */
  ExchangeCatalogResourceTypePlacement {
    delivered = List.copyOf(delivered);
  }

  @Nullable
  @Override
  public String pointer(@NotNull CatalogueCorrection correction) {
    if (correction.index() != null) {
      return null;
    }
    String path = correction.placementPath();
    if (VALIDATE.equals(path)) {
      return !publicOnly || type.validateDefaultCargoBox().unencrypted()
          ? TYPE + "/validateDefaultCargoBox"
          : null;
    }
    Matcher container = CONTAINER.matcher(path);
    if (!container.matches()) {
      return null;
    }
    int position = delivered.indexOf(Integer.parseInt(container.group(1)));
    return position < 0 ? null : TYPE + "/cargoContainers/" + position + "/" + container.group(2);
  }
}
