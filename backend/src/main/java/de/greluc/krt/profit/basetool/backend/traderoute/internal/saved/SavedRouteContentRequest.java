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

package de.greluc.krt.profit.basetool.backend.traderoute.internal.saved;

import com.fasterxml.jackson.annotation.JsonAnySetter;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteBase;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.Map;
import org.jetbrains.annotations.Nullable;

/**
 * Replaces the request, the stops and the snapshot of a saved route by those of a computed one
 * (REQ-TRADE-106).
 *
 * @param source the job and the route in it
 * @param contentVersion the counter the caller last saw; a stale one is a 409
 * @param unknown the fields nobody asked for
 */
public record SavedRouteContentRequest(
    @NotNull @Valid RouteBase source,
    @NotNull @Min(0) Long contentVersion,
    @JsonAnySetter @Schema(hidden = true) @Nullable @Size(max = 0) Map<String, Object> unknown) {}
