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

package de.greluc.krt.profit.basetool.frontend.starmap.model;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Unmodifiable;

/**
 * One star system as the starmap page loads it (REQ-MAP-013).
 *
 * @param id the star system
 * @param checksum the checksum of its objects
 * @param objects its map objects
 * @param tones the planet tone of each planet and moon by its id: the {@code <p>} of the token
 *     {@code --krt-planet-<p>} (REQ-MAP-029)
 */
public record StarmapSystemView(
    @NotNull UUID id,
    @NotNull String checksum,
    @NotNull @Unmodifiable List<StarmapObjectDto> objects,
    @NotNull @Unmodifiable Map<UUID, String> tones) {

  /** Copies the objects and the tones. */
  public StarmapSystemView {
    objects = List.copyOf(objects);
    tones = Map.copyOf(tones);
  }
}
