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

import de.greluc.krt.profit.basetool.frontend.kernel.model.BackendEnumAsString;
import de.greluc.krt.profit.basetool.frontend.kernel.model.DtoMirror;
import java.util.UUID;

/**
 * Frontend mirror of the backend {@code TradeLoadingAdvice}.
 *
 * @param shipNumber the ship's one-based position in the convoy
 * @param commodityId the affected commodity, null for the ship as a whole
 * @param concern what to check before flying
 * @param plannedScu the planned SCU if the quantity is in doubt
 * @param wholeScu the greatest whole-box quantity at most that large
 */
@DtoMirror
public record TradeLoadingAdvice(
    int shipNumber,
    UUID commodityId,
    @BackendEnumAsString String concern,
    Integer plannedScu,
    Integer wholeScu) {}
