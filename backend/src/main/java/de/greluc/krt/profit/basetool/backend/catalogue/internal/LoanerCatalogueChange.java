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

import java.util.Set;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Unmodifiable;

/**
 * What a catalogue trigger changed for the loaners since its start or its last settlement
 * (REQ-HANGAR-013, REQ-HANGAR-040, ADR-0421 amendments 2 and 3).
 *
 * @param regranted the concept types whose loaners differ, or that became or stopped being a
 *     concept ship; every concept type when the start is unknown
 * @param shownChanged whether anything the loaner pages show from the catalogue changed: the
 *     grants, or a ship type's name, P4K GUID or retirement; always when the start is unknown
 */
record LoanerCatalogueChange(@NotNull @Unmodifiable Set<UUID> regranted, boolean shownChanged) {

  /**
   * Copies the regranted types so the change stays immutable.
   *
   * @param regranted the regranted concept types
   * @param shownChanged whether anything the loaner pages show from the catalogue changed
   */
  LoanerCatalogueChange {
    regranted = Set.copyOf(regranted);
  }
}
