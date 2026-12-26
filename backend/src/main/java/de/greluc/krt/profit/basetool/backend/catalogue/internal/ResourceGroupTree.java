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

import de.greluc.krt.profit.basetool.backend.catalogue.api.MaterialCategory;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.Unmodifiable;

/** The path of a commodity through the resource groups (REQ-P4K-025). */
final class ResourceGroupTree {

  /** Non-instantiable holder of static helpers. */
  private ResourceGroupTree() {}

  /**
   * Walks from a resource group to its root.
   *
   * @param groupId the group's id, or {@code null}
   * @param groups every resource group by id
   * @return the group, then each parent up to the root; empty without a known group
   */
  @NotNull
  @Unmodifiable
  static List<MaterialCategory> pathOf(
      @Nullable UUID groupId, @NotNull Map<UUID, MaterialCategory> groups) {
    return AncestorChain.of(groupId, id -> parentId(groups.get(id))).stream()
        .map(groups::get)
        .filter(Objects::nonNull)
        .toList();
  }

  @Nullable
  private static UUID parentId(@Nullable MaterialCategory group) {
    return group == null || group.getParent() == null ? null : group.getParent().getId();
  }
}
