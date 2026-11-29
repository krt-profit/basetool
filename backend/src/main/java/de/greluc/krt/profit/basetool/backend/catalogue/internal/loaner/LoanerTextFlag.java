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

/**
 * Why a text is confirmed only on its own, never in a confirmation by selection (REQ-HANGAR-028).
 */
public enum LoanerTextFlag {

  /** The text names several ships at once (a comma, "+", "&amp;", "/", "and" or "Variants"). */
  GROUPED,

  /** The matching proposes no ship type for the open text. */
  NO_PROPOSAL
}
