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

import de.greluc.krt.profit.basetool.backend.catalogue.api.LoanerGrants;
import de.greluc.krt.profit.basetool.backend.catalogue.api.LoanerPair;
import de.greluc.krt.profit.basetool.backend.catalogue.api.PossibleLoanerTypes;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipType;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipTypeRepository;
import java.util.Collection;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * The applied loaner matrix revision as the catalogue offers it to the other modules
 * (REQ-HANGAR-032, REQ-HANGAR-038): the effective pairs that grant under the grant rule ({@link
 * LoanerGrants}, {@link LoanerGrantRule}, the administrators' pair overrides applied) and every
 * resolved pair, CCU Game's reading ({@link PossibleLoanerTypes}, no override applied). Both read
 * the revision through the current mappings of its texts.
 */
@Component
@RequiredArgsConstructor
public class AppliedLoanerMatrix implements LoanerGrants, PossibleLoanerTypes {

  private final LoanerMatrixApplicationRepository applications;
  private final LoanerMatrixResolver resolver;
  private final LoanerPairOverrideRepository overrides;
  private final ShipTypeRepository shipTypes;

  @Override
  @Transactional(readOnly = true)
  public @NotNull Set<LoanerPair> grantedBy(@NotNull Collection<UUID> shipTypeIds) {
    if (shipTypeIds.isEmpty()) {
      return Set.of();
    }
    return LoanerGrantRule.granted(
        overrides.active().effective(applied().pairs(), Set.copyOf(shipTypeIds)),
        shipTypes,
        ShipType::isLoanerMatrixGrants);
  }

  @Override
  @Transactional(readOnly = true)
  public @NotNull Set<LoanerPair> grantedByConceptShips() {
    return grantedBy(shipTypes.findConceptShipIds());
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
}
