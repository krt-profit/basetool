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
 * Where a contract is offered, in the member variant (REQ-CATX-021).
 *
 * @param localityGuids the GUIDs of the mission localities that offer it
 * @param brokerFallback whether the mission broker offers it where nothing else does
 * @param places the starmap objects that offer it
 */
public record ExchangeCatalogContractOfferDto(
    @NotNull @Unmodifiable List<UUID> localityGuids,
    @Nullable Boolean brokerFallback,
    @NotNull @Unmodifiable List<ExchangeCatalogContractPlaceDto> places) {

  /** Copies the lists. */
  public ExchangeCatalogContractOfferDto {
    localityGuids = List.copyOf(localityGuids);
    places = List.copyOf(places);
  }
}
