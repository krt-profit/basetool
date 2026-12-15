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
 * Read DTO of one scope in the unit overview: its whole ladder, lowest first, each step with its
 * holders (REQ-REP-007).
 *
 * @param id the {@code reputation_scope.id}
 * @param name the English scope name, a game text
 * @param nameDe the German scope name, or {@code null} while the game localises none
 * @param standings the ladder, lowest first, every step listed whether or not anybody holds it
 */
public record ReputationUnitScopeDto(
    @NotNull UUID id,
    @NotNull String name,
    @Nullable String nameDe,
    @NotNull @Unmodifiable List<ReputationUnitStandingDto> standings) {}
