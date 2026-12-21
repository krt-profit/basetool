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

package de.greluc.krt.profit.basetool.backend.exchange.internal;

import jakarta.validation.constraints.NotNull;
import java.time.Instant;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;
import org.springframework.validation.annotation.Validated;

/**
 * The catalogue scope transition of {@code catalog/resolve} and {@code catalog/locations}
 * (REQ-CATX-028): until {@code end} a request without the catalogue domain's read scope is still
 * allowed on any other usable capability; from {@code end} on it is refused with {@code 403
 * SCOPE_MISSING}. The ingest gateway reads the same property.
 *
 * @param end the instant the transition ends, ISO-8601 in UTC such as {@code 2027-03-21T00:00:00Z}
 */
@Validated
@ConfigurationProperties(prefix = "app.exchange.scope-transition")
public record ExchangeScopeTransitionProperties(
    @NotNull @DefaultValue("2027-03-21T00:00:00Z") Instant end) {}
