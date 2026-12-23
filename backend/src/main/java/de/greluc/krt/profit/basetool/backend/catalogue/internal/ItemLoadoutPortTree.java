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

import de.greluc.krt.profit.basetool.backend.catalogue.api.ItemLoadoutPortDto;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;

/**
 * Builds the member view of an item's stored port tree (REQ-P4K-101) through {@link
 * LoadoutPortForest}: siblings in game order, without the ports that cannot be fitted.
 */
final class ItemLoadoutPortTree {

  private ItemLoadoutPortTree() {}

  /**
   * Builds the shown ports of one item's tree.
   *
   * @param ports the item's stored ports, in any order
   * @param occupantNames the names of the catalogue items the ports hold, by item id
   * @return the shown top-level ports with their shown nested ports
   */
  @NotNull
  static List<ItemLoadoutPortDto> of(
      @NotNull List<GameItemLoadoutPort> ports, @NotNull Map<UUID, String> occupantNames) {
    return LoadoutPortForest.view(
        LoadoutPortForest.ofItem(ports),
        port -> !port.hidden() && !port.types().isEmpty(),
        (port, _, nested) ->
            new ItemLoadoutPortDto(
                port.name(),
                port.displayName(),
                port.displayNameDe(),
                port.minSize(),
                port.maxSize(),
                port.types(),
                port.fixed(),
                LoadoutPortForest.occupant(port, occupantNames),
                nested));
  }
}
