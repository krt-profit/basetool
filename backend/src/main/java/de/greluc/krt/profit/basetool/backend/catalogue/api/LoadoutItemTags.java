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

package de.greluc.krt.profit.basetool.backend.catalogue.api;

import java.util.List;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Unmodifiable;

/**
 * The tags of a catalogue item as the catalogue spells them (REQ-P4K-102).
 *
 * @param tags the tags it carries, which hold a port's required tags
 * @param requiredTags the tags it requires, which a port's tags must hold
 */
public record LoadoutItemTags(
    @NotNull @Unmodifiable List<String> tags, @NotNull @Unmodifiable List<String> requiredTags) {

  /**
   * Copies the tags.
   *
   * @param tags the tags it carries
   * @param requiredTags the tags it requires
   */
  public LoadoutItemTags {
    tags = List.copyOf(tags);
    requiredTags = List.copyOf(requiredTags);
  }
}
