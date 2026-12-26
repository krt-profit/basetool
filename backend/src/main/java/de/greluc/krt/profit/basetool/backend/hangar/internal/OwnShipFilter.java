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

package de.greluc.krt.profit.basetool.backend.hangar.internal;

import de.greluc.krt.profit.basetool.backend.hangar.api.LoanerVisibility;
import de.greluc.krt.profit.basetool.backend.hangar.api.ShipKind;
import de.greluc.krt.profit.basetool.backend.hangar.api.ShipOrigin;
import java.util.UUID;
import org.jetbrains.annotations.Nullable;

/**
 * The filters of a member's hangar list, combined as AND, each {@code null} when it does not
 * filter.
 *
 * @param search the ship-type or manufacturer name fragment; blank means no filter (REQ-HANGAR-002)
 * @param fitted the fitted state to list (REQ-HANGAR-002)
 * @param origin the effective origin to list (REQ-HANGAR-017)
 * @param kind the kind of entry to list, {@code null} for the own ships and the loaners
 *     (REQ-HANGAR-042)
 * @param visibility which entries the hide marks let through, {@code null} for the own ships and
 *     the shown loaners (REQ-HANGAR-044)
 * @param locationId the storage place the entries lie at (REQ-HANGAR-045)
 */
public record OwnShipFilter(
    @Nullable String search,
    @Nullable Boolean fitted,
    @Nullable ShipOrigin origin,
    @Nullable ShipKind kind,
    @Nullable LoanerVisibility visibility,
    @Nullable UUID locationId) {}
