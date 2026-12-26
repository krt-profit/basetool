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

import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/** What a stored ship's loadout says about its quantum drive. */
public sealed interface StoredShipDrive {

  /**
   * The loadout holds a drive that counts.
   *
   * @param gameItemId the drive's item
   * @param craftedDriveSpeed the cruise speed crafting gives it in m/s, or {@code null} for the
   *     item's own
   */
  record Fitted(@NotNull UUID gameItemId, @Nullable Double craftedDriveSpeed)
      implements StoredShipDrive {}

  /** The loadout holds a drive that is retired, gone or no longer fits (REQ-LOADOUT-016). */
  record Stale() implements StoredShipDrive {}

  /** The loadout leaves the drive slot empty. */
  record EmptySlot() implements StoredShipDrive {}
}
