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
 * The default loadout of a ship type in the public variant, in the shape of {@code
 * catalog-loadouts.schema.json#/$defs/public}: only the ports the unencrypted game data attests
 * (REQ-CATX-002, REQ-CATX-025).
 *
 * @param bt the ship type's Basetool id
 * @param guid the ship type's P4K GUID, or {@code null}
 * @param retired the P4K deletion of the ship type, or {@code null}
 * @param ports the attested ports of the loadout, ordered by path, without their flags
 * @param corrections the markers of the corrected values the row carries; a loadout has none
 */
public record ExchangeCatalogShipLoadoutPublicDto(
    @NotNull UUID bt,
    @Nullable UUID guid,
    @Nullable ExchangeCatalogRetiredDto retired,
    @NotNull @Unmodifiable List<ExchangeCatalogLoadoutPortPublicDto> ports,
    @NotNull @Unmodifiable List<ExchangeCatalogCorrectionPublicDto> corrections)
    implements ExchangeCatalogRow {

  /** Copies the lists. */
  public ExchangeCatalogShipLoadoutPublicDto {
    ports = List.copyOf(ports);
    corrections = List.copyOf(corrections);
  }
}
