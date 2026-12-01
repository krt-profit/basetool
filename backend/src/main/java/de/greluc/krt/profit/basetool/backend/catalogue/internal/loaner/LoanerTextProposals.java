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

import de.greluc.krt.profit.basetool.backend.catalogue.api.ImportShipMatch;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipType;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipTypeMatcher;
import java.util.List;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Proposes the ship type of an open text through the name matching of the hangar import
 * (REQ-HANGAR-019, REQ-HANGAR-028). A ship text is matched against every ship type, a loaner text
 * only against the flight-ready game types; a name that finds no ship or several proposes none.
 */
final class LoanerTextProposals {

  private final ShipTypeMatcher.ShipTypeIndex shipIndex;
  private final ShipTypeMatcher.ShipTypeIndex loanerIndex;

  /**
   * Holds the two indexes.
   *
   * @param shipIndex every ship type
   * @param loanerIndex the flight-ready game types
   */
  private LoanerTextProposals(
      @NotNull ShipTypeMatcher.ShipTypeIndex shipIndex,
      @NotNull ShipTypeMatcher.ShipTypeIndex loanerIndex) {
    this.shipIndex = shipIndex;
    this.loanerIndex = loanerIndex;
  }

  /**
   * Indexes a snapshot of the ship types.
   *
   * @param shipTypes every ship type, manufacturers reachable
   * @return the proposals over that snapshot
   */
  static @NotNull LoanerTextProposals of(@NotNull List<ShipType> shipTypes) {
    return new LoanerTextProposals(
        ShipTypeMatcher.buildIndex(shipTypes),
        ShipTypeMatcher.buildIndex(shipTypes.stream().filter(LoanerTargets::qualifies).toList()));
  }

  /**
   * Proposes the ship type a text maps to.
   *
   * @param kind the cell the text comes from
   * @param text the text as the article writes it
   * @return the canonical row of the one ship the name finds, or {@code null} when it finds none or
   *     several
   */
  @Nullable
  ShipType proposal(@NotNull LoanerTextKind kind, @NotNull String text) {
    ImportShipMatch match =
        ShipTypeMatcher.resolveImport(
            kind == LoanerTextKind.SHIP ? shipIndex : loanerIndex, text, null);
    ImportShipMatch.Candidate single = match.single();
    return single == null ? null : single.canonical();
  }
}
