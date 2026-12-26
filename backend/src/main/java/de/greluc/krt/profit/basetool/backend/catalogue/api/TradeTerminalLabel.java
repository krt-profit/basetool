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
 * What a terminal is called and where it lies.
 *
 * @param name the terminal's name
 * @param placeName its space station, city or outpost, or {@code null} when none is named
 * @param bodyName its moon, else its planet, or {@code null} when none is named
 * @param bodyId the starmap object of that moon or planet, or {@code null} when none the member may
 *     see is linked
 * @param starSystemName its star system, or {@code null} when none is named
 */
public record TradeTerminalLabel(
    @NotNull String name,
    @Nullable String placeName,
    @Nullable String bodyName,
    @Nullable UUID bodyId,
    @Nullable String starSystemName) {}
