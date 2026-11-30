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

import de.greluc.krt.profit.basetool.backend.catalogue.api.LocationDto;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipTypeDto;
import de.greluc.krt.profit.basetool.backend.identity.api.UserDto;
import de.greluc.krt.profit.basetool.backend.kernel.SquadronReferenceDto;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Data transfer record carrying Ship payload.
 *
 * @param id the ship's id
 * @param name the ship's own name, or {@code null}
 * @param shipType the ship's type
 * @param insurance {@code LTI} or a number of months
 * @param location the ship's location, or {@code null}
 * @param fitted whether the ship is fitted
 * @param owner the owning member, or {@code null} where it is not disclosed
 * @param owningSquadron the owning org unit, or {@code null} for none
 * @param version the row version, echoed on an edit of the ship's fields
 * @param owningOrgUnitVersion the unit counter, echoed on an org-unit change (ADR-0258)
 * @param pledge the imported pledge data, or {@code null} when none was imported or the caller is
 *     neither the owner nor an admin (REQ-HANGAR-015)
 * @param origin the ship's origin, or {@code null} when the caller is neither the owner nor an
 *     admin (REQ-HANGAR-017)
 * @param relocationPending whether a pending relocation locks the ship (REQ-PATCH-023); set on an
 *     admin's view of a member's hangar, {@code false} everywhere else
 * @param loaner whether the row is a loaner the system keeps (REQ-HANGAR-035); every caller sees
 *     it, since a loaner carries no pledge data or origin to withhold
 * @param loanerLinks how the entry relates to the member's loaners (REQ-HANGAR-042); set on the
 *     lists of „Meine Schiffe" and the admin member hangar for a loaner and a granting ship, {@code
 *     null} everywhere else
 * @param loanerHidden whether the entry is a loaner its holder hid (REQ-HANGAR-044); set on the
 *     lists of „Meine Schiffe" and the admin member hangar, {@code false} everywhere else, where a
 *     hidden loaner is never offered
 */
public record ShipDto(
    UUID id,
    String name,
    ShipTypeDto shipType,
    String insurance,
    @Nullable LocationDto location,
    boolean fitted,
    @Nullable UserDto owner,
    @Nullable SquadronReferenceDto owningSquadron,
    Long version,
    long owningOrgUnitVersion,
    @Nullable ShipPledgeDto pledge,
    @Nullable ShipOriginDto origin,
    boolean relocationPending,
    boolean loaner,
    @Nullable ShipLoanerLinksDto loanerLinks,
    boolean loanerHidden) {

  /**
   * Returns a copy of this projection with {@link #relocationPending} replaced.
   *
   * @param pending whether a pending relocation locks the ship
   * @return a copy of this DTO carrying {@code pending}
   */
  @NotNull
  public ShipDto withRelocationPending(boolean pending) {
    return new ShipDto(
        id,
        name,
        shipType,
        insurance,
        location,
        fitted,
        owner,
        owningSquadron,
        version,
        owningOrgUnitVersion,
        pledge,
        origin,
        pending,
        loaner,
        loanerLinks,
        loanerHidden);
  }

  /**
   * Returns a copy of this projection with {@link #loanerLinks} replaced.
   *
   * @param links how the entry relates to the member's loaners, or {@code null} for no relation
   * @return a copy of this DTO carrying {@code links}
   */
  @NotNull
  public ShipDto withLoanerLinks(@Nullable ShipLoanerLinksDto links) {
    return new ShipDto(
        id,
        name,
        shipType,
        insurance,
        location,
        fitted,
        owner,
        owningSquadron,
        version,
        owningOrgUnitVersion,
        pledge,
        origin,
        relocationPending,
        loaner,
        links,
        loanerHidden);
  }

  /**
   * Returns a copy of this projection with {@link #loanerHidden} replaced.
   *
   * @param hidden whether the entry is a loaner its holder hid
   * @return a copy of this DTO carrying {@code hidden}
   */
  @NotNull
  public ShipDto withLoanerHidden(boolean hidden) {
    return new ShipDto(
        id,
        name,
        shipType,
        insurance,
        location,
        fitted,
        owner,
        owningSquadron,
        version,
        owningOrgUnitVersion,
        pledge,
        origin,
        relocationPending,
        loaner,
        loanerLinks,
        hidden);
  }
}
