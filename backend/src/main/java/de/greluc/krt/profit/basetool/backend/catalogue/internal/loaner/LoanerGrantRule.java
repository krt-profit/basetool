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
import de.greluc.krt.profit.basetool.backend.catalogue.api.LoanerGrants;
import de.greluc.krt.profit.basetool.backend.catalogue.api.LoanerPair;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipType;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipTypeRepository;
import java.util.Collection;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.stream.Collectors;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.Unmodifiable;

/**
 * The grant rule of a pair (REQ-HANGAR-034): a concept ship grants a flight-ready game type. Both
 * verdicts depend on the matrix's share of the concept mark, so the rule reads it from the revision
 * it judges: the stored mark for the applied revision, the candidate's granting types for the dry
 * run of a pending one (REQ-HANGAR-037).
 */
final class LoanerGrantRule {

  private LoanerGrantRule() {}

  /**
   * Keeps the pairs that grant.
   *
   * @param possible the resolved pairs asked about
   * @param shipTypes the ship type repository, inside the caller's transaction
   * @param matrixMarks whether the judged revision lists a ship type as granting loaners
   * @return the granting pairs, each once
   */
  static @NotNull @Unmodifiable Set<LoanerPair> granted(
      @NotNull Collection<LoanerPair> possible,
      @NotNull ShipTypeRepository shipTypes,
      @NotNull Predicate<ShipType> matrixMarks) {
    if (possible.isEmpty()) {
      return Set.of();
    }
    Set<UUID> named = new HashSet<>();
    possible.forEach(pair -> {
      named.add(pair.shipTypeId());
      named.add(pair.loanerTypeId());
    });
    Map<UUID, ShipType> byId =
        shipTypes.findAllById(named).stream()
            .collect(Collectors.toMap(ShipType::getId, Function.identity()));
    return possible.stream()
        .filter(
            pair -> grants(byId.get(pair.shipTypeId()), byId.get(pair.loanerTypeId()), matrixMarks))
        .collect(Collectors.toUnmodifiableSet());
  }

  /**
   * Builds the grants of a revision that is not in force, read through the current mappings and the
   * current pair overrides, for the dry run of a pending revision or a rollback.
   *
   * @param candidate the revision's reading
   * @param overrides the pair overrides that overrule the article
   * @param shipTypes the ship type repository, inside the caller's transaction
   * @return its grants, by the granting ship types asked about; every concept ship under it is a
   *     type it lists as granting or one the override forces a concept ship
   */
  static @NotNull LoanerGrants of(
      @NotNull ResolvedLoanerMatrix candidate,
      @NotNull LoanerPairOverrideSet overrides,
      @NotNull ShipTypeRepository shipTypes) {
    Set<UUID> granting = candidate.grantingTypes();
    Set<LoanerPair> pairs = candidate.pairs();
    return new LoanerGrants() {
      @Override
      public @NotNull @Unmodifiable Set<LoanerPair> grantedBy(
          @NotNull Collection<UUID> shipTypeIds) {
        return granted(
            overrides.effective(pairs, Set.copyOf(shipTypeIds)),
            shipTypes,
            shipType -> granting.contains(shipType.getId()));
      }

      @Override
      public @NotNull @Unmodifiable Set<LoanerPair> grantedByConceptShips() {
        Set<UUID> concept = new HashSet<>(granting);
        concept.addAll(shipTypes.findConceptShipIds());
        return grantedBy(concept);
      }
    };
  }

  /**
   * Judges one pair.
   *
   * @param shipType the granting type, or {@code null} when it is gone
   * @param loanerType the loaner type, or {@code null} when it is gone
   * @param matrixMarks whether the judged revision lists a ship type as granting loaners
   * @return {@code true} when the pair grants
   */
  private static boolean grants(
      @Nullable ShipType shipType,
      @Nullable ShipType loanerType,
      @NotNull Predicate<ShipType> matrixMarks) {
    return shipType != null
        && loanerType != null
        && ConceptShips.isConceptShipUnder(shipType, matrixMarks.test(shipType))
        && LoanerTargets.qualifiesUnder(loanerType, matrixMarks.test(loanerType));
  }
}
