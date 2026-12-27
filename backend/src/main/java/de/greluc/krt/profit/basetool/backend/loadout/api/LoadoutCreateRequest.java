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
import org.jetbrains.annotations.Nullable;

/**
 * Write DTO of a new, empty loadout (REQ-LOADOUT-001, REQ-LOADOUT-012). Both texts are stripped; a
 * blank link is none.
 *
 * @param name the name, 1 to 60 characters, unique per ship ignoring case
 * @param erkulUrl the link to a build on erkul.games, or {@code null}
 */
public record LoadoutCreateRequest(
    @NotBlank @Size(max = LoadoutLimits.MAX_NAME) String name,
    @Nullable @ErkulLink String erkulUrl) {

  /** Strips and composes both texts. */
  public LoadoutCreateRequest {
    name = StringNormalization.stripAndCompose(name);
    erkulUrl = StringNormalization.stripAndCompose(erkulUrl);
  }
}
