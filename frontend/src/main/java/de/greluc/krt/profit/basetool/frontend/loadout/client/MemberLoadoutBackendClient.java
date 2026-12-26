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

package de.greluc.krt.profit.basetool.frontend.loadout.client;

import de.greluc.krt.profit.basetool.frontend.kernel.backend.BackendApiClient;
import de.greluc.krt.profit.basetool.frontend.loadout.model.InspectedLoadoutDto;
import de.greluc.krt.profit.basetool.frontend.loadout.model.MemberLoadoutMarksDto;
import de.greluc.krt.profit.basetool.frontend.loadout.model.MemberShipLoadoutsDto;
import java.util.Collection;
import java.util.UUID;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.springframework.stereotype.Component;

/** Reads and deletes the loadouts of a member for an administrator (REQ-LOADOUT-036). */
@Component
@RequiredArgsConstructor
public class MemberLoadoutBackendClient {

  private static final String MEMBER = "/api/v1/loadouts/members/{memberId}";
  private static final String LOADOUT = MEMBER + "/loadouts/{loadoutId}";

  private final BackendApiClient backendApiClient;

  /**
   * Reads the marks of some of the member's ships.
   *
   * @param memberId the member
   * @param shipIds the ships
   * @return the marks and whether the member is banned from sharing
   */
  public @Nullable MemberLoadoutMarksDto marks(
      @NotNull UUID memberId, @NotNull Collection<UUID> shipIds) {
    return backendApiClient.get(
        MEMBER + "?ships={ships}",
        MemberLoadoutMarksDto.class,
        memberId,
        shipIds.stream().map(UUID::toString).collect(Collectors.joining(",")));
  }

  /**
   * Lists the loadouts of one of the member's ships.
   *
   * @param memberId the member
   * @param shipId the ship
   * @return the loadouts
   */
  public @Nullable MemberShipLoadoutsDto ofShip(@NotNull UUID memberId, @NotNull UUID shipId) {
    return backendApiClient.get(
        MEMBER + "/ships/{shipId}", MemberShipLoadoutsDto.class, memberId, shipId);
  }

  /**
   * Reads one of the member's loadouts.
   *
   * @param memberId the member
   * @param loadoutId the loadout
   * @return the loadout with its values
   */
  public @Nullable InspectedLoadoutDto read(@NotNull UUID memberId, @NotNull UUID loadoutId) {
    return backendApiClient.get(LOADOUT, InspectedLoadoutDto.class, memberId, loadoutId);
  }

  /**
   * Deletes one of the member's loadouts.
   *
   * @param memberId the member
   * @param loadoutId the loadout
   */
  public void delete(@NotNull UUID memberId, @NotNull UUID loadoutId) {
    backendApiClient.delete(LOADOUT, Void.class, memberId, loadoutId);
  }
}
