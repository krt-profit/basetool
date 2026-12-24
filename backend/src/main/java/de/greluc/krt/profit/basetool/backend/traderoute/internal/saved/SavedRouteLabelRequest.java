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

package de.greluc.krt.profit.basetool.backend.traderoute.internal.saved;

import de.greluc.krt.profit.basetool.backend.traderoute.internal.RouteLabel;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import org.jetbrains.annotations.Nullable;

/**
 * Replaces the name and the note of a saved route.
 *
 * @param name the new name
 * @param note the new note
 * @param labelVersion the counter of both the caller last saw; a stale one is a 409
 */
public record SavedRouteLabelRequest(
    @NotBlank @Size(max = RouteLabel.MAX_NAME) String name,
    @Nullable @Size(max = RouteLabel.MAX_NOTE) String note,
    @NotNull @Min(0) Long labelVersion) {

  /** Strips both texts. */
  public SavedRouteLabelRequest {
    name = RouteLabel.name(name);
    note = RouteLabel.note(note);
  }
}
