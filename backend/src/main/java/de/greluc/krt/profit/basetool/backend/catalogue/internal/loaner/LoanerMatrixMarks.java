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

package de.greluc.krt.profit.basetool.backend.catalogue.internal.loaner;

import de.greluc.krt.profit.basetool.backend.catalogue.api.ConceptShips;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipType;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipTypeRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipTypeStatus;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.ConceptMarkCause;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.ConceptMarkRecorder;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.ConceptMarkRecorder.MovedMark;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.P4kCatalogueChange;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.springframework.stereotype.Component;

/**
 * Keeps the matrix's share of the concept mark equal to the revision in force (REQ-HANGAR-032,
 * REQ-P4K-081): every ship type a confirmed ship text of a row with loaners maps to carries {@code
 * loaner_matrix_grants}, every other one does not. Each type whose concept mark moves with it is
 * handed to the status observers in one call as {@link ConceptMarkCause#MATRIX}, under the actor of
 * the trigger, inside its transaction.
 */
@Component
@RequiredArgsConstructor
class LoanerMatrixMarks {

  private final ShipTypeRepository shipTypes;
  private final ConceptMarkRecorder conceptMarkRecorder;
  private final P4kCatalogueChange catalogueChange;

  /**
   * Brings the stored marks in line with a reading of the revision in force. The caller holds the
   * loaner-grants lock.
   *
   * @param inForce the revision in force through the current mappings
   * @return whether any type's matrix mark changed
   */
  boolean refresh(@NotNull ResolvedLoanerMatrix inForce) {
    Set<UUID> wanted = inForce.grantingTypes();
    Set<UUID> stored = Set.copyOf(shipTypes.findIdsWithLoanerMatrixGrants());
    Set<UUID> marked = new HashSet<>(wanted);
    marked.removeAll(stored);
    Set<UUID> cleared = new HashSet<>(stored);
    cleared.removeAll(wanted);
    if (marked.isEmpty() && cleared.isEmpty()) {
      return false;
    }
    Set<UUID> touched = new HashSet<>(marked);
    touched.addAll(cleared);
    Map<UUID, ShipTypeStatus> before = new HashMap<>();
    shipTypes
        .findAllById(touched)
        .forEach(shipType -> before.put(shipType.getId(), ConceptShips.typeStatus(shipType)));
    if (!marked.isEmpty()) {
      shipTypes.changeLoanerMatrixGrants(marked, true);
    }
    if (!cleared.isEmpty()) {
      shipTypes.changeLoanerMatrixGrants(cleared, false);
    }
    List<MovedMark> moved = new ArrayList<>();
    for (ShipType shipType : shipTypes.findAllById(touched)) {
      ShipTypeStatus from = before.get(shipType.getId());
      if (from != null && ConceptShips.isConceptShip(shipType) != from.isConceptShip()) {
        moved.add(new MovedMark(shipType, from));
      }
    }
    moved.sort(
        Comparator.comparing(mark -> mark.shipType().getName(), String.CASE_INSENSITIVE_ORDER));
    conceptMarkRecorder.record(ConceptMarkCause.MATRIX, moved);
    catalogueChange.announce();
    return true;
  }
}
