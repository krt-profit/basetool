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
 * What the revision history of the page „Loaner-Matrix" says of a kept revision (REQ-HANGAR-033).
 */
public enum LoanerRevisionState {

  /** The newest revision, never applied, waiting for confirmations or an administrator. */
  WAITING,

  /** The revision in force. */
  APPLIED,

  /** A revision that was in force once. */
  PREVIOUSLY_APPLIED
}
