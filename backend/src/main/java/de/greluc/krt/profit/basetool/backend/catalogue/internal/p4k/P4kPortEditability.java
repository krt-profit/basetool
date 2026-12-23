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

package de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k;

import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;

/**
 * What a loadout port's flags say about swapping its item by hand (REQ-P4K-040): p4kx's {@code
 * mountFlags.editability}.
 */
@RequiredArgsConstructor
public enum P4kPortEditability implements P4kClosedSet {

  /** The flags mark the port {@code editable}. */
  EDITABLE("editable"),

  /** The flags mark the port {@code uneditable}. */
  UNEDITABLE("uneditable"),

  /** The flags hold both marks. */
  CONFLICTING("conflicting"),

  /** The flags hold neither mark. */
  PRESENT_UNMARKED("presentUnmarked");

  /** The value as the catalogue writes it. */
  @NotNull private final String wireValue;

  /**
   * Returns the value as the catalogue writes it.
   *
   * @return the wire value
   */
  @NotNull
  @Override
  public String wireValue() {
    return wireValue;
  }
}
