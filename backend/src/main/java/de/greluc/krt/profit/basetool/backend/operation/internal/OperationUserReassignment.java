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

import de.greluc.krt.profit.basetool.backend.kernel.BusinessConflictException;
import de.greluc.krt.profit.basetool.backend.platform.api.OwnedRows;
import de.greluc.krt.profit.basetool.backend.platform.api.PreparedUserReassignmentParticipant;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.springframework.dao.CannotAcquireLockException;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * The operation module's part of the account merge: the payout mark follows the member, who marked
 * a payout stays with the act, and a settled operation whose payout rows would join (ADR-0375) or
 * two different payout choices for one mission refuse the merge.
 */
@Component
@RequiredArgsConstructor
@Transactional(propagation = Propagation.MANDATORY)
public class OperationUserReassignment implements PreparedUserReassignmentParticipant {

  static final int POSITION = 170;

  /** How often the operations are collected before the merge gives up on them settling. */
  private static final int MAX_LOCK_ROUNDS = 5;

  private static final OwnedRows PAYOUT_MARKS =
      OwnedRows.deduped("operation_payout_status", "participant_key", "operation_id");

  private final OperationRepository operations;
  private final OperationPayoutStatusRepository payoutMarks;
  private final OperationPayoutStakes stakes;

  @Override
  public int position() {
    return POSITION;
  }

  @Override
  public @NotNull List<OwnedRows> followsTheMember() {
    return List.of(PAYOUT_MARKS);
  }

  @Override
  public @NotNull List<String> staysWithTheAct() {
    return List.of("operation_payout_status.paid_out_by_user_id");
  }

  /**
   * Takes the payout lock of every operation either account has a part in, in the order of their
   * ids, so no payout is marked while the merge moves its inputs. It collects them again after
   * locking, because an account can join an operation until that one is locked.
   *
   * @param source the account being emptied
   * @param target the account being kept
   * @throws CannotAcquireLockException when every round finds another operation
   */
  @Override
  public void prepareMerge(@NotNull UUID source, @NotNull UUID target) {
    Set<UUID> locked = new HashSet<>();
    for (int round = 0; round < MAX_LOCK_ROUNDS; round++) {
      List<UUID> joined =
          stakes.ofEither(source, target).stream().filter(id -> !locked.contains(id)).toList();
      if (joined.isEmpty()) {
        return;
      }
      joined.forEach(operations::lockPayoutCalculation);
      locked.addAll(joined);
    }
    throw new CannotAcquireLockException("The accounts keep joining further operations");
  }

  /**
   * Refuses the merge while a settled operation would have to join the payouts of both accounts,
   * whether or not an amount would change, and while both checked in to a mission of an open
   * operation with different payout choices, since nothing says which one the member means.
   *
   * @param source the account being emptied
   * @param target the account being kept
   * @throws BusinessConflictException when there is such an operation or mission
   */
  @Override
  public void assertMergeable(@NotNull UUID source, @NotNull UUID target) {
    refuseNaming(
        "error.account_merge.settled_operation",
        operations.findNamesOfSettled(stakes.joinedByMerging(source, target)));
    refuseNaming(
        "error.account_merge.payout_choices_differ",
        operations.findMissionsWithDifferentChoices(source, target));
  }

  private static void refuseNaming(@NotNull String messageKey, @NotNull List<String> names) {
    if (!names.isEmpty()) {
      throw new BusinessConflictException(messageKey, List.of(String.join(", ", names)));
    }
  }

  @Override
  public @NotNull List<Moved> reassign(@NotNull UUID source, @NotNull UUID target) {
    int dropped = payoutMarks.dropDuplicateUnpaidMarks(source.toString(), target.toString());
    int moved = payoutMarks.moveMarks(source.toString(), target.toString());
    return moved + dropped == 0
        ? List.of()
        : List.of(new Moved(PAYOUT_MARKS.qualified(), moved, dropped));
  }
}
