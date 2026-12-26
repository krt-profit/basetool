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

import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * A UEX city or space station of the storage-place administration (REQ-P4K-086).
 *
 * @param kind {@code CITY} or {@code SPACE_STATION}
 * @param id the row
 * @param name its UEX name, or {@code null}
 * @param starSystem the UEX name of its star system, or {@code null}
 */
public record StarmapUexPlaceDto(
    @NotNull StarmapPlaceKind kind,
    @NotNull UUID id,
    @Nullable String name,
    @Nullable String starSystem) {

  /**
   * Names a UEX location row.
   *
   * @param row the row
   * @return its DTO
   */
  @NotNull
  static StarmapUexPlaceDto of(@NotNull StarmapPlaceRow row) {
    return new StarmapUexPlaceDto(row.kind(), row.id(), row.name(), row.starSystem());
  }
}
