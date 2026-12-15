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

package de.greluc.krt.profit.basetool.backend.reputation.internal;

import java.util.UUID;
import org.jetbrains.annotations.NotNull;

/**
 * A stored standing reduced to its ids, the row the unit overview counts (REQ-REP-007).
 *
 * @param userId the member, an {@code app_user.id}
 * @param factionId the faction, a {@code faction_reputation.id}
 * @param scopeId the scope, a {@code reputation_scope.id}
 * @param standingId the standing the member holds, a {@code reputation_standing.id}
 */
public record MemberReputationHolding(
    @NotNull UUID userId,
    @NotNull UUID factionId,
    @NotNull UUID scopeId,
    @NotNull UUID standingId) {}
