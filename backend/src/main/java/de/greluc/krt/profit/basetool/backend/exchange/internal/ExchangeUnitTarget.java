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

import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeOrgUnitChoice;
import java.util.Set;
import java.util.UUID;
import org.jetbrains.annotations.Contract;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * The org unit a ship upsert or a loaner update names (REQ-XCH-017, REQ-XCH-060).
 *
 * @param orgUnitId the unit, or {@code null} for none or for an id that is no unit id
 * @param valid whether the client's id is a unit id or {@code null}
 */
record ExchangeUnitTarget(@Nullable UUID orgUnitId, boolean valid) {

  /**
   * Reads the org unit an op names.
   *
   * @param choice the op's unit field, or {@code null} when the op leaves it out
   * @return the target, or {@code null} when the op leaves the unit out
   */
  @Contract("null -> null")
  static @Nullable ExchangeUnitTarget of(@Nullable ExchangeOrgUnitChoice choice) {
    if (choice == null) {
      return null;
    }
    String raw = choice.orgUnitId();
    if (raw == null) {
      return new ExchangeUnitTarget(null, true);
    }
    UUID orgUnitId = ExchangeIds.parse(raw);
    return new ExchangeUnitTarget(orgUnitId, orgUnitId != null);
  }

  /**
   * Whether an op's org unit may own one of the member's ships or loaners.
   *
   * @param unit the unit the op names, or {@code null} when it names none
   * @param memberships the member's direct org-unit memberships
   * @return {@code true} when the op names no unit, names none, or names one of the memberships
   */
  static boolean allowed(@Nullable ExchangeUnitTarget unit, @NotNull Set<UUID> memberships) {
    if (unit == null) {
      return true;
    }
    UUID orgUnitId = unit.orgUnitId();
    return unit.valid() && (orgUnitId == null || memberships.contains(orgUnitId));
  }
}
