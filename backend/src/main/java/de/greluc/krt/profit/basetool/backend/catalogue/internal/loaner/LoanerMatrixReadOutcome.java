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

package de.greluc.krt.profit.basetool.backend.catalogue.internal.loaner;

/** What one read of the RSI loaner article came to (REQ-HANGAR-023, REQ-HANGAR-025). */
public enum LoanerMatrixReadOutcome {
  /** The body had a new content hash and was kept as a new revision; the attempt is SUCCESS. */
  NEW_REVISION,
  /** A {@code 304} or the same content hash as the newest revision; the attempt is UNCHANGED. */
  UNCHANGED,
  /** The body broke a shape rule and nothing changed; the attempt is PARTIAL. */
  RESHAPED,
  /** The article could not be read and nothing changed; the attempt is FAILED. */
  FAILED
}
