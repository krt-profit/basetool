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

/**
 * Who settles the concept marks and loaners a P4K APPLY left for after its commit (REQ-HANGAR-036);
 * the name is the {@code settledBy} detail of {@code CATALOGUE_P4K_LOANERS_SETTLED}.
 */
enum SettledBy {

  /** The APPLY's own follow-up, right after its commit, under the administrator's actor. */
  APPLY,

  /** The daily loaner repair run, for what a failed or lost follow-up left, as the system. */
  REPAIR
}
