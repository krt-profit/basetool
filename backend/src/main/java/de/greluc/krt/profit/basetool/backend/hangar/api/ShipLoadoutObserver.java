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

package de.greluc.krt.profit.basetool.backend.hangar.api;

import de.greluc.krt.profit.basetool.backend.platform.api.ObserverSpi;
import java.util.Collection;
import java.util.Map;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.Unmodifiable;
import tools.jackson.databind.JsonNode;

/**
 * Reacts to a change of a ship that concerns the loadouts kept for it, inside the transaction that
 * causes it (REQ-LOADOUT-019, REQ-LOADOUT-026); implemented by the module that owns them. Every
 * implementation joins the caller's transaction ({@code MANDATORY}).
 */
@ObserverSpi
public interface ShipLoadoutObserver {

  /**
   * Locks the active marks of several ships until the transaction ends, all in one order, before
   * the ships are changed or deleted one after the other.
   *
   * @param shipIds the ships, locked by the caller; never empty
   */
  void holdMarks(@NotNull Collection<UUID> shipIds);

  /**
   * A ship has another type. It is called once the change has reached the database.
   *
   * @param shipId the ship
   * @return the ship's loadouts and the active marks the change cleared
   */
  @NotNull
  ShipLoadoutCount typeChanged(@NotNull UUID shipId);

  /**
   * The type of the given ships became a concept ship. It is called while the ships are locked.
   *
   * @param shipIds the ships
   * @return the loadouts and the cleared active marks of every ship that has a loadout
   */
  @NotNull
  @Unmodifiable
  Map<UUID, ShipLoadoutCount> becameConceptShips(@NotNull Collection<UUID> shipIds);

  /**
   * The given ships are about to be deleted, and their loadouts with them.
   *
   * @param shipIds the ships
   * @return the loadouts and the active mark that go, of every ship that has a loadout
   */
  @NotNull
  @Unmodifiable
  Map<UUID, ShipLoadoutCount> shipsLeave(@NotNull Collection<UUID> shipIds);

  /**
   * Captures the loadouts of a ship a connected application deletes, for the undo of that deletion.
   * It leaves out what a restored ship does not get back.
   *
   * @param shipId the ship, before it is deleted
   * @return the loadouts in a form {@link #shipRestored(UUID, JsonNode)} reads, or {@code null} for
   *     a ship without any
   */
  @Nullable
  JsonNode capture(@NotNull UUID shipId);

  /**
   * The undo of a deletion added a ship in place of the deleted one.
   *
   * @param shipId the new ship
   * @param captured what {@link #capture(UUID)} returned for the deleted ship
   * @return what came back and what the catalogue no longer holds
   */
  @NotNull
  RestoredLoadouts shipRestored(@NotNull UUID shipId, @NotNull JsonNode captured);
}
