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

package de.greluc.krt.profit.basetool.backend.exchange.internal;

import de.greluc.krt.profit.basetool.backend.exchange.internal.ExchangeClientWork.OthersWork;
import de.greluc.krt.profit.basetool.backend.hangar.api.RestoredLoadouts;
import de.greluc.krt.profit.basetool.backend.loadout.api.StoredLoadout;
import de.greluc.krt.profit.basetool.backend.loadout.api.StoredShipLoadouts;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.function.Supplier;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * The ships of one undo: which loadouts they held when it locked them, and what it did with the
 * ships since (REQ-LXCH-008).
 */
@RequiredArgsConstructor
final class ExchangeUndoShips {

  private final Map<UUID, StoredShipLoadouts> stored;
  private final Supplier<OthersWork> othersWork;
  private final Map<UUID, Outcome> outcomes = new HashMap<>();

  /**
   * Builds the ships of an undo that locked none.
   *
   * @return the ships
   */
  static @NotNull ExchangeUndoShips none() {
    return new ExchangeUndoShips(Map.of(), () -> OthersWork.NONE);
  }

  /**
   * Reads the loadouts a ship held when the undo locked it.
   *
   * @param shipId the ship
   * @return its loadouts, or {@code null} when the member did not have the ship
   */
  @Nullable
  StoredShipLoadouts storedOn(@NotNull UUID shipId) {
    return stored.get(shipId);
  }

  /**
   * Tells which loadout was active when the undo locked the ship.
   *
   * @param shipId the ship
   * @return the loadout, or {@code null} for none
   */
  @Nullable
  UUID activeOn(@NotNull UUID shipId) {
    StoredShipLoadouts loadouts = stored.get(shipId);
    return loadouts == null ? null : loadouts.activeLoadoutId();
  }

  /**
   * Tells the counter of the active mark when the undo locked the ship.
   *
   * @param shipId a ship the member had
   * @return the counter
   */
  long activeVersionOf(@NotNull UUID shipId) {
    return Objects.requireNonNull(stored.get(shipId)).activeVersion();
  }

  /**
   * Tells whether a ship holds a loadout or note that is not the client's own.
   *
   * @param shipId the ship
   * @return whether it does
   */
  boolean holdOthersWork(@NotNull UUID shipId) {
    StoredShipLoadouts loadouts = stored.get(shipId);
    return loadouts != null
        && loadouts.loadouts().stream()
            .map(StoredLoadout::id)
            .anyMatch(othersWork.get().loadouts()::contains);
  }

  /**
   * Tells whether a loadout has a note that is not the client's own, is shared by somebody else or
   * chosen for an unfinished mission.
   *
   * @param loadoutId the loadout
   * @return whether it does
   */
  boolean isUsedByOthers(@NotNull UUID loadoutId) {
    return othersWork.get().kept().contains(loadoutId);
  }

  /**
   * Notes what the undo did with a ship.
   *
   * @param shipId the ship's id before the undo
   * @param outcome what it did
   */
  void note(@NotNull UUID shipId, @NotNull Outcome outcome) {
    outcomes.put(shipId, outcome);
  }

  /**
   * Tells what the undo did with a ship.
   *
   * @param shipId the ship's id before the undo
   * @return what it did, or {@code null} when it left the ship alone
   */
  @Nullable
  Outcome outcomeOf(@NotNull UUID shipId) {
    return outcomes.get(shipId);
  }

  /**
   * Lists the deleted ships the undo stored again.
   *
   * @return the ships
   */
  @NotNull
  List<Recreated> recreated() {
    return outcomes.values().stream()
        .filter(Recreated.class::isInstance)
        .map(Recreated.class::cast)
        .toList();
  }

  /** What an undo did with a ship it did not leave alone. */
  sealed interface Outcome {}

  /** A ship the client created is not there any more. */
  record Withdrawn() implements Outcome {}

  /** A ship that was still there is as it was before the client's writes. */
  record SetBack() implements Outcome {}

  /**
   * A ship the client deleted is stored again.
   *
   * @param id its id now
   * @param loadouts what came back with it
   * @param identified whether {@code loadouts} knows the former id of all of them; not so when the
   *     journal kept none
   */
  record Recreated(@NotNull UUID id, @NotNull RestoredLoadouts loadouts, boolean identified)
      implements Outcome {}
}
