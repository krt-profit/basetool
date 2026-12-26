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

package de.greluc.krt.profit.basetool.backend.hangar.internal;

import de.greluc.krt.profit.basetool.backend.audit.api.AuditDetails;
import de.greluc.krt.profit.basetool.backend.audit.api.AuditRecorder;
import de.greluc.krt.profit.basetool.backend.audit.api.HangarAuditEventType;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipType;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipTypeReassignmentParticipant;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipTypeReferenceParticipant;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipTypeShipLocks;
import de.greluc.krt.profit.basetool.backend.hangar.api.Ship;
import de.greluc.krt.profit.basetool.backend.hangar.api.ShipRepository;
import de.greluc.krt.profit.basetool.backend.orgunit.api.OrgUnit;
import jakarta.persistence.EntityManager;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * The hangar's ship type references: the ship types a member's ship or loaner is of (REQ-P4K-052),
 * moved onto the ship type that stays when two are merged (REQ-DATA-042, REQ-HANGAR-041).
 */
@Component
@Order(40)
@RequiredArgsConstructor
public class HangarShipTypeReferences
    implements ShipTypeReferenceParticipant, ShipTypeReassignmentParticipant, ShipTypeShipLocks {

  private final EntityManager entityManager;
  private final ShipRepository shipRepository;
  private final AuditRecorder auditRecorder;
  private final HangarOwnLiveSync ownLiveSync;
  private final HangarUnitLiveSync unitLiveSync;
  private final LoanerMerges loanerMerges;

  @Override
  @Transactional(propagation = Propagation.MANDATORY)
  public @NotNull Set<UUID> referencedShipTypes(@NotNull Collection<UUID> shipTypeIds) {
    if (shipTypeIds.isEmpty()) {
      return new HashSet<>();
    }
    return new HashSet<>(
        entityManager
            .createQuery(
                "SELECT DISTINCT s.shipType.id FROM Ship s WHERE s.shipType.id IN :ids", UUID.class)
            .setParameter("ids", shipTypeIds)
            .getResultList());
  }

  @Override
  @Transactional(propagation = Propagation.MANDATORY)
  public void lockShipsOf(@NotNull Collection<UUID> shipTypeIds) {
    shipRepository.lockIdsOfTypes(shipTypeIds);
  }

  /**
   * Moves the merged type's ships onto the survivor, its loaners with their state, assignment and
   * hide mark; a loaner whose member already holds one of the survivor goes instead, and so does
   * its mark ({@link LoanerMerges}). The merge holds the loaner-grants lock.
   *
   * @param retiredId the ship type merged away
   * @param survivorId the ship type that stays
   * @return how many ships and hide marks referenced the merged type, the dropped loaners included
   */
  @Override
  @Transactional(propagation = Propagation.MANDATORY)
  public int reassignShipType(@NotNull UUID retiredId, @NotNull UUID survivorId) {
    List<Ship> ships = shipRepository.lockAllByShipTypeIds(List.of(retiredId));
    int marks = loanerMerges.moveShipTypeMarks(ships, retiredId, survivorId);
    if (ships.isEmpty()) {
      return marks;
    }
    List<Ship> moving = loanerMerges.beforeShipTypeMove(ships, survivorId);
    ShipType survivor = entityManager.getReference(ShipType.class, survivorId);
    Set<UUID> owners = new HashSet<>();
    List<OrgUnit> units = new ArrayList<>();
    for (Ship ship : moving) {
      ship.setShipType(survivor);
      UUID owner = ship.getOwner().getId();
      owners.add(owner);
      units.add(ship.getOwningOrgUnit());
      AuditDetails details =
          AuditDetails.of("retiredShipType", retiredId).with("survivorShipType", survivorId);
      auditRecorder.record(
          HangarAuditEventType.HANGAR_SHIP_CATALOGUE_REASSIGNED,
          ship.getId(),
          survivor.getName(),
          owner,
          ship.isLoaner() ? details.with("loaner", true) : details);
    }
    entityManager.flush();
    owners.forEach(ownLiveSync::shipsChanged);
    unitLiveSync.shipsChanged(units);
    return ships.size() + marks;
  }
}
