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

import java.util.UUID;
import lombok.With;
import org.jetbrains.annotations.Nullable;

/**
 * The filters of one read of a hangar's entries (REQ-HANGAR-002, REQ-HANGAR-017, REQ-HANGAR-042,
 * REQ-HANGAR-044, REQ-HANGAR-045), each {@code null} when it does not filter.
 *
 * <dl>
 *   <dt>{@code fitted}
 *   <dd>the fitted state to list, or {@code null} for both
 *   <dt>{@code origin}
 *   <dd>the origin to list, or {@code null} for every origin
 *   <dt>{@code kind}
 *   <dd>the kind of entry to list, or {@code null} for the own ships and the loaners
 *   <dt>{@code visibility}
 *   <dd>which entries the hide marks let through, or {@code null} for the own ships and the shown
 *       loaners
 *   <dt>{@code locationId}
 *   <dd>the storage place the entries lie at, or {@code null} for every place
 *   <dt>{@code search}
 *   <dd>the ship-type/manufacturer search term, or {@code null} for none
 * </dl>
 */
@With
public record ShipListQuery(
    @Nullable Boolean fitted,
    @Nullable ShipOrigin origin,
    @Nullable HangarEntryKind kind,
    @Nullable LoanerVisibility visibility,
    @Nullable UUID locationId,
    @Nullable String search) {

  /** Every own ship and every shown loaner. */
  public static final ShipListQuery ALL = new ShipListQuery(null, null, null, null, null, null);
}
