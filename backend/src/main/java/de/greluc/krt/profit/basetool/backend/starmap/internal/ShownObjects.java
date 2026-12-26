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

package de.greluc.krt.profit.basetool.backend.starmap.internal;

import de.greluc.krt.profit.basetool.backend.catalogue.api.MapObjectPresence;
import de.greluc.krt.profit.basetool.backend.catalogue.api.MapPresenceReader;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Unmodifiable;
import org.springframework.stereotype.Component;

/** Tells which objects the starmap shows, drawn or only listed (REQ-MAP-009). */
@Component
@RequiredArgsConstructor
public class ShownObjects {

  private final MapPresenceReader catalogue;

  /**
   * Finds the objects the starmap shows, as the catalogue stands now.
   *
   * @param ids the objects asked for
   * @return those of them it shows; an unknown object is left out like a hidden one
   */
  @NotNull
  @Unmodifiable
  public Set<UUID> among(@NotNull Set<UUID> ids) {
    return catalogue.presenceOf(ids).stream()
        .filter(presence -> MapObjectStanding.of(presence) != null)
        .map(MapObjectPresence::id)
        .collect(Collectors.toUnmodifiableSet());
  }
}
