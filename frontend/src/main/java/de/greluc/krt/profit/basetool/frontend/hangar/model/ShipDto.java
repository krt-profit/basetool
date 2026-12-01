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

package de.greluc.krt.profit.basetool.frontend.hangar.model;

import de.greluc.krt.profit.basetool.frontend.catalogue.model.LocationDto;
import de.greluc.krt.profit.basetool.frontend.catalogue.model.ShipTypeDto;
import de.greluc.krt.profit.basetool.frontend.identity.model.UserDto;
import de.greluc.krt.profit.basetool.frontend.kernel.model.DtoMirror;
import de.greluc.krt.profit.basetool.frontend.kernel.model.SquadronReferenceDto;
import java.util.UUID;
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
 * @param pledge the imported pledge data, or {@code null} when none was imported or not disclosed
 * @param origin the ship's origin, or {@code null} where it is not disclosed (REQ-HANGAR-017)
 * @param relocationPending whether a pending relocation locks the ship (REQ-PATCH-023)
 * @param loaner whether the row is a loaner the system keeps (REQ-HANGAR-035)
 * @param loanerLinks how the entry relates to the member's loaners on the hangar lists, or {@code
 *     null} for no relation (REQ-HANGAR-042)
 * @param loanerHidden whether the entry is a loaner its holder hid, on the hangar lists
 *     (REQ-HANGAR-044)
 */
@DtoMirror
public record ShipDto(
    UUID id,
    String name,
    ShipTypeDto shipType,
    String insurance,
    LocationDto location,
    Boolean fitted,
    UserDto owner,
    SquadronReferenceDto owningSquadron,
    Long version,
    Long owningOrgUnitVersion,
    ShipPledgeDto pledge,
    ShipOriginDto origin,
    boolean relocationPending,
    boolean loaner,
    @Nullable ShipLoanerLinksDto loanerLinks,
    boolean loanerHidden) {

  /**
   * Creates a hangar entry without its relation to the member's loaners and without a hide mark, as
   * every list but the hangar lists reads it.
   *
   * @param id the ship's id
   * @param name the ship's own name, or {@code null}
   * @param shipType the ship's type
   * @param insurance {@code LTI} or a number of months
   * @param location the ship's location, or {@code null}
   * @param fitted whether the ship is fitted
   * @param owner the owning member, or {@code null} where it is not disclosed
   * @param owningSquadron the owning org unit, or {@code null} for none
   * @param version the row version
   * @param owningOrgUnitVersion the unit counter
   * @param pledge the imported pledge data, or {@code null}
   * @param origin the ship's origin, or {@code null} where it is not disclosed
   * @param relocationPending whether a pending relocation locks the ship
   * @param loaner whether the row is a loaner the system keeps
   */
  public ShipDto(
      UUID id,
      String name,
      ShipTypeDto shipType,
      String insurance,
      LocationDto location,
      Boolean fitted,
      UserDto owner,
      SquadronReferenceDto owningSquadron,
      Long version,
      Long owningOrgUnitVersion,
      ShipPledgeDto pledge,
      ShipOriginDto origin,
      boolean relocationPending,
      boolean loaner) {
    this(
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
        null,
        false);
  }
}
