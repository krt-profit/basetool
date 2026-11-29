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

package de.greluc.krt.profit.basetool.backend.catalogue.api;

import java.util.Collection;
import java.util.Set;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Unmodifiable;

/**
 * The possible loaner types: every resolved pair of the applied loaner matrix revision, the reading
 * CCU Game applies when it lists loaners as ships (REQ-HANGAR-032). Rows of flight-ready ships are
 * included and hidden types too; the grant rule of {@link LoanerGrants}, resting mappings and the
 * administrators' pair overrides do not apply. It is empty before the first applied revision.
 */
public interface PossibleLoanerTypes {

  /**
   * Lists every resolved pair of the applied revision.
   *
   * @return the pairs, each once
   */
  @NotNull
  @Unmodifiable
  Set<LoanerPair> possibleLoaners();

  /**
   * Lists the resolved pairs of the applied revision whose ship type is among the given ones.
   *
   * @param shipTypeIds the ship types asked about, the types of an import file for example
   * @return the pairs whose ship type is among them, each once
   */
  @NotNull
  @Unmodifiable
  Set<LoanerPair> possibleLoaners(@NotNull Collection<UUID> shipTypeIds);
}
