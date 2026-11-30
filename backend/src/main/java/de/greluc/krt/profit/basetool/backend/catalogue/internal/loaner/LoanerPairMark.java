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

import org.jetbrains.annotations.NotNull;

/**
 * Where a pair of the column „Loaner" on {@code /ship-data} comes from, as an administrator sees it
 * (REQ-ADMIN-001): the source of the tab „Paare", and a pair in force that grants nothing rests.
 */
public enum LoanerPairMark {

  /** „Artikel": the applied revision names the pair, and it grants. */
  ARTICLE,

  /** „eigener Eintrag": an administrator's *Grant*, and it grants. */
  OWN_ENTRY,

  /** „abgeschaltet": an administrator's *Do not grant*. */
  SWITCHED_OFF,

  /** „ruht": a pair in force whose types no longer meet the grant rule. */
  RESTING;

  /**
   * Marks one pair of the tab „Paare".
   *
   * @param pair the pair as the tab lists it, with its setting and flags
   * @return its mark
   */
  static @NotNull LoanerPairMark of(@NotNull LoanerPairDto pair) {
    return switch (pair.source()) {
      case ARTICLE -> pair.grants() ? ARTICLE : RESTING;
      case OWN_ENTRY -> pair.grants() ? OWN_ENTRY : RESTING;
      case SWITCHED_OFF -> SWITCHED_OFF;
    };
  }
}
