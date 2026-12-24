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
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import org.jetbrains.annotations.Nullable;

/**
 * Write DTO that changes a loadout's name and Erkul link together (REQ-LOADOUT-012,
 * REQ-LOADOUT-015). Both texts are stripped; a blank link removes the stored one.
 *
 * @param name the name, 1 to 60 characters, unique per ship ignoring case
 * @param erkulUrl the link to a build on erkul.games, or {@code null} for none
 * @param labelVersion the counter of name and link the caller last saw; a stale one is a 409
 */
public record LoadoutLabelRequest(
    @NotBlank @Size(max = LoadoutLimits.MAX_NAME) String name,
    @Nullable @ErkulLink String erkulUrl,
    @NotNull @Min(0) Long labelVersion) {

  /** Strips and composes both texts. */
  public LoadoutLabelRequest {
    name = StringNormalization.stripAndCompose(name);
    erkulUrl = StringNormalization.stripAndCompose(erkulUrl);
  }
}
