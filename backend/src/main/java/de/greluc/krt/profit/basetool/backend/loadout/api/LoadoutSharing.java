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

package de.greluc.krt.profit.basetool.backend.loadout.api;

import de.greluc.krt.profit.basetool.backend.kernel.NotFoundException;
import de.greluc.krt.profit.basetool.backend.sharing.api.OpenedShare;
import de.greluc.krt.profit.basetool.backend.sharing.api.SharingRefusedException;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.Unmodifiable;

/**
 * Shares loadouts by code for other modules, under the rules and with the audit of the web
 * (REQ-LOADOUT-037 to REQ-LOADOUT-040). Every method runs in the caller's transaction, or in one of
 * its own without one.
 */
public interface LoadoutSharing {

  /**
   * Shares a loadout; one that is shared keeps its code and records nothing.
   *
   * @param memberId the member's {@code app_user.id}
   * @param loadoutId the loadout
   * @return the running share and whether this call started it
   * @throws NotFoundException when no ship of the member has such a loadout
   * @throws LoadoutRefusedException when the loadout is dormant
   * @throws SharingRefusedException when the member is banned from sharing
   */
  @NotNull
  LoadoutShared share(@NotNull UUID memberId, @NotNull UUID loadoutId);

  /**
   * Ends the share of a loadout; without a share nothing happens.
   *
   * @param memberId the member's {@code app_user.id}
   * @param loadoutId the loadout
   * @throws NotFoundException when no ship of the member has such a loadout
   */
  void end(@NotNull UUID memberId, @NotNull UUID loadoutId);

  /**
   * Finds what some running shares of a member show.
   *
   * @param memberId the owner
   * @param shareIds the shares' ids
   * @return those that run and are the member's shares of a loadout
   */
  @NotNull
  @Unmodifiable
  List<SharedOnShip> running(@NotNull UUID memberId, @NotNull Collection<UUID> shareIds);

  /**
   * Picks the loadouts that an unfinished mission has chosen.
   *
   * @param loadoutIds the loadouts
   * @return those that are chosen
   */
  @NotNull
  @Unmodifiable
  Set<UUID> chosenAmong(@NotNull Collection<UUID> loadoutIds);

  /**
   * Ends the shares of some loadouts because a connected application's writes are undone. The
   * caller holds the member's sharing lock and the locks of the ships.
   *
   * @param memberId the owner
   * @param loadoutIds the owner's loadouts
   * @return how many shares ended
   */
  int endForUndo(@NotNull UUID memberId, @NotNull Collection<UUID> loadoutIds);

  /**
   * Reads the loadout an opened share leads to.
   *
   * @param share the share
   * @return the loadout, or empty for another kind of share and for a loadout that is gone
   */
  @NotNull
  Optional<SharedLoadoutView> view(@NotNull OpenedShare share);

  /**
   * Copies the loadout an opened share leads to onto an own ship, all of it or nothing.
   *
   * @param memberId the recipient
   * @param share the share
   * @param shipId the recipient's ship
   * @param name the new loadout's name, or {@code null} for the name it has now; a taken one gets a
   *     number
   * @return the new loadout, which is neither active nor shared
   * @throws NotFoundException when the share leads to no loadout or the member has no such ship
   * @throws LoadoutTakeOverRefusedException when the ship is of another type or the share is stale
   * @throws LoadoutRefusedException when the ship carries no loadouts, holds ten or the name is not
   *     allowed
   */
  @NotNull
  LoadoutDto takeOver(
      @NotNull UUID memberId,
      @NotNull OpenedShare share,
      @NotNull UUID shipId,
      @Nullable String name);
}
