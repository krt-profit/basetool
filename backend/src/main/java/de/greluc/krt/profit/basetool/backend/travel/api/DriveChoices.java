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

import java.util.List;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.Unmodifiable;

/**
 * The quantum drives a member can choose for a ship type (REQ-TRADE-019).
 *
 * @param fitKnown whether the type's drive port is known; without it every drive is offered
 *     unchecked
 * @param factoryDriveId the type's factory drive, or {@code null} when the catalogue names none
 * @param driveIds the items of the drives, the factory drive among them while it can be chosen
 */
public record DriveChoices(
    boolean fitKnown, @Nullable UUID factoryDriveId, @NotNull @Unmodifiable List<UUID> driveIds) {

  /** Copies the list. */
  public DriveChoices {
    driveIds = List.copyOf(driveIds);
  }
}
