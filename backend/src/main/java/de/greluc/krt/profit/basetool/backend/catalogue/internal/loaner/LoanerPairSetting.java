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
 * The administrator's setting of one loaner pair "granting type → loaner type" (REQ-HANGAR-038),
 * keyed on ship types, so it holds across rewordings, revisions and rollbacks.
 */
public enum LoanerPairSetting {

  /** The applied revision decides. */
  AUTOMATIC,

  /** An entry of the administrator's own: the pair grants although the article does not name it. */
  GRANT,

  /** An article pair switched off: the pair grants nothing although the article names it. */
  DO_NOT_GRANT;

  /**
   * Whether the setting overrules the article.
   *
   * @return {@code true} for {@link #GRANT} and {@link #DO_NOT_GRANT}
   */
  boolean overrides() {
    return this != AUTOMATIC;
  }
}
