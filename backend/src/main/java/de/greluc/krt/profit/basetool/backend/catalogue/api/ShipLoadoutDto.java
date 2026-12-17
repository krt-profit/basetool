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
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Unmodifiable;

/**
 * A ship type's default loadout from the game files, as the ports a member can fit (REQ-P4K-103).
 *
 * @param shipTypeId the ship type
 * @param ports the top-level ports in game order, empty when the import stored no tree
 */
public record ShipLoadoutDto(
    @NotNull UUID shipTypeId, @NotNull @Unmodifiable List<ShipLoadoutPortDto> ports) {

  /**
   * Copies the ports.
   *
   * @param shipTypeId the ship type
   * @param ports the top-level ports
   */
  public ShipLoadoutDto {
    ports = List.copyOf(ports);
  }
}
