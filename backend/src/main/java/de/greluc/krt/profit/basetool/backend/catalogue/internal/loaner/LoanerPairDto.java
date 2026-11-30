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

import java.util.List;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.Unmodifiable;

/**
 * One pair of a granting type on the tab „Paare" (REQ-HANGAR-040): its loaner, where it comes from,
 * the administrator's setting and what the page flags.
 *
 * @param loanerType the loaner type
 * @param source „Artikel", „Eigener Eintrag" or „Abgeschaltet"
 * @param setting the administrator's setting
 * @param version the pair's own counter, {@code null} while it was never set
 * @param grants whether the pair grants now: it is effective and meets the grant rule
 * @param flags what the page flags, in declaration order; empty for none
 */
public record LoanerPairDto(
    @NotNull LoanerTypeDto loanerType,
    @NotNull LoanerPairSource source,
    @NotNull LoanerPairSetting setting,
    @Nullable Long version,
    boolean grants,
    @NotNull @Unmodifiable List<LoanerPairFlag> flags) {

  /**
   * Copies the flags so the pair stays immutable.
   *
   * @param loanerType the loaner type
   * @param source where the pair comes from
   * @param setting the administrator's setting
   * @param version the pair's own counter, or {@code null}
   * @param grants whether the pair grants now
   * @param flags what the page flags
   */
  public LoanerPairDto {
    flags = List.copyOf(flags);
  }
}
