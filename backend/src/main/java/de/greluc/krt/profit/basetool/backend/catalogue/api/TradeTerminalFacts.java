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
 * A commodity terminal of the live game with what a trade route asks of a stop (REQ-TRADE-023).
 *
 * @param id the terminal's id
 * @param starSystemId the live star system it lies in, or {@code null} when UEX names none
 * @param placeObjectId the starmap object of its place, or {@code null} when none is linked
 *     (REQ-TRADE-116)
 * @param placeKind the kind of its place
 * @param maxContainerScu the largest box it handles in SCU, or {@code null} when unknown
 * @param autoLoad whether it loads ships itself
 * @param loadingDock whether it has a loading dock
 * @param freightElevator whether it has a freight elevator
 * @param refuelling whether a ship can refuel there; unknown counts as no
 * @param armistice whether its place is an armistice zone, or {@code null} when that is unknown
 * @param monitored whether its place is monitored, or {@code null} when that is unknown
 */
public record TradeTerminalFacts(
    @NotNull UUID id,
    @Nullable UUID starSystemId,
    @Nullable UUID placeObjectId,
    @NotNull TradePlaceKind placeKind,
    @Nullable Integer maxContainerScu,
    boolean autoLoad,
    boolean loadingDock,
    boolean freightElevator,
    boolean refuelling,
    @Nullable Boolean armistice,
    @Nullable Boolean monitored) {}
