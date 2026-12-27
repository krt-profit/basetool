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

import java.util.Optional;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;

/** Follows the ids that starmap objects gave up (REQ-P4K-115, REQ-P4K-116). */
public interface MapRedirectReader {

  /**
   * Finds the starmap object a former id leads to.
   *
   * @param formerId an id that no object has any more
   * @return the id of the object, or empty for an id that never was one
   */
  @NotNull
  Optional<UUID> redirectOf(@NotNull UUID formerId);
}
