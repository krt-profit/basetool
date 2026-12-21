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
import de.greluc.krt.profit.basetool.backend.catalogue.internal.CatalogueTriggerEffects;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.ConceptMarkCause;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.ConceptMarkRecorder.MovedMark;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.P4kCatalogueChange;
import jakarta.persistence.EntityManager;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.springframework.stereotype.Component;

/**
 * Keeps the matrix's share of the concept mark equal to the revision in force (REQ-HANGAR-032,
 * REQ-P4K-081): every ship type a confirmed ship text of a row with loaners maps to carries {@code
 * loaner_matrix_grants}, every other one does not. The types whose concept mark moves with it go
 * back to the trigger, which hands them on as {@link ConceptMarkCause#MATRIX} through {@link
 * CatalogueTriggerEffects}, under its actor, inside its transaction.
 */
@Component
@RequiredArgsConstructor
class LoanerMatrixMarks {

  private final ShipTypeRepository shipTypes;
  private final P4kCatalogueChange catalogueChange;
  private final EntityManager entityManager;

  /**
   * Brings the stored marks in line with a reading of the revision in force. The caller holds the
   * loaner-grants lock. It re-reads only the rows it changed and leaves the rest of the persistence
   * context managed, so a trigger in the middle of a longer write, a ship-type merge inside a P4K
   * import, keeps its own rows.
   *
   * @param inForce the revision in force through the current mappings
   * @return the ship types whose concept mark moved, in name order; empty when none did
   */
  @NotNull
  List<MovedMark> refresh(@NotNull ResolvedLoanerMatrix inForce) {
    Set<UUID> wanted = inForce.grantingTypes();
    Set<UUID> stored = Set.copyOf(shipTypes.findIdsWithLoanerMatrixGrants());
    Set<UUID> marked = new HashSet<>(wanted);
    marked.removeAll(stored);
    Set<UUID> cleared = new HashSet<>(stored);
    cleared.removeAll(wanted);
    if (marked.isEmpty() && cleared.isEmpty()) {
      return new ArrayList<>();
    }
    Set<UUID> touched = new HashSet<>(marked);
    touched.addAll(cleared);
    List<MovedMark> before =
        shipTypes.findAllById(touched).stream()
            .map(shipType -> new MovedMark(shipType, ConceptShips.typeStatus(shipType)))
            .toList();
    if (!marked.isEmpty()) {
      shipTypes.changeLoanerMatrixGrants(marked, true);
    }
    if (!cleared.isEmpty()) {
      shipTypes.changeLoanerMatrixGrants(cleared, false);
    }
    List<MovedMark> moved = new ArrayList<>();
    for (MovedMark candidate : before) {
      ShipType shipType = candidate.shipType();
      entityManager.refresh(shipType);
      if (ConceptShips.isConceptShip(shipType) != candidate.from().isConceptShip()) {
        moved.add(candidate);
      }
    }
    moved.sort(
        Comparator.comparing(mark -> mark.shipType().getName(), String.CASE_INSENSITIVE_ORDER));
    catalogueChange.announce();
    return moved;
  }
}
