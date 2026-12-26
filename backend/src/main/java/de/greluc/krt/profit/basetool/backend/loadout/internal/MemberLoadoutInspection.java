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

package de.greluc.krt.profit.basetool.backend.loadout.internal;

import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipType;
import de.greluc.krt.profit.basetool.backend.hangar.api.Ship;
import de.greluc.krt.profit.basetool.backend.kernel.Entities;
import de.greluc.krt.profit.basetool.backend.kernel.NotFoundException;
import de.greluc.krt.profit.basetool.backend.loadout.api.events.LoadoutNotices;
import de.greluc.krt.profit.basetool.backend.sharing.api.ShareCodes;
import java.util.Collection;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * What administrators read of a member's loadouts and may do with them (REQ-LOADOUT-036). It never
 * reads a note and tells nothing about them. The controller admits administrators only.
 */
@Service
@RequiredArgsConstructor
@Transactional
public class MemberLoadoutInspection {

  private final LoadoutMarksService marks;
  private final LoadoutRepository loadouts;
  private final LoadoutShips ships;
  private final ActiveLoadoutService activeLoadouts;
  private final LoadoutEquipmentStore store;
  private final ShownLoadoutReader reader;
  private final LoadoutService service;
  private final ShareCodes shareCodes;
  private final LoadoutShares shares;
  private final ApplicationEventPublisher eventPublisher;
  private final LoadoutLiveSync liveSync;

  /**
   * Reads the marks of some of a member's ships.
   *
   * @param memberId the member's {@code app_user.id}
   * @param shipIds the ships; one the member does not hold is left out
   * @return the marks and whether the member is banned from sharing
   */
  @Transactional(readOnly = true)
  public @NotNull MemberLoadoutMarksDto marks(
      @NotNull UUID memberId, @NotNull Collection<UUID> shipIds) {
    return new MemberLoadoutMarksDto(
        shareCodes.isBanned(memberId), marks.of(memberId, shipIds).ships());
  }

  /**
   * Lists the loadouts of one of a member's ships, dormant ones included.
   *
   * @param memberId the member's {@code app_user.id}
   * @param shipId the ship
   * @return the loadouts and which of them is active
   * @throws NotFoundException when the member has no such ship
   */
  @Transactional(readOnly = true)
  public @NotNull MemberShipLoadoutsDto list(@NotNull UUID memberId, @NotNull UUID shipId) {
    Ship ship = ships.held(memberId, shipId);
    return new MemberShipLoadoutsDto(
        shipId,
        ship.getName(),
        ship.getShipType().getName(),
        activeLoadouts.of(shipId).loadoutId(),
        loadouts.findByShipIdOrderByCreatedAtAscIdAsc(shipId).stream()
            .map(LoadoutDtos::loadout)
            .toList());
  }

  /**
   * Reads one of a member's loadouts as it is now.
   *
   * @param memberId the member's {@code app_user.id}
   * @param loadoutId the loadout
   * @return the loadout with its values
   * @throws NotFoundException when no ship of the member has such a loadout
   */
  @Transactional(readOnly = true)
  public @NotNull InspectedLoadoutDto read(@NotNull UUID memberId, @NotNull UUID loadoutId) {
    Loadout loadout =
        Entities.require(
            loadouts.findHeldBy(loadoutId, memberId), LoadoutService.LOADOUT_NOT_FOUND);
    ShipType type = ships.held(memberId, loadout.getShipId()).getShipType();
    ShownLoadout shown = reader.read(type, store.of(loadout));
    return new InspectedLoadoutDto(
        loadoutId,
        loadout.getName(),
        loadout.getErkulUrl(),
        type.getId(),
        type.getName(),
        loadout.getBuildVersion(),
        shown.dormant(),
        !shares.sharedAmong(List.of(loadoutId)).isEmpty(),
        shown.paint(),
        shown.slots(),
        shown.entriesWithoutSlot(),
        shown.qualities(),
        shown.calculation());
  }

  /**
   * Deletes one of a member's loadouts with everything on it and tells the member.
   *
   * @param memberId the member's {@code app_user.id}
   * @param loadoutId the loadout
   * @throws NotFoundException when no ship of the member has such a loadout
   */
  public void delete(@NotNull UUID memberId, @NotNull UUID loadoutId) {
    String shipType = ships.lockOf(memberId, loadoutId).getShipType().getName();
    service.delete(memberId, loadoutId, null);
    eventPublisher.publishEvent(LoadoutNotices.deletedByAdmin(memberId, shipType));
    liveSync.loadoutsChanged(memberId);
    liveSync.reportsChanged();
  }
}
