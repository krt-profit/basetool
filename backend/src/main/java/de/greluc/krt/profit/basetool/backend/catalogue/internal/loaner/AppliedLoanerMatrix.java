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
import de.greluc.krt.profit.basetool.backend.catalogue.api.PossibleLoanerTypes;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipType;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipTypeRepository;
import java.util.Collection;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * The applied loaner matrix revision as the catalogue offers it to the other modules
 * (REQ-HANGAR-032): the pairs it grants under the grant rule ({@link LoanerGrants}) and every
 * resolved pair, CCU Game's reading ({@link PossibleLoanerTypes}). Both read the revision through
 * the current mappings of its texts.
 */
@Component
@RequiredArgsConstructor
public class AppliedLoanerMatrix implements LoanerGrants, PossibleLoanerTypes {

  private final LoanerMatrixApplicationRepository applications;
  private final LoanerMatrixResolver resolver;
  private final ShipTypeRepository shipTypes;

  @Override
  @Transactional(readOnly = true)
  public @NotNull Set<LoanerPair> grantedBy(@NotNull Collection<UUID> shipTypeIds) {
    Set<LoanerPair> possible = possibleLoaners(shipTypeIds);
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
        .filter(pair -> grants(byId.get(pair.shipTypeId()), byId.get(pair.loanerTypeId())))
        .collect(Collectors.toUnmodifiableSet());
  }

  @Override
  @Transactional(readOnly = true)
  public @NotNull Set<LoanerPair> possibleLoaners() {
    return Set.copyOf(applied().pairs());
  }

  @Override
  @Transactional(readOnly = true)
  public @NotNull Set<LoanerPair> possibleLoaners(@NotNull Collection<UUID> shipTypeIds) {
    if (shipTypeIds.isEmpty()) {
      return Set.of();
    }
    Set<UUID> asked = Set.copyOf(shipTypeIds);
    return applied().pairs().stream()
        .filter(pair -> asked.contains(pair.shipTypeId()))
        .collect(Collectors.toUnmodifiableSet());
  }

  /**
   * Reads the revision in force through the current mappings.
   *
   * @return its reading, {@link ResolvedLoanerMatrix#NONE} before the first applied revision
   */
  private @NotNull ResolvedLoanerMatrix applied() {
    return applications
        .findFirstByOrderByAppliedAtDesc()
        .map(application -> resolver.resolve(application.getRevisionId()))
        .orElse(ResolvedLoanerMatrix.NONE);
  }

  /**
   * The grant rule of a pair: a concept ship grants a flight-ready game type.
   *
   * @param shipType the granting type, or {@code null} when it is gone
   * @param loanerType the loaner type, or {@code null} when it is gone
   * @return {@code true} when the pair grants
   */
  private static boolean grants(@Nullable ShipType shipType, @Nullable ShipType loanerType) {
    return shipType != null
        && loanerType != null
        && ConceptShips.isConceptShip(shipType)
        && LoanerTargets.qualifies(loanerType);
  }
}
