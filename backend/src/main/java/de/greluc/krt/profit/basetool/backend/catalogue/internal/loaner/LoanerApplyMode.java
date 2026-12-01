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
 * How a kept revision of the loaner matrix came into force, recorded on its application and as the
 * {@code mode} of {@code CATALOGUE_LOANER_REVISION_APPLIED} (REQ-HANGAR-031, REQ-HANGAR-039).
 */
public enum LoanerApplyMode {

  /** Applied by the system once every text was resolved, within the half-rows threshold. */
  AUTOMATIC,

  /**
   * Applied by an administrator although it drops more than half of the applied revision's rows.
   */
  PAST_THRESHOLD,

  /** An earlier kept revision an administrator put in force again. */
  ROLLBACK
}
