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
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.Unmodifiable;

/**
 * The default loadout of a ship type in the member variant, in the shape of {@code
 * catalog-loadouts.schema.json#/$defs/member} (REQ-CATX-025).
 *
 * @param bt the ship type's Basetool id
 * @param guid the ship type's P4K GUID, or {@code null}
 * @param retired why the leading source retired the ship type, or {@code null}
 * @param visibleInBasetool whether the Basetool shows the ship type: shown and not retired
 * @param sources the game sources that know the ship type, {@code UNKNOWN} alone when none does
 * @param ports every port of the loadout, ordered by path
 * @param corrections the markers of the corrected values the row carries; a loadout has none
 */
public record ExchangeCatalogShipLoadoutDto(
    @NotNull UUID bt,
    @Nullable UUID guid,
    @Nullable ExchangeCatalogRetiredDto retired,
    boolean visibleInBasetool,
    @NotNull @Unmodifiable List<String> sources,
    @NotNull @Unmodifiable List<ExchangeCatalogLoadoutPortDto> ports,
    @NotNull @Unmodifiable List<ExchangeCatalogCorrectionDto> corrections)
    implements ExchangeCatalogRow {

  /** Copies the lists. */
  public ExchangeCatalogShipLoadoutDto {
    sources = List.copyOf(sources);
    ports = List.copyOf(ports);
    corrections = List.copyOf(corrections);
  }
}
