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

package de.greluc.krt.profit.basetool.backend.exchange.internal;

import lombok.Getter;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;

/** A read route of the hangar on the exchange; the {@code route} label of its metric. */
@RequiredArgsConstructor
public enum HangarExchangeReadRoute {

  /** The snapshot and the change feed of the member's own ships. */
  SHIPS("ships"),

  /** The snapshot and the change feed of the member's loaners (REQ-XCH-058). */
  LOANERS("loaners"),

  /** The snapshot and the change feed of the member's loadouts (REQ-LXCH-003). */
  LOADOUTS("loadouts"),

  /** One of the member's loadouts, resolved (REQ-LXCH-004). */
  LOADOUT_RESOLVED("loadout_resolved"),

  /** The private notes of one of the member's loadouts (REQ-LXCH-007). */
  LOADOUT_NOTES("loadout_notes"),

  /** The content of a loadout a share code opened (REQ-LXCH-009). */
  LOADOUT_SHARED("loadout_shared"),

  /** The loaner matrix, the same for every member (REQ-XCH-059). */
  LOANER_MATRIX("loaner_matrix");

  /** The metric label value. */
  @Getter @NotNull private final String tag;
}
