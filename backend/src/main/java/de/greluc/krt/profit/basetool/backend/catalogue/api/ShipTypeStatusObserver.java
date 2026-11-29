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

import de.greluc.krt.profit.basetool.backend.platform.api.ObserverSpi;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;

/**
 * Reacts to a ship type's status changing, inside the transaction of the catalogue trigger that
 * changes it (REQ-P4K-081): a concept mark set or lifted. Implemented by the modules that hold ship
 * types; every implementation joins the caller's transaction ({@code MANDATORY}).
 */
@ObserverSpi
public interface ShipTypeStatusObserver {

  /**
   * A ship type's status changed.
   *
   * @param shipTypeId the ship type
   * @param from its status before the change
   * @param to its status after the change, never equal to {@code from}
   * @return what the change did to the type's hangar ships, which the type's {@code
   *     CATALOGUE_SHIP_TYPE_CONCEPT_MARK_CHANGED} counts; {@link ConceptMarkShipCounts#NONE} when
   *     this observer changed no ship
   */
  @NotNull
  ConceptMarkShipCounts typeStatusChanged(
      @NotNull UUID shipTypeId, @NotNull ShipTypeStatus from, @NotNull ShipTypeStatus to);
}
