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
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * The operation module's part of the account merge: the payout mark follows the member, who marked
 * a payout stays with the act, and a settled operation whose payout rows would join refuses the
 * merge (ADR-0375).
 */
@Component
@RequiredArgsConstructor
@Transactional(propagation = Propagation.MANDATORY)
public class OperationUserReassignment implements PreparedUserReassignmentParticipant {

  static final int POSITION = 170;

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
   * ids, so no payout is marked while the merge moves its inputs.
   *
   * @param source the account being emptied
   * @param target the account being kept
   */
  @Override
  public void prepareMerge(@NotNull UUID source, @NotNull UUID target) {
    stakes.ofEither(source, target).forEach(operations::lockPayoutCalculation);
  }

  /**
   * Refuses the merge while a settled operation would have to join the payouts of both accounts.
   *
   * @param source the account being emptied
   * @param target the account being kept
   * @throws BusinessConflictException when such an operation has a current paid mark
   */
  @Override
  public void assertMergeable(@NotNull UUID source, @NotNull UUID target) {
    List<String> settled = operations.findNamesOfSettled(stakes.joinedByMerging(source, target));
    if (!settled.isEmpty()) {
      throw new BusinessConflictException(
          "Both accounts have a part in the payout of a settled operation: "
              + String.join(", ", settled)
              + ". Merging them would change amounts that count as paid; withdraw the paid marks of"
              + " the operation first, merge the accounts and mark the payouts again.");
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
