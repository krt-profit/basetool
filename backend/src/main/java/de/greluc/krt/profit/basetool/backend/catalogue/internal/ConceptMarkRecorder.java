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
import de.greluc.krt.profit.basetool.backend.audit.api.AuditRecorder;
import de.greluc.krt.profit.basetool.backend.audit.api.CatalogueAuditEventType;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ConceptMarkShipCounts;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ConceptShips;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipType;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipTypeStatus;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipTypeStatusChange;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipTypeStatusObserver;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Unmodifiable;
import org.springframework.stereotype.Component;

/**
 * Hands the concept marks one catalogue trigger moved to every {@link ShipTypeStatusObserver} in
 * one call and records each move (REQ-P4K-081, REQ-AUDIT-001): one {@code
 * CATALOGUE_SHIP_TYPE_CONCEPT_MARK_CHANGED} per type with the trigger, the type status before and
 * after and the counts of what the observers changed on its ships. Runs in the trigger's
 * transaction, under the trigger's actor.
 */
@Component
@RequiredArgsConstructor
public class ConceptMarkRecorder {

  /** The modules told in the trigger's transaction, the hangar among them. */
  private final List<ShipTypeStatusObserver> statusObservers;

  private final AuditRecorder auditRecorder;

  /**
   * Hands the moved marks to the observers in one call, then records each with the counts they
   * report.
   *
   * @param cause the trigger that moved them
   * @param moved the ship types whose mark moved, each at most once, as they stand after the move
   * @return the status changes handed to the observers, in the order of {@code moved}; empty when
   *     nothing moved
   */
  public @NotNull @Unmodifiable List<ShipTypeStatusChange> record(
      @NotNull ConceptMarkCause cause, @NotNull List<MovedMark> moved) {
    if (moved.isEmpty()) {
      return List.of();
    }
    List<ShipTypeStatusChange> changes =
        moved.stream()
            .map(mark ->
                new ShipTypeStatusChange(
                    mark.shipType().getId(), mark.from(), ConceptShips.typeStatus(mark.shipType())))
            .toList();
    Map<UUID, ConceptMarkShipCounts> counts = new HashMap<>();
    for (ShipTypeStatusObserver observer : statusObservers) {
      observer
          .typeStatusesChanged(changes)
          .forEach(
              (shipTypeId, ships) -> counts.merge(shipTypeId, ships, ConceptMarkShipCounts::plus));
    }
    for (int index = 0; index < moved.size(); index++) {
      ShipType shipType = moved.get(index).shipType();
      ShipTypeStatusChange change = changes.get(index);
      ConceptMarkShipCounts ships =
          counts.getOrDefault(shipType.getId(), ConceptMarkShipCounts.NONE);
      auditRecorder.record(
          CatalogueAuditEventType.CATALOGUE_SHIP_TYPE_CONCEPT_MARK_CHANGED,
          shipType.getId(),
          shipType.getName(),
          null,
          AuditDetails.of("cause", cause.name())
              .with("from", change.from().name())
              .with("to", change.to().name())
              .with("shipsSetToPledge", ships.shipsSetToPledge())
              .with("fittedCleared", ships.fittedCleared()));
    }
    return changes;
  }

  /**
   * A ship type whose concept mark moved.
   *
   * @param shipType the type as it stands after the move
   * @param from its status before the move
   */
  public record MovedMark(@NotNull ShipType shipType, @NotNull ShipTypeStatus from) {}
}
