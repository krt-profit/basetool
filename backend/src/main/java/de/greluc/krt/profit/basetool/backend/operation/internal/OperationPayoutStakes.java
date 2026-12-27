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

package de.greluc.krt.profit.basetool.backend.operation.internal;

import de.greluc.krt.profit.basetool.backend.refinery.api.RefineryOrderFinanceReader;
import java.util.Collection;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import java.util.UUID;
import java.util.stream.Stream;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.springframework.stereotype.Component;

/** Finds the operations whose payout an account merge touches. */
@Component
@RequiredArgsConstructor
class OperationPayoutStakes {

  private final OperationRepository operations;
  private final RefineryOrderFinanceReader refineryOrders;

  /**
   * Returns the operations whose payout either account has a part in.
   *
   * @param source the account being emptied
   * @param target the account being kept
   * @return the operation ids in ascending order, each once
   */
  @NotNull
  List<UUID> ofEither(@NotNull UUID source, @NotNull UUID target) {
    return Stream.of(source, target)
        .flatMap(account -> Stream.of(withPayoutRow(account), withAdvancedCosts(account)))
        .flatMap(Collection::stream)
        .distinct()
        .sorted()
        .toList();
  }

  /**
   * Returns the operations in which the merge would change a payout row: both accounts have one, or
   * one has it and the other advanced refining costs that would be added to it.
   *
   * @param source the account being emptied
   * @param target the account being kept
   * @return the operation ids
   */
  @NotNull
  Set<UUID> joinedByMerging(@NotNull UUID source, @NotNull UUID target) {
    Set<UUID> sourceRows = withPayoutRow(source);
    Set<UUID> targetRows = withPayoutRow(target);
    Set<UUID> joined = new TreeSet<>(sourceRows);
    joined.retainAll(targetRows);
    withAdvancedCosts(target).stream().filter(sourceRows::contains).forEach(joined::add);
    withAdvancedCosts(source).stream().filter(targetRows::contains).forEach(joined::add);
    return joined;
  }

  private Set<UUID> withPayoutRow(UUID account) {
    return operations.findIdsWithPayoutRowOf(account, account.toString());
  }

  private Set<UUID> withAdvancedCosts(UUID account) {
    return operations.findIdsByMissionIds(refineryOrders.missionsWithCostsAdvancedBy(account));
  }
}
