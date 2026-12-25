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

package de.greluc.krt.profit.basetool.backend.catalogue.api;

/**
 * The known reasons a P4K import job ends {@code FAILED} (REQ-P4K-122). The admin page has a German
 * and an English text for each; any other failure carries its own message.
 */
public enum P4kImportFailure {

  /** The backend stopped while the job was queued or running. */
  INTERRUPTED,

  /** A Wiki or UEX sync held the catalogue lock past the wait limit, so the APPLY did not start. */
  CATALOGUE_LOCKED,

  /** The catalogue's Build is older than that of the last applied run (REQ-P4K-004). */
  OLDER_BUILD,

  /** The last applied run carries the Build and the admin did not override (REQ-P4K-107). */
  SAME_BUILD,

  /** The stored upload is no readable catalogue JSON. */
  UNREADABLE,

  /** The stored upload passes a size limit (REQ-P4K-002). */
  TOO_LARGE,

  /** The stored upload is no complete LIVE catalogue of a format the import reads (REQ-P4K-001). */
  UNSUPPORTED
}
