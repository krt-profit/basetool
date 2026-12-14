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

package de.greluc.krt.profit.basetool.backend.catalogue.internal.correction;

/**
 * Where a correction comes from (REQ-P4K-089); on one address a {@link #CURATOR} correction wins
 * over an {@link #SCMDB} one.
 */
public enum P4kCorrectionSource {

  /** A member holding {@code CATALOGUE_CORRECT} made it, with a reason in German and English. */
  CURATOR,

  /** The scmdb sync made it from an entry of scmdb's data-issues file, its note as the reason. */
  SCMDB
}
