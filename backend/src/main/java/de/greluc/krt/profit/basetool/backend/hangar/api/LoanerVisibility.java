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

package de.greluc.krt.profit.basetool.backend.hangar.api;

import org.jetbrains.annotations.Nullable;

/**
 * Which entries the lists of „Meine Schiffe" and the admin member hangar read by the hide marks
 * (REQ-HANGAR-044): the switch „Ausgeblendete Loaner zeigen" and the count beside it.
 */
public enum LoanerVisibility {
  /** The own ships and the shown loaners, the lists' default. */
  SHOWN,
  /** The hidden loaners only, the count beside the switch. */
  HIDDEN,
  /** Every entry, the hidden loaners included, while the switch shows them. */
  ALL;

  /**
   * Returns the flag the list query filters the hidden loaners on.
   *
   * @return {@code false} to leave them out, {@code true} to list them only, {@code null} to list
   *     every entry
   */
  public @Nullable Boolean hidden() {
    return switch (this) {
      case SHOWN -> Boolean.FALSE;
      case HIDDEN -> Boolean.TRUE;
      case ALL -> null;
    };
  }
}
