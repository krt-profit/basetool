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

/**
 * Reacts to ship types gaining or losing the concept-ship mark, inside the transaction of the
 * catalogue trigger that moves it (REQ-P4K-081); implemented by the hangar module, whose ships and
 * their mission units follow the mark. Every implementation joins the caller's transaction ({@code
 * MANDATORY}).
 */
@ObserverSpi
public interface ConceptMarkObserver {

  /**
   * The concept marks of the given ship types moved in one catalogue trigger, so whatever follows a
   * member's hangar is told once for all of them.
   *
   * @param changes the ship types whose mark moved, each with its new verdict
   * @return what the move did to each type's ships, keyed by ship type; a type that is absent
   *     changed no ship
   */
  @NotNull
  Map<UUID, ConceptMarkShipCounts> conceptMarksChanged(@NotNull List<ConceptMarkChange> changes);
}
