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

package de.greluc.krt.profit.basetool.backend.catalogue.api;

import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * One standing on a scope's ladder (REQ-REP-001).
 *
 * @param id the {@code reputation_standing.id}
 * @param p4kUuid the standing's P4K GUID
 * @param name the English rank name, a game text
 * @param nameDe the German rank name, a game text, or {@code null} while the game localises none
 * @param gated whether a player needs a gate mission to pass beyond the standing
 */
public record ReputationLadderStep(
    @NotNull UUID id,
    @NotNull UUID p4kUuid,
    @NotNull String name,
    @Nullable String nameDe,
    boolean gated) {}
