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

package de.greluc.krt.profit.basetool.backend.hangar.internal;

import de.greluc.krt.profit.basetool.backend.hangar.api.Ship;
import de.greluc.krt.profit.basetool.backend.hangar.api.ShipRepository;
import de.greluc.krt.profit.basetool.backend.hangar.api.ShipRequestDto;
import de.greluc.krt.profit.basetool.backend.kernel.Entities;
import de.greluc.krt.profit.basetool.backend.kernel.NotFoundException;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * The edit of a loaner from the dialog „Loaner bearbeiten" (REQ-HANGAR-042): its location and its
 * fitted mark, under the ship's version, owner and relocation rules, written as an edit of its
 * {@code ship} row that keeps its type and its absent name, insurance and origin. The unit changes
 * through the ship's own unit change; a loaner triggers no reconcile and takes no loaner lock.
 */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class HangarLoanerService {

  private final ShipRepository shipRepository;
  private final HangarService hangarService;
  private final HangarAdminNotifier adminNotifier;

  /**
   * Changes the location and the fitted mark of one of the member's loaners.
   *
   * @param userId the loaner's holder, the caller
   * @param loanerId the loaner's row id
   * @param dto the new location and fitted mark and the version the caller last saw
   * @return the loaner after the edit
   * @throws NotFoundException when no loaner has the id
   * @throws org.springframework.security.access.AccessDeniedException when the loaner belongs to
   *     another member
   * @throws org.springframework.orm.ObjectOptimisticLockingFailureException when the version is
   *     stale
   * @throws de.greluc.krt.profit.basetool.backend.kernel.BadRequestException when the location id
   *     does not resolve
   */
  @Transactional
  public @NotNull Ship updateLoaner(
      @NotNull UUID userId, @NotNull UUID loanerId, @NotNull LoanerRequestDto dto) {
    Ship loaner = Entities.require(shipRepository.findById(loanerId), "Loaner not found");
    if (!loaner.isLoaner()) {
      throw new NotFoundException("Loaner not found");
    }
    ShipRequestDto edit =
        new ShipRequestDto(
            null,
            loaner.getShipType().getId(),
            null,
            dto.locationId(),
            dto.fitted(),
            dto.version(),
            null,
            null);
    return hangarService.updateShip(userId, loanerId, edit).ship();
  }

  /**
   * Changes the location and the fitted mark of a member's loaner on an admin's behalf and tells
   * the member in the loaner wording (REQ-HANGAR-008), with the rules of {@link #updateLoaner}.
   *
   * @param memberId the loaner's holder
   * @param loanerId the loaner's row id
   * @param dto the new location and fitted mark and the version the admin last saw
   * @return the loaner after the edit
   */
  @Transactional
  public @NotNull Ship updateLoanerByAdmin(
      @NotNull UUID memberId, @NotNull UUID loanerId, @NotNull LoanerRequestDto dto) {
    Ship loaner = updateLoaner(memberId, loanerId, dto);
    adminNotifier.shipChanged(memberId, HangarChangeCode.UPDATED, loaner);
    return loaner;
  }
}
