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
 * The concept marks a committed P4K APPLY moved and left for its follow-up (REQ-P4K-081,
 * REQ-HANGAR-036). The APPLY's follow-up settles them right after its commit; the daily loaner
 * repair run settles what a failed or lost follow-up left.
 */
public interface PendingConceptMarks {

  /**
   * Settles the pending concept marks, when there are any, in a transaction of its own under the
   * exclusive loaner-grants lock: moves the marks with their consequences, reconciles the affected
   * members' loaners and records {@code CATALOGUE_P4K_LOANERS_SETTLED}. Called outside a
   * transaction.
   *
   * @return whether any mark was pending
   * @throws RuntimeException when the settlement failed; it is counted, and the marks stay pending
   */
  boolean settlePending();
}
