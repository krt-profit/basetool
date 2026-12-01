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

package de.greluc.krt.profit.basetool.backend.catalogue.internal;

import de.greluc.krt.profit.basetool.backend.catalogue.api.ShownShipType;
import java.util.Collection;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Unmodifiable;

/**
 * What the catalogue holds for the loaners at one point of a catalogue trigger (REQ-HANGAR-013,
 * REQ-HANGAR-040, ADR-0421 amendments 2 and 3): the concept-ship grants, and every ship type as the
 * loaner pages show it beside its concept mark. Together with the matrix's own pairs, settings and
 * names, which only the matrix's triggers write, they are all the loaner matrix pages and the
 * column „Loaner" of {@code /ship-data} show.
 *
 * @param grants the loaners every concept ship type grants
 * @param shipTypes every ship type as the pages show it, by id
 */
public record LoanerCatalogueSnapshot(
    @NotNull ConceptShipGrants grants, @NotNull @Unmodifiable Map<UUID, ShownShipType> shipTypes) {

  /** The start of a transaction that cannot tell what it started from: nothing at all. */
  static final LoanerCatalogueSnapshot UNKNOWN =
      new LoanerCatalogueSnapshot(new ConceptShipGrants(Map.of()), Map.of());

  /**
   * Copies the ship types so the snapshot stays immutable.
   *
   * @param grants the loaners every concept ship type grants
   * @param shipTypes every ship type as the pages show it, by id
   */
  public LoanerCatalogueSnapshot {
    shipTypes = Map.copyOf(shipTypes);
  }

  /**
   * Builds the snapshot from the grants and the ship types.
   *
   * @param grants the loaners every concept ship type grants
   * @param shipTypes every ship type as the pages show it
   * @return the snapshot
   */
  static @NotNull LoanerCatalogueSnapshot of(
      @NotNull ConceptShipGrants grants, @NotNull Collection<ShownShipType> shipTypes) {
    return new LoanerCatalogueSnapshot(
        grants,
        shipTypes.stream().collect(Collectors.toMap(ShownShipType::id, Function.identity())));
  }

  /**
   * Compares this snapshot with an earlier one of the same trigger.
   *
   * @param before the earlier snapshot
   * @return the concept types regranted since, and whether anything the pages show changed: the
   *     grants or any ship type as the pages show it
   */
  @NotNull
  LoanerCatalogueChange changeSince(@NotNull LoanerCatalogueSnapshot before) {
    return new LoanerCatalogueChange(grants.changedSince(before.grants), !equals(before));
  }
}
