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
 * A perk list of a faction in the public variant (REQ-CATX-023): its class name when attested as
 * unencrypted, and the perks attested as unencrypted.
 *
 * @param guid the list's GUID
 * @param className the record name
 * @param perks the perks, in the list's order
 */
public record ExchangeCatalogFactionPerkListPublicDto(
    @NotNull UUID guid,
    @Nullable String className,
    @NotNull @Unmodifiable List<ExchangeCatalogFactionPerkPublicDto> perks) {

  /** Copies the lists. */
  public ExchangeCatalogFactionPerkListPublicDto {
    perks = List.copyOf(perks);
  }
}
