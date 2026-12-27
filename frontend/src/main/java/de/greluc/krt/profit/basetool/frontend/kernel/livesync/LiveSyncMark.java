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

package de.greluc.krt.profit.basetool.frontend.kernel.livesync;

import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * A point in the life of one frontend instance: from when a state a page shows is (REQ-FE-015).
 *
 * <p>Marks of the same instance are ordered by their ticks; marks of different instances cannot be
 * compared.
 *
 * @param instance the instance's random identifier, new at every start
 * @param ticks microseconds of the instance's monotonic clock, counted from a random number
 */
record LiveSyncMark(@NotNull String instance, long ticks) {

  /** The wire form: 16 hexadecimal digits, a dot, and ticks a JavaScript number holds exactly. */
  private static final Pattern WIRE = Pattern.compile("([0-9a-f]{16})\\.(\\d{1,15})");

  /**
   * Reads a mark a page sent back.
   *
   * @param raw the wire form
   * @return the mark, or {@code null} when the text is none
   */
  @Nullable
  static LiveSyncMark parse(@NotNull String raw) {
    Matcher matcher = WIRE.matcher(raw);
    return matcher.matches()
        ? new LiveSyncMark(matcher.group(1), Long.parseLong(matcher.group(2)))
        : null;
  }

  /**
   * Writes the mark as pages carry it.
   *
   * @return the wire form
   */
  @NotNull
  String wire() {
    return instance + '.' + ticks;
  }
}
