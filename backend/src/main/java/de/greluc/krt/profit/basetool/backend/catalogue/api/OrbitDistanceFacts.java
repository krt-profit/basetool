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

/**
 * The distance UEX lists from one orbit to another (REQ-TRADE-010); the opposite direction is a
 * distance of its own.
 *
 * @param originOrbitId the orbit it starts from
 * @param destinationOrbitId the orbit it leads to
 * @param distanceGm the distance in whole gigametres
 */
public record OrbitDistanceFacts(
    @NotNull UUID originOrbitId, @NotNull UUID destinationOrbitId, int distanceGm) {}
