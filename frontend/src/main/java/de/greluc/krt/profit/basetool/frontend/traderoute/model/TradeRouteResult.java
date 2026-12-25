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
import java.time.Instant;
import java.util.List;

/**
 * Frontend mirror of the backend {@code TradeRouteResult}: what a route job found. It holds no
 * member data, so members with equal requests share it (REQ-TRADE-040).
 *
 * @param dataVersion the data it was computed on
 * @param dataAt when the prices of that data were last synced, or {@code null} when nobody knows
 *     and for a route shown as it was stored
 * @param routes the routes, the best first; one for an edit, none for a list
 * @param candidates the terminals for a further stop, or {@code null} for any other job
 * @param alternatives what else a stop can load, or {@code null} for any other job
 * @param refusal why the edit could not be made or the opened route not be computed, or {@code
 *     null} when it was
 * @param unknownReference the id of the stored request that names nothing any more, or {@code null}
 *     for any other refusal
 * @param deviations what became of the stored route that was opened, or {@code null} for any other
 *     job (REQ-TRADE-085)
 */
@DtoMirror
public record TradeRouteResult(
    String dataVersion,
    Instant dataAt,
    List<TradeRoute> routes,
    TradeRouteCandidates candidates,
    List<TradeRouteAlternative> alternatives,
    @BackendEnumAsString String refusal,
    UnknownRouteReference unknownReference,
    TradeRouteDeviations deviations) {}
