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
 * Which loaner types ship types grant under the applied loaner matrix revision, read through the
 * current mappings of its texts (REQ-HANGAR-032). Only a concept ship grants, and only a
 * flight-ready game type is granted ({@code LoanerTargets}): a text set to ignore grants nothing,
 * neither does a mapping that rests nor a row of a flight-ready ship. Nothing is granted before the
 * first applied revision.
 */
public interface LoanerGrants {

  /**
   * Lists the pairs the given ship types grant.
   *
   * @param shipTypeIds the ship types asked about, the types of a member's ships for example
   * @return the granted pairs whose ship type is among them, each once
   */
  @NotNull
  @Unmodifiable
  Set<LoanerPair> grantedBy(@NotNull Collection<UUID> shipTypeIds);

  /**
   * Lists the pairs every concept ship grants, the hidden types included: the matrix as members see
   * it on {@code /ship-data}.
   *
   * @return the granted pairs, each once
   */
  @NotNull
  @Unmodifiable
  Set<LoanerPair> grantedByConceptShips();
}
