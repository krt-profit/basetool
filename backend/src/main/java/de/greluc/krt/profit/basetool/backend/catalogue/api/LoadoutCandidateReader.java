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

import de.greluc.krt.profit.basetool.backend.kernel.NotFoundException;
import java.util.List;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.Unmodifiable;

/** Reads what a member can choose for a loadout (REQ-P4K-103, REQ-LOADOUT-028). */
public interface LoadoutCandidateReader {

  /**
   * Judges the items a port might take: every item a new reference may take whose type the port
   * names, and the port's factory occupant, a retired one included.
   *
   * @param shipTypeId the ship type
   * @param path the port's path, compared ignoring case
   * @param mountedItemId the item mounted at the port above, whose own ports count, or {@code null}
   *     for the factory one
   * @return the items the fit rule does not refuse, the factory occupant first, then those that fit
   *     before those it cannot verify, each by name
   * @throws NotFoundException when the ship type or the port does not exist
   */
  @NotNull
  @Unmodifiable
  List<LoadoutCandidate> candidates(
      @NotNull UUID shipTypeId, @NotNull String path, @Nullable UUID mountedItemId);

  /**
   * Reads the paints of a ship type a new reference may take.
   *
   * @param shipTypeId the ship type
   * @return the paints by name
   */
  @NotNull
  @Unmodifiable
  List<LoadoutItem> paints(@NotNull UUID shipTypeId);
}
