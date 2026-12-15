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

package de.greluc.krt.profit.basetool.backend.catalogue.internal.correction.scmdb;

/** How one read of scmdb's correction set ended (REQ-P4K-097). */
public enum ScmdbOutcome {

  /** The scmdb index lists a file for the build, and the read stored it as the applied set. */
  READ,

  /** The scmdb index lists the file of the applied set, so the read kept it. */
  UNCHANGED,

  /** The scmdb index lists no file for the build; the applied set stays. */
  NO_FILE_FOR_BUILD,

  /** The read failed in transit or the file did not decode; the applied set stays. */
  FAILED
}
