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

package de.greluc.krt.profit.basetool.backend.loadout.internal;

import de.greluc.krt.profit.basetool.backend.kernel.NotFoundException;
import de.greluc.krt.profit.basetool.backend.kernel.RateLimitExceededException;
import de.greluc.krt.profit.basetool.backend.sharing.api.OpenedShare;
import de.greluc.krt.profit.basetool.backend.sharing.api.ShareKind;
import de.greluc.krt.profit.basetool.backend.sharing.api.ShareLookup;
import java.util.Optional;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.springframework.stereotype.Component;

/** Finds the loadout a share code opens. Callers hold a transaction. */
@Component
@RequiredArgsConstructor
class SharedLoadoutOpening {

  /** The one answer for a code or a share that opens no loadout. */
  static final String NOT_FOUND = "Share not found";

  private final ShareLookup lookup;
  private final LoadoutRepository loadouts;
  private final LoadoutShips ships;

  /**
   * Opens a code; every call costs the reader one lookup.
   *
   * @param code the code as typed
   * @param readerId the reader's {@code app_user.id}
   * @return the loadout and its ship
   * @throws NotFoundException when the code opens no loadout; a route's code answers like an
   *     unknown one
   * @throws RateLimitExceededException when the reader's budget is spent
   */
  @NotNull
  SharedLoadout open(@Nullable String code, @NotNull UUID readerId) {
    return of(lookup.open(code, readerId));
  }

  /**
   * Reads what an opened share leads to.
   *
   * @param share the share
   * @return the loadout and its ship
   * @throws NotFoundException when it leads to no loadout
   */
  @NotNull
  SharedLoadout of(@NotNull OpenedShare share) {
    return find(share).orElseThrow(SharedLoadoutOpening::missing);
  }

  /**
   * Reads what an opened share leads to.
   *
   * @param share the share
   * @return the loadout and its ship, or empty for another kind and a loadout that is gone
   */
  @NotNull
  Optional<SharedLoadout> find(@NotNull OpenedShare share) {
    if (share.target().kind() != ShareKind.LOADOUT) {
      return Optional.empty();
    }
    return loadouts
        .findById(share.target().id())
        .flatMap(loadout ->
            ships.shared(loadout).map(ship -> new SharedLoadout(share.code(), loadout, ship)));
  }

  private static @NotNull NotFoundException missing() {
    return new NotFoundException(NOT_FOUND);
  }
}
