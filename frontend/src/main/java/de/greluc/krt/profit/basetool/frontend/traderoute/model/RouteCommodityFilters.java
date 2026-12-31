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
import de.greluc.krt.profit.basetool.technical.ExactIntegerDeserializer;
import java.util.Set;
import java.util.UUID;
import tools.jackson.databind.annotation.JsonDeserialize;

/**
 * The planner's choice of commodities and limit on simultaneous cargo (REQ-TRADE-025).
 *
 * @param categoryIds the resource groups, subgroups included; empty for all
 * @param includedIds the only commodities to trade, whatever the other settings; empty for no such
 *     limit
 * @param excludedIds the commodities never to trade, whatever the other settings
 * @param illegalAllowed whether illegal commodities may be traded
 * @param warningAllowed whether warning commodities may be traded
 * @param maxDistinctCommodities the most distinct commodities aboard each ship at once, zero for
 *     unlimited
 */
@DtoMirror
public record RouteCommodityFilters(
    Set<UUID> categoryIds,
    Set<UUID> includedIds,
    Set<UUID> excludedIds,
    boolean illegalAllowed,
    boolean warningAllowed,
    @JsonDeserialize(using = ExactIntegerDeserializer.class) Integer maxDistinctCommodities) {}
