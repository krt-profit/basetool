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

import de.greluc.krt.profit.basetool.backend.hangar.api.LoanerCommands;
import de.greluc.krt.profit.basetool.backend.hangar.api.Ship;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * The hangar's published loaner writes, delegating to the loaner edit and the hide marks in the
 * caller's transaction (REQ-HANGAR-042, REQ-HANGAR-044).
 */
@Service
@RequiredArgsConstructor
public class HangarLoanerCommands implements LoanerCommands {

  private final HangarLoanerService loanerService;
  private final HangarLoanerVisibility visibility;

  @Override
  @Transactional(propagation = Propagation.MANDATORY)
  public @NotNull Ship updateLoaner(
      @NotNull UUID member,
      @NotNull UUID loanerId,
      @Nullable UUID locationId,
      boolean fitted,
      long version) {
    return loanerService.updateLoaner(
        member, loanerId, new LoanerRequestDto(locationId, fitted, version));
  }

  @Override
  @Transactional(propagation = Propagation.MANDATORY)
  public int setLoanerHidden(@NotNull UUID member, @NotNull UUID loanerId, boolean hidden) {
    return visibility.setHiddenForClient(member, loanerId, hidden);
  }
}
