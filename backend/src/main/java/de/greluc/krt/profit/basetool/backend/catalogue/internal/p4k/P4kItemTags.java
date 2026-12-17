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

package de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k;

import de.greluc.krt.profit.basetool.backend.catalogue.api.P4kValueOrigin;
import java.util.List;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Unmodifiable;

/**
 * The tags of an item's attachment (REQ-P4K-102): the tags it carries, which hold a port's required
 * tags, and the tags it requires, which a port's tags must hold.
 *
 * @param tags the tags the item carries, as the catalogue spells them, in catalogue order
 * @param requiredTags the tags the item requires, as the catalogue spells them, in catalogue order
 * @param origin the stricter origin of the two values (REQ-P4K-085)
 */
public record P4kItemTags(
    @NotNull @Unmodifiable List<String> tags,
    @NotNull @Unmodifiable List<String> requiredTags,
    @NotNull P4kValueOrigin origin) {

  /**
   * Copies the tag lists.
   *
   * @param tags the tags the item carries
   * @param requiredTags the tags the item requires
   * @param origin the stricter origin of the two values
   */
  public P4kItemTags {
    tags = List.copyOf(tags);
    requiredTags = List.copyOf(requiredTags);
  }
}
