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

package de.greluc.krt.profit.basetool.backend.exchange.internal.catalog;

import java.util.Locale;
import org.jetbrains.annotations.NotNull;

/**
 * The two variants every catalogue domain is built in; the constant names are the JSON values
 * (REQ-CATX-002).
 */
public enum ExchangeCatalogVariant {

  /** Only values the unencrypted game data attests, of rows no admin hid. */
  PUBLIC,

  /** Every row and every value a member may read. */
  MEMBER;

  /**
   * Returns the variant's metric tag value.
   *
   * @return the lower-case name
   */
  @NotNull
  public String tag() {
    return name().toLowerCase(Locale.ROOT);
  }
}
