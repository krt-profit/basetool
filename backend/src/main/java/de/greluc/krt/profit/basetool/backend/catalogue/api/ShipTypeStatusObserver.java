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
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Unmodifiable;

/**
 * Reacts to the ship types whose status one catalogue trigger changed, inside the trigger's
 * transaction (REQ-P4K-081): concept marks set or lifted. Each trigger calls every observer once
 * with all of its changes, so an observer tells a member once per trigger however many of their
 * types it changed. Implemented by the modules that hold ship types; every implementation joins the
 * caller's transaction ({@code MANDATORY}).
 */
@ObserverSpi
public interface ShipTypeStatusObserver {

  /**
   * The status of the given ship types changed in one trigger.
   *
   * @param changes the changed types, each at most once, in the trigger's order
   * @return what the changes did to each type's hangar ships, which the type's {@code
   *     CATALOGUE_SHIP_TYPE_CONCEPT_MARK_CHANGED} counts; a type this observer changed no ship of
   *     is absent
   */
  @NotNull
  @Unmodifiable
  Map<UUID, ConceptMarkShipCounts> typeStatusesChanged(
      @NotNull @Unmodifiable List<ShipTypeStatusChange> changes);
}
