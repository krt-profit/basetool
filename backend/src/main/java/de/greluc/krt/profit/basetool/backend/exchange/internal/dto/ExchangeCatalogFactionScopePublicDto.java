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
 * A reputation scope of a faction's context with its ladder, in the public variant (REQ-CATX-023):
 * each value when attested as unencrypted, else {@code null}.
 *
 * @param guid the scope's GUID
 * @param className the record name
 * @param scopeName the scope's own key
 * @param initialReputation the reputation a player starts with
 * @param reputationCeiling the highest reputation the scope holds
 * @param primary whether the context shows this scope first
 * @param standings the ladder, lowest standing first; empty unless attested
 */
public record ExchangeCatalogFactionScopePublicDto(
    @NotNull UUID guid,
    @Nullable String className,
    @Nullable String scopeName,
    @Nullable Long initialReputation,
    @Nullable Long reputationCeiling,
    @Nullable Boolean primary,
    @NotNull @Unmodifiable List<ExchangeCatalogFactionStandingPublicDto> standings) {

  /** Copies the lists. */
  public ExchangeCatalogFactionScopePublicDto {
    standings = List.copyOf(standings);
  }
}
