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

import java.util.List;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.Unmodifiable;

/**
 * Read DTO of one faction in the unit overview, with every scope it shows (REQ-REP-007).
 *
 * @param id the {@code faction_reputation.id}
 * @param name the English faction name, a game text
 * @param nameDe the German faction name, or {@code null} while the game localises none
 * @param scopes the faction's scopes, in the catalogue's order
 */
public record ReputationUnitFactionDto(
    @NotNull UUID id,
    @NotNull String name,
    @Nullable String nameDe,
    @NotNull @Unmodifiable List<ReputationUnitScopeDto> scopes) {}
