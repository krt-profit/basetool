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

package de.greluc.krt.profit.basetool.backend.catalogue.internal;

/** The key a pledge-dataset entry found its ship type by (REQ-P4K-086), in matching order. */
public enum P4kPledgeMatchKey {

  /** A stored RSI identity of the entry's RSI ship id. */
  RSI_ID,

  /** The entry's slug is the last path segment of the row's UEX store URL. */
  SLUG,

  /** The entry's short store name, with or without the manufacturer word, is the row's name. */
  STORE_NAME
}
