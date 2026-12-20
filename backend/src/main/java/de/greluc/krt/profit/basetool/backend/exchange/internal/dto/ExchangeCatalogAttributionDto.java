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

package de.greluc.krt.profit.basetool.backend.exchange.internal.dto;

import org.jetbrains.annotations.NotNull;

/**
 * The credit and terms of one source a catalogue snapshot carries values of, in the shape of {@code
 * attribution.schema.json} (REQ-CATX-009).
 *
 * @param source {@code P4K} or {@code SC_WIKI}
 * @param credit the credit line
 * @param url where the source and its terms are described
 * @param license the licence name or the URL of the terms
 */
public record ExchangeCatalogAttributionDto(
    @NotNull String source, @NotNull String credit, @NotNull String url, @NotNull String license) {}
