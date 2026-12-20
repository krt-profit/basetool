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

import java.util.List;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Unmodifiable;

/**
 * One immutable page of a catalogue snapshot version, in the shape of {@code
 * catalog-page.schema.json} (REQ-CATX-005).
 *
 * @param domain the domain's slug
 * @param variant {@code MEMBER} or {@code PUBLIC}
 * @param version the snapshot version
 * @param page the page number, from 1
 * @param pageCount the number of pages of the version
 * @param rows the page's rows, ordered by their Basetool id's text
 */
public record ExchangeCatalogPageDto(
    @NotNull String domain,
    @NotNull String variant,
    long version,
    int page,
    int pageCount,
    @NotNull @Unmodifiable List<? extends ExchangeCatalogRow> rows) {

  /** Copies the rows. */
  public ExchangeCatalogPageDto {
    rows = List.copyOf(rows);
  }
}
