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

package de.greluc.krt.profit.basetool.frontend.loadout.model;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * A slot an entry or a note can move to (REQ-LOADOUT-018).
 *
 * @param path the slot's path
 * @param name its name with those of the slots above it
 * @param taken whether an entry stands there
 * @param part the part of that entry, or {@code null} for a slot left empty or without an entry
 * @param noted whether a note stands there
 */
public record MoveTarget(
    @NotNull String path,
    @NotNull String name,
    boolean taken,
    @Nullable String part,
    boolean noted) {}
