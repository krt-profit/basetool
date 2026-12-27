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

import java.util.Set;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Unmodifiable;

/**
 * A part of a catalogue record that says which of its own values the catalogue states but cannot
 * read. A correction that replaces such a value settles it (REQ-P4K-092).
 */
public interface P4kPartlyRead {

  /** The record component of {@link #unread()}. */
  String UNREAD = "unread";

  /**
   * Returns the unread values of the part, without those of the parts below it.
   *
   * @return the names of the record components
   */
  @NotNull
  @Unmodifiable
  Set<String> unread();
}
