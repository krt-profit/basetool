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

package de.greluc.krt.profit.basetool.frontend.catalogue.model;

import de.greluc.krt.profit.basetool.frontend.kernel.model.BackendEnumAsString;
import de.greluc.krt.profit.basetool.frontend.kernel.model.DtoMirror;
import java.util.List;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Frontend mirror of one text of the loaner matrix with its mapping (REQ-HANGAR-027…029).
 *
 * @param id the text
 * @param version the text's own optimistic counter, echoed by every write
 * @param kind {@code SHIP} or {@code LOANER}
 * @param text the text as the article writes it, plain
 * @param status {@code OPEN}, {@code CONFIRMED}, {@code IGNORED} or {@code RESTING}
 * @param shipTypes the ship types the text maps to; empty unless it is confirmed
 * @param proposal the ship type the matching proposes for an open text, or {@code null}
 * @param proposalSource where the proposal comes from, or {@code null}
 * @param flag {@code GROUPED} or {@code NO_PROPOSAL} for a text confirmed only on its own, or
 *     {@code null}
 */
@DtoMirror
public record LoanerMatrixTextDto(
    UUID id,
    long version,
    @BackendEnumAsString String kind,
    String text,
    @BackendEnumAsString String status,
    List<LoanerMappedShipTypeDto> shipTypes,
    @Nullable LoanerMappedShipTypeDto proposal,
    @Nullable @BackendEnumAsString String proposalSource,
    @Nullable @BackendEnumAsString String flag) {

  /**
   * Returns the ship types the type picker starts with: the mapped ones, else the proposal.
   *
   * @return the mapped types of a confirmed text, the proposal of an open one, else none
   */
  public @NotNull List<LoanerMappedShipTypeDto> presetTypes() {
    if (!shipTypes.isEmpty()) {
      return shipTypes;
    }
    return proposal == null ? List.of() : List.of(proposal);
  }
}
