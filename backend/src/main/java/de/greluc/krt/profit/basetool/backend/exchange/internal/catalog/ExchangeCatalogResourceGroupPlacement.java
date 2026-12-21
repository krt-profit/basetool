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
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Places a correction of a P4K resource group record in a commodity row that delivers the group at
 * one position of its group path (REQ-CATX-015): the group's record name at that entry, its parent
 * at the next entry.
 *
 * @param position the group's index in the delivered path
 * @param classNameDelivered whether the row delivers the group's record name
 * @param groupsDelivered how many resource groups the row delivers
 */
record ExchangeCatalogResourceGroupPlacement(
    int position, boolean classNameDelivered, int groupsDelivered)
    implements ExchangeCatalogCorrections.Placement {

  /** The p4kx path of a group's record name. */
  private static final String CLASS_NAME = "className";

  /** The p4kx path of a group's parent. */
  private static final String PARENT = "parentGuid";

  @Nullable
  @Override
  public String pointer(@NotNull CatalogueCorrection correction) {
    if (correction.index() != null) {
      return null;
    }
    String path = correction.exportPath();
    if (CLASS_NAME.equals(path) && classNameDelivered) {
      return "/resourceGroups/" + position + "/className";
    }
    if (PARENT.equals(path) && position + 1 < groupsDelivered) {
      return "/resourceGroups/" + (position + 1);
    }
    return null;
  }
}
