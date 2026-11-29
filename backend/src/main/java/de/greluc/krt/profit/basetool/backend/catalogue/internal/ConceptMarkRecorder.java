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

package de.greluc.krt.profit.basetool.backend.catalogue.internal;

import de.greluc.krt.profit.basetool.backend.audit.api.AuditDetails;
import de.greluc.krt.profit.basetool.backend.audit.api.AuditEventType;
import de.greluc.krt.profit.basetool.backend.audit.api.AuditRecorder;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ConceptMarkShipCounts;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ConceptShips;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipType;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipTypeStatus;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipTypeStatusObserver;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.springframework.stereotype.Component;

/**
 * Hands the concept marks one catalogue trigger moved to every {@link ShipTypeStatusObserver} and
 * records each move (REQ-P4K-081, REQ-AUDIT-001): one {@code
 * CATALOGUE_SHIP_TYPE_CONCEPT_MARK_CHANGED} per type with the trigger, the type status before and
 * after and the counts of what the observers changed on its ships. Runs in the trigger's
 * transaction.
 */
@Component
@RequiredArgsConstructor
class ConceptMarkRecorder {

  /** The modules told in the trigger's transaction, the hangar among them. */
  private final List<ShipTypeStatusObserver> statusObservers;

  private final AuditRecorder auditRecorder;

  /**
   * Hands each moved mark to the observers, then records it with the counts they report.
   *
   * @param cause the trigger that moved them
   * @param moved the ship types whose mark moved, as they stand after the move
   */
  void record(@NotNull ConceptMarkCause cause, @NotNull List<MovedMark> moved) {
    for (MovedMark mark : moved) {
      ShipType shipType = mark.shipType();
      ShipTypeStatus to = ConceptShips.typeStatus(shipType);
      ConceptMarkShipCounts ships =
          statusObservers.stream()
              .map(observer -> observer.typeStatusChanged(shipType.getId(), mark.from(), to))
              .reduce(ConceptMarkShipCounts.NONE, ConceptMarkShipCounts::plus);
      auditRecorder.record(
          AuditEventType.CATALOGUE_SHIP_TYPE_CONCEPT_MARK_CHANGED,
          shipType.getId(),
          shipType.getName(),
          null,
          AuditDetails.of("cause", cause.name())
              .with("from", mark.from().name())
              .with("to", to.name())
              .with("shipsSetToPledge", ships.shipsSetToPledge())
              .with("fittedCleared", ships.fittedCleared()));
    }
  }

  /**
   * A ship type whose concept mark moved.
   *
   * @param shipType the type as it stands after the move
   * @param from its status before the move
   */
  record MovedMark(@NotNull ShipType shipType, @NotNull ShipTypeStatus from) {}
}
