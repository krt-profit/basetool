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

package de.greluc.krt.profit.basetool.backend.exchange.internal;

import de.greluc.krt.profit.basetool.backend.catalogue.api.LoanerGrants;
import de.greluc.krt.profit.basetool.backend.catalogue.api.LoanerPair;
import de.greluc.krt.profit.basetool.backend.catalogue.api.PossibleLoanerTypes;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipType;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipTypeRepository;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeItemRefDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeLoanerMatrixDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeLoanerMatrixEntryDto;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * The loaner matrix for exchange clients (REQ-XCH-059), the same for every member.
 *
 * <p>{@code items} are the effective pairs every concept ship grants, read through {@link
 * LoanerGrants} as the reconciler reads them, which is what members see on {@code /ship-data};
 * {@code possibleLoaners} are every resolved pair of the applied revision, read through {@link
 * PossibleLoanerTypes} as the Fleetview import reads them. Hidden types are in both. Every read
 * served counts as a hangar read of the client.
 */
@Service
@RequiredArgsConstructor
public class ExchangeLoanerMatrixService {

  private final LoanerGrants grants;
  private final PossibleLoanerTypes possibleLoanerTypes;
  private final ShipTypeRepository shipTypes;
  private final ExchangeHangarMetrics metrics;

  /**
   * Reads the matrix and counts it as a hangar read of the client.
   *
   * @param caller the client, installation and member
   * @return both lists, empty before the first applied revision
   */
  @Transactional(readOnly = true)
  public @NotNull ExchangeLoanerMatrixDto matrix(@NotNull ExchangeCaller caller) {
    Set<LoanerPair> granted = grants.grantedByConceptShips();
    Set<LoanerPair> possible = possibleLoanerTypes.possibleLoaners();
    Map<UUID, ExchangeItemRefDto> named = named(granted, possible);
    ExchangeLoanerMatrixDto matrix =
        new ExchangeLoanerMatrixDto(
            byGrantingType(granted, named), byGrantingType(possible, named));
    metrics.countRead(caller.clientId(), HangarExchangeReadRoute.LOANER_MATRIX);
    return matrix;
  }

  /**
   * Reads every ship type both lists name, in one query.
   *
   * @param granted the effective pairs
   * @param possible the resolved pairs
   * @return the reference by ship type id
   */
  private @NotNull Map<UUID, ExchangeItemRefDto> named(
      @NotNull Collection<LoanerPair> granted, @NotNull Collection<LoanerPair> possible) {
    Set<UUID> ids = new HashSet<>();
    for (Collection<LoanerPair> pairs : List.of(granted, possible)) {
      pairs.forEach(pair -> {
        ids.add(pair.shipTypeId());
        ids.add(pair.loanerTypeId());
      });
    }
    if (ids.isEmpty()) {
      return Map.of();
    }
    return shipTypes.findAllById(ids).stream()
        .collect(Collectors.toMap(ShipType::getId, ExchangeHangarRefs::shipType));
  }

  /**
   * Groups pairs by granting ship type, both levels sorted by name.
   *
   * @param pairs the pairs of a granting type and a loaner type to group
   * @param named the reference by ship type id
   * @return one entry per granting type with at least one pair
   */
  private static @NotNull List<ExchangeLoanerMatrixEntryDto> byGrantingType(
      @NotNull Collection<LoanerPair> pairs, @NotNull Map<UUID, ExchangeItemRefDto> named) {
    Map<ExchangeItemRefDto, List<ExchangeItemRefDto>> loanersOf =
        pairs.stream()
            .filter(pair -> named.containsKey(pair.shipTypeId()))
            .filter(pair -> named.containsKey(pair.loanerTypeId()))
            .collect(
                Collectors.groupingBy(
                    pair -> named.get(pair.shipTypeId()),
                    Collectors.mapping(
                        pair -> named.get(pair.loanerTypeId()), Collectors.toList())));
    return loanersOf.entrySet().stream()
        .sorted(Map.Entry.comparingByKey(ExchangeHangarRefs.BY_NAME))
        .map(entry ->
            new ExchangeLoanerMatrixEntryDto(
                entry.getKey(),
                entry.getValue().stream().sorted(ExchangeHangarRefs.BY_NAME).toList()))
        .toList();
  }
}
