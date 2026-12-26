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

package de.greluc.krt.profit.basetool.backend.travel.api;

import java.util.Collection;
import java.util.Map;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;

/**
 * The SPI the module that holds the loadouts of stored ships implements (ADR-0481), so {@link
 * ShipDrives} can answer for a stored ship.
 */
public interface StoredShipDrives {

  /**
   * Reads what the active loadouts of some ships say about their quantum drive.
   *
   * @param shipIds the stored ships
   * @return the drive by ship; a ship that flies with its type's factory drive is absent
   */
  @NotNull
  Map<UUID, StoredShipDrive> activeDrivesOf(@NotNull Collection<UUID> shipIds);
}
