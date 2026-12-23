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
 * One end of a jump tunnel: the gateway orbit and the star system it lies in (REQ-TRADE-028).
 *
 * @param orbitId the local id of the gateway orbit
 * @param orbitName the orbit's UEX name
 * @param starSystemId the local id of the system the gateway lies in
 * @param starSystemName that system's name
 */
public record JumpGateway(
    @NotNull UUID orbitId,
    @NotNull String orbitName,
    @NotNull UUID starSystemId,
    @NotNull String starSystemName) {}
