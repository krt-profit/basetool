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

package de.greluc.krt.profit.basetool.backend.hangar.api;

import java.util.UUID;
import org.jetbrains.annotations.NotNull;

/**
 * Tells a member's open own hangar pages, „Meine Schiffe" and the admin member hangar, that their
 * ships changed (REQ-FE-015, ADR-0260); the hangar module alone builds that room, so another module
 * that writes a member's ships announces them here.
 */
public interface HangarLiveSync {

  /**
   * Announces a change of the member's ships once the current transaction has committed, or at once
   * outside a transaction; a rolled-back write announces nothing.
   *
   * @param member the member whose hangar changed
   */
  void shipsChanged(@NotNull UUID member);
}
