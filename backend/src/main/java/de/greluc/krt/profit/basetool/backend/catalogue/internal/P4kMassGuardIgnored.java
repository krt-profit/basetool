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

/** Why the admin's mass-guard box did not count in an APPLY, or not everywhere (REQ-P4K-012). */
public enum P4kMassGuardIgnored {

  /** A run was applied after the preview was computed, so its numbers no longer hold. */
  PREVIEW_OUTDATED,

  /** The result of the applied preview is gone or cannot be read. */
  PREVIEW_UNREADABLE,

  /** A named kind or table would lose more rows than the preview showed, so it stays held. */
  REMOVAL_GREW
}
