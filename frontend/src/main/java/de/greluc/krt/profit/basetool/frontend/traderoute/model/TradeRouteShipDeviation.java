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

package de.greluc.krt.profit.basetool.frontend.traderoute.model;

import de.greluc.krt.profit.basetool.frontend.kernel.model.DtoMirror;
import java.util.Set;
import java.util.UUID;

/**
 * Frontend mirror of the backend {@code TradeRouteShipDeviation}: what became of one ship of a
 * stored route (REQ-TRADE-084, REQ-TRADE-085).
 *
 * @param ship the position of the ship
 * @param kinds what is different
 * @param plannedScuBefore the hold it was planned with
 * @param plannedScuNow the hold it plans with today, or {@code null} when it cannot fly the route
 * @param driveItemIdBefore the quantum drive it was planned with, or {@code null} when unknown
 * @param driveItemIdNow its quantum drive today, or {@code null} when unknown
 */
@DtoMirror
public record TradeRouteShipDeviation(
    int ship,
    Set<String> kinds,
    int plannedScuBefore,
    Integer plannedScuNow,
    UUID driveItemIdBefore,
    UUID driveItemIdNow) {}
