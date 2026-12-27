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

/**
 * A text that names a stored row, which a later step of the run reads off it (REQ-P4K-007); a
 * blueprint's class name is its SC Wiki key, a manufacturer's its abbreviation.
 */
enum P4kRowKey {

  /** The key of the class-name step. */
  CLASS_NAME,

  /** The key of the name step. */
  NAME,

  /** The record path, which no match step reads. */
  RECORD_PATH
}
