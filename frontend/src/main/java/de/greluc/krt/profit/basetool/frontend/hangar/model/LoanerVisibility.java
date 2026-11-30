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

package de.greluc.krt.profit.basetool.frontend.hangar.model;

/**
 * Frontend mirror of the backend {@code LoanerVisibility}: which entries the hangar lists read by
 * the hide marks (REQ-HANGAR-044). Without one, the backend lists the own ships and the shown
 * loaners.
 */
public enum LoanerVisibility {
  /** The hidden loaners only, the count beside the switch „Ausgeblendete Loaner zeigen". */
  HIDDEN,
  /** Every entry, the hidden loaners included, while the switch shows them. */
  ALL
}
