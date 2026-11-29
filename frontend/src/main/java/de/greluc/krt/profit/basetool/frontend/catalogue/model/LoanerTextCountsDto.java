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

package de.greluc.krt.profit.basetool.frontend.catalogue.model;

import de.greluc.krt.profit.basetool.frontend.kernel.model.DtoMirror;

/**
 * Frontend mirror of the texts per state of the tab „Texte" (REQ-HANGAR-029).
 *
 * @param open the texts not yet confirmed or ignored
 * @param confirmed the confirmed texts that do not rest
 * @param ignored the texts set to ignore
 * @param resting the confirmed loaner texts that rest
 */
@DtoMirror
public record LoanerTextCountsDto(long open, long confirmed, long ignored, long resting) {

  /** The counts shown when the backend is unreachable. */
  public static final LoanerTextCountsDto NONE = new LoanerTextCountsDto(0, 0, 0, 0);

  /**
   * Adds the states up for the filter's „Alle".
   *
   * @return every text
   */
  public long total() {
    return open + confirmed + ignored + resting;
  }
}
