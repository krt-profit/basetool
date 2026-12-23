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

package de.greluc.krt.profit.basetool.backend.traderoute.internal.edit;

import de.greluc.krt.profit.basetool.backend.traderoute.internal.ResolvedRequest;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * A checked edit.
 *
 * @param request the working request on the current data, scoped to the edit's stops
 * @param inputs what the edit changes
 */
record PreparedEdit(@NotNull ResolvedRequest request, @NotNull EditInputs inputs) {

  @NotNull
  StopSequence sequence() {
    return new StopSequence(inputs.terminalIds(), request.query().roundTrip());
  }

  /** Returns the landing before the appended stop, from which on the cargo is planned anew. */
  int formerLastStop() {
    return Math.max(0, Objects.requireNonNull(inputs.position()) - 1);
  }

  /** Lists the forced terminals that count and are not on the route yet (REQ-TRADE-061). */
  @NotNull
  Set<UUID> missingForced() {
    Set<UUID> missing = new HashSet<>(request.forced());
    inputs.terminalIds().forEach(missing::remove);
    missing.removeAll(request.query().excludedTerminalIds());
    return missing;
  }

  /**
   * Whether a position is that of an appended stop.
   *
   * @param position the position of the new stop
   * @param stops the stops without it
   * @param end the asked end terminal, or {@code null}
   * @return {@code true} behind the last stop, or right before it when it is the end terminal
   */
  static boolean isAppend(int position, @NotNull List<UUID> stops, @Nullable UUID end) {
    boolean ended = !stops.isEmpty() && stops.getLast().equals(end);
    return position == (ended ? stops.size() - 1 : stops.size());
  }
}
