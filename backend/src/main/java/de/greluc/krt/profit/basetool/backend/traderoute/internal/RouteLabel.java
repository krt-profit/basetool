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

package de.greluc.krt.profit.basetool.backend.traderoute.internal;

import org.jetbrains.annotations.Nullable;

/** The rules of a stored route's name and note (REQ-TRADE-081). */
public final class RouteLabel {

  /** The longest name, in characters. */
  public static final int MAX_NAME = 80;

  /** The longest note, in characters. */
  public static final int MAX_NOTE = 500;

  private RouteLabel() {}

  /**
   * Strips a name.
   *
   * @param name the name as received
   * @return the stripped name, or {@code null} when none was sent
   */
  @Nullable
  public static String name(@Nullable String name) {
    return name == null ? null : name.strip();
  }

  /**
   * Strips a note and turns a blank one into none.
   *
   * @param note the note as received
   * @return the stripped note, or {@code null} without one
   */
  @Nullable
  public static String note(@Nullable String note) {
    return note == null || note.isBlank() ? null : note.strip();
  }
}
