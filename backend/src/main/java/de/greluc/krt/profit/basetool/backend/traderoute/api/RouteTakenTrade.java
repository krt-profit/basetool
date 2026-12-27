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

package de.greluc.krt.profit.basetool.backend.traderoute.api;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import java.util.UUID;

/**
 * An alternative a member takes at a stop (REQ-TRADE-060).
 *
 * @param commodityId the commodity
 * @param buyStop the position of the stop it is bought at, counted from zero
 * @param sellStop the position of the later stop it is sold at, a round trip's return included
 * @param scu how much all ships take together
 */
public record RouteTakenTrade(
    @NotNull UUID commodityId, @Min(0) int buyStop, @Min(1) int sellStop, @Min(1) int scu) {}
