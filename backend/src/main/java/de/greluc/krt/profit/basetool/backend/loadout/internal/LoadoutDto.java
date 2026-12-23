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

package de.greluc.krt.profit.basetool.backend.loadout.internal;

import java.time.Instant;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * A loadout as its owner lists it (REQ-LOADOUT-001).
 *
 * @param id the loadout's id
 * @param name the name
 * @param erkulUrl the link to a build on erkul.games, or {@code null}
 * @param labelVersion the counter of name and link, echoed by {@link LoadoutLabelRequest}
 * @param createdAt when the loadout was created or copied
 */
public record LoadoutDto(
    @NotNull UUID id,
    @NotNull String name,
    @Nullable String erkulUrl,
    long labelVersion,
    @NotNull Instant createdAt) {

  /**
   * Maps a stored loadout.
   *
   * @param loadout the stored, flushed loadout
   * @return the DTO
   */
  static @NotNull LoadoutDto of(@NotNull Loadout loadout) {
    return new LoadoutDto(
        loadout.getId(),
        loadout.getName(),
        loadout.getErkulUrl(),
        loadout.getLabelVersion(),
        loadout.getCreatedAt());
  }
}
