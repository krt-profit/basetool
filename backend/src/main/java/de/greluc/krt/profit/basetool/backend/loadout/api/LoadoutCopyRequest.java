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

package de.greluc.krt.profit.basetool.backend.loadout.api;

import de.greluc.krt.profit.basetool.backend.kernel.StringNormalization;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * Write DTO that names the copy of a loadout; everything else comes from the copied one.
 *
 * @param name the copy's name, 1 to 60 characters, unique per ship ignoring case; stripped
 */
public record LoadoutCopyRequest(@NotBlank @Size(max = LoadoutLimits.MAX_NAME) String name) {

  /** Strips and composes the name. */
  public LoadoutCopyRequest {
    name = StringNormalization.stripAndCompose(name);
  }
}
