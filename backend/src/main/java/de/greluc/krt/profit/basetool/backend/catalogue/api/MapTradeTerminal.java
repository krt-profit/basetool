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

import java.util.List;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.Unmodifiable;

/**
 * A commodity terminal with what it trades (REQ-MAP-017).
 *
 * @param id the terminal
 * @param name its name
 * @param autoLoad whether it loads ships itself
 * @param loadingDock whether it has a loading dock
 * @param freightElevator whether it has a freight elevator
 * @param largestBox the largest box it handles in SCU, or {@code null} when unknown
 * @param offers its commodities by name
 */
public record MapTradeTerminal(
    @NotNull UUID id,
    @NotNull String name,
    boolean autoLoad,
    boolean loadingDock,
    boolean freightElevator,
    @Nullable Integer largestBox,
    @NotNull @Unmodifiable List<MapCommodityOffer> offers) {}
