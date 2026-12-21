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
 * One contract scenario of the catalogue domain {@code contract-scenarios} in the member variant
 * (REQ-CATX-022): its identity and every reward tier.
 *
 * @param bt the Basetool id
 * @param guid the P4K GUID
 * @param retired why the P4K retired the row, or {@code null}
 * @param visibleInBasetool whether the Basetool shows the row: not retired
 * @param sources the game sources that know the row
 * @param className the record name
 * @param recordPath the record path
 * @param tiers the reward tiers, in order
 * @param corrections the markers of the corrected values the row carries (REQ-CATX-015)
 */
public record ExchangeCatalogContractScenarioDto(
    @NotNull UUID bt,
    @Nullable UUID guid,
    @Nullable ExchangeCatalogRetiredDto retired,
    boolean visibleInBasetool,
    @NotNull @Unmodifiable List<String> sources,
    @Nullable String className,
    @Nullable String recordPath,
    @NotNull @Unmodifiable List<ExchangeCatalogContractScenarioTierDto> tiers,
    @NotNull @Unmodifiable List<ExchangeCatalogCorrectionDto> corrections)
    implements ExchangeCatalogRow {

  /** Copies the lists. */
  public ExchangeCatalogContractScenarioDto {
    sources = List.copyOf(sources);
    tiers = List.copyOf(tiers);
    corrections = List.copyOf(corrections);
  }
}
