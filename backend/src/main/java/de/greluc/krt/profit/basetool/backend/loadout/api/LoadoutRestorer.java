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

import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Unmodifiable;
import tools.jackson.databind.JsonNode;

/**
 * Puts a member's loadouts back into a state a {@link LoadoutStateReader} read (REQ-LXCH-008), as
 * it was: neither the port tree nor the fit rule is asked, so a stale entry and a dormant loadout
 * come back as well. An item the catalogue no longer holds is left out and named.
 *
 * <p>It runs in the caller's transaction. The caller decides whether anything else changed the
 * loadout since.
 */
public interface LoadoutRestorer {

  /**
   * Holds every item that several loadouts name against a merge until the transaction ends, all in
   * one pass by id as a merge takes them (REQ-LOADOUT-020). Call it before the transaction's first
   * write that names an item.
   *
   * @param formers the loadouts as they are to be again
   * @param captured the captured loadouts of the ships that come back
   * @param others the items the transaction's other writes name
   */
  void holdItems(
      @NotNull Collection<LoadoutState> formers,
      @NotNull Collection<JsonNode> captured,
      @NotNull Collection<UUID> others);

  /**
   * Puts loadouts of one ship back together, so one may take the name or the place another of them
   * gives up. A stored one gets name, link, slots, paint and weapon assignments back and keeps the
   * active mark as it is; a deleted one is stored again under a new id, without its notes and its
   * share, and becomes active again when it was and the ship has no active loadout. One whose name
   * or place someone else took stays as it is, and so does every one that needs what it keeps.
   *
   * @param memberId the member's {@code app_user.id}
   * @param shipId the ship that gets them
   * @param formers the loadouts with distinct earlier ids; of two that want one name the first gets
   *     it
   * @return how each ended, by its earlier id
   */
  @NotNull
  @Unmodifiable
  Map<UUID, LoadoutRestored> restore(
      @NotNull UUID memberId, @NotNull UUID shipId, @NotNull List<LoadoutFormer> formers);

  /**
   * Refreshes the member's hangar, unit overviews and open missions after commit. Call once per
   * member when the undo restored loadouts on one or more ships.
   *
   * @param memberId the owner of the restored loadouts
   */
  void announceRestored(@NotNull UUID memberId);
}
