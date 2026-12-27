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
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * The parent links of the resource groups as the run leaves them: an APPLY writes a link onto its
 * group, a preview keeps it here, so both judge the next link by the same tree (REQ-P4K-025).
 */
@RequiredArgsConstructor
final class P4kResourceGroupParents {

  /** The run. */
  @NotNull private final P4kImportContext context;

  /** The most links to follow, the number of groups of the run. */
  private final int maxDepth;

  /** The links a preview keeps, empty for a group it leaves without a parent. */
  private final Map<MaterialCategory, Optional<MaterialCategory>> previewed = new HashMap<>();

  /**
   * Returns the parent a group has within the run.
   *
   * @param group the group
   * @return the parent, or {@code null} for a top-level group
   */
  @Nullable
  MaterialCategory of(@NotNull MaterialCategory group) {
    return previewed.getOrDefault(group, Optional.ofNullable(group.getParent())).orElse(null);
  }

  /**
   * Links a group to a parent.
   *
   * @param group the group
   * @param parent the parent, or {@code null} for none
   */
  void link(@NotNull MaterialCategory group, @Nullable MaterialCategory parent) {
    if (context.isApply()) {
      group.setParent(parent);
    } else {
      previewed.put(group, Optional.ofNullable(parent));
    }
  }

  /**
   * Whether a group is the candidate itself or one of the candidate's ancestors.
   *
   * @param group the group
   * @param candidate the would-be parent
   * @return {@code true} when linking would form a cycle
   */
  boolean isAncestorOrSelf(@NotNull MaterialCategory group, @NotNull MaterialCategory candidate) {
    MaterialCategory step = candidate;
    for (int depth = 0; step != null && depth <= maxDepth; depth++) {
      if (group.equals(step)) {
        return true;
      }
      step = of(step);
    }
    return false;
  }
}
