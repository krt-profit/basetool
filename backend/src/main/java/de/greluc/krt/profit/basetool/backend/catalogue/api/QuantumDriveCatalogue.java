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

/** Answers which ship types take a quantum drive and which items are one (REQ-TRADE-017). */
public interface QuantumDriveCatalogue {

  /**
   * Tells what is known of a ship type's quantum drive.
   *
   * @param shipType the ship type
   * @return the support its default port tree states, or UEX's flag when it has no tree
   */
  @NotNull
  QuantumDriveSupport supportOf(@NotNull ShipType shipType);

  /**
   * Whether an item is a quantum drive.
   *
   * @param gameItemId the item's id
   * @return {@code true} when the item exists and is one
   */
  boolean isQuantumDrive(@NotNull UUID gameItemId);

  /**
   * Reads every quantum drive of the catalogue.
   *
   * @return the drives, ordered by id
   */
  @NotNull
  List<QuantumDriveFacts> drives();
}
