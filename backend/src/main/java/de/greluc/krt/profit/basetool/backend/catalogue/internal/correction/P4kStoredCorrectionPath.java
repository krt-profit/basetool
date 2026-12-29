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

package de.greluc.krt.profit.basetool.backend.catalogue.internal.correction;

import de.greluc.krt.profit.basetool.backend.catalogue.api.CatalogueCorrection;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.correction.P4kCorrectionPath.At;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.correction.P4kCorrectionPath.Segment;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.correction.P4kCorrectionPath.Selector;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.correction.P4kCorrectionPath.Where;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kGuids;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kItemDto;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kItemPort;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kResourceTypeCargoContainer;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kResourceTypeDto;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/** Maps a corrected list position to the stored position or key (REQ-CATX-015). */
final class P4kStoredCorrectionPath {
  private static final int ITEM_LIST_DEPTH = 1;
  private static final String PORTS = "ports.ports";
  private static final String MOUNTS = "defaultMounts.vehicles";
  private static final String CONTAINERS = "cargoContainers";

  private P4kStoredCorrectionPath() {}

  /**
   * Locates a field by port key, vehicle GUID or position among containers with a slot.
   *
   * @param record the record after the overlay
   * @param path the resolved path after list removals
   * @return the stored path, or {@code null} if the entry has no stored row
   */
  static @Nullable String of(@NotNull Record record, @NotNull P4kCorrectionPath path) {
    List<Segment> steps = path.segments();
    if (record instanceof P4kItemDto item
        && steps.size() > ITEM_LIST_DEPTH + 1
        && steps.get(ITEM_LIST_DEPTH).selector() instanceof At entry) {
      String list = path.place(ITEM_LIST_DEPTH + 1);
      if (PORTS.equals(list) && item.ports() != null) {
        P4kItemPort port = item.ports().ports().get(entry.index());
        String key = CatalogueCorrection.portKey(port.container(), port.ordinal());
        return select(path, ITEM_LIST_DEPTH, new Where("port", key));
      }
      if (MOUNTS.equals(list) && item.defaultMounts() != null) {
        UUID vehicle =
            P4kGuids.parse(item.defaultMounts().vehicles().get(entry.index()).vehicleGuid());
        return vehicle == null
            ? null
            : select(path, ITEM_LIST_DEPTH, new Where("vehicleGuid", vehicle.toString()));
      }
    }
    Segment first = steps.getFirst();
    if (record instanceof P4kResourceTypeDto type
        && CONTAINERS.equals(first.component())
        && first.selector() instanceof At container) {
      return containerPath(path, type.cargoContainers().value(), container.index());
    }
    return path.text();
  }

  private static @Nullable String containerPath(
      @NotNull P4kCorrectionPath path,
      @Nullable List<P4kResourceTypeCargoContainer> containers,
      int selected) {
    if (containers == null || containers.get(selected).slot().value() == null) {
      return null;
    }
    int index = 0;
    for (int i = 0; i < selected; i++) {
      if (containers.get(i).slot().value() != null) {
        index++;
      }
    }
    return select(path, 0, new At(index));
  }

  private static @NotNull String select(
      @NotNull P4kCorrectionPath path, int depth, @NotNull Selector selector) {
    List<Segment> steps = new ArrayList<>(path.segments());
    steps.set(depth, new Segment(steps.get(depth).component(), selector));
    return new P4kCorrectionPath(steps).text();
  }
}
