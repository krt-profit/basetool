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
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.Unmodifiable;

/**
 * One text of the loaner matrix with its mapping, as the page „Loaner-Matrix" lists it
 * (REQ-HANGAR-027…029).
 *
 * @param id the text
 * @param version the text's own optimistic counter, echoed by every write
 * @param kind the cell the text comes from
 * @param text the text as the article writes it, plain
 * @param status the shown state
 * @param shipTypes the ship types the text maps to, by name; empty unless it is confirmed
 * @param proposal the ship type the matching proposes for an open text, or {@code null}
 * @param proposalSource where the proposal comes from, or {@code null} without one
 * @param flag why the text is confirmed only on its own, or {@code null}
 */
public record LoanerMatrixTextDto(
    @NotNull UUID id,
    long version,
    @NotNull LoanerTextKind kind,
    @NotNull String text,
    @NotNull LoanerTextStatus status,
    @NotNull @Unmodifiable List<LoanerMappedShipTypeDto> shipTypes,
    @Nullable LoanerMappedShipTypeDto proposal,
    @Nullable LoanerProposalSource proposalSource,
    @Nullable LoanerTextFlag flag) {

  /**
   * Copies the ship types so the text stays immutable.
   *
   * @param id the text
   * @param version the text's own optimistic counter
   * @param kind the cell the text comes from
   * @param text the text as the article writes it
   * @param status the shown state
   * @param shipTypes the ship types the text maps to
   * @param proposal the proposed ship type, or {@code null}
   * @param proposalSource where the proposal comes from, or {@code null}
   * @param flag why the text is confirmed only on its own, or {@code null}
   */
  public LoanerMatrixTextDto {
    shipTypes = List.copyOf(shipTypes);
  }
}
