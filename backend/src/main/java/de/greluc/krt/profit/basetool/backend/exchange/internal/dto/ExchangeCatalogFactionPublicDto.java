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
 * One faction reputation of the catalogue domain {@code factions} in the public variant
 * (REQ-CATX-023): each value when attested as unencrypted, else {@code null} or empty; no display
 * name.
 *
 * @param bt the Basetool id
 * @param guid the P4K GUID
 * @param retired {@code P4K_DELETED} with its time, or {@code null}
 * @param className the record name
 * @param recordName the record's own name
 * @param lawful whether the faction is lawful
 * @param npc whether the faction is one of non-player characters
 * @param contextGuid the GUID of the faction's reputation context
 * @param hostility the standing from which the faction turns hostile
 * @param allied the standing from which the faction counts a player as allied
 * @param allies the allied faction reputations
 * @param enemies the enemy faction reputations
 * @param earnedScopeGuids the scopes released contracts grant the faction's reputation in
 * @param scopes the scopes of the faction's context
 * @param perkLists the perk lists the faction rewards from
 * @param gameFactions the game factions the faction reputation rates
 * @param corrections the markers of the corrected values the row carries (REQ-CATX-015)
 */
public record ExchangeCatalogFactionPublicDto(
    @NotNull UUID bt,
    @Nullable UUID guid,
    @Nullable ExchangeCatalogRetiredDto retired,
    @Nullable String className,
    @Nullable String recordName,
    @Nullable Boolean lawful,
    @Nullable Boolean npc,
    @Nullable UUID contextGuid,
    @Nullable ExchangeCatalogFactionStandingRuleDto hostility,
    @Nullable ExchangeCatalogFactionStandingRuleDto allied,
    @NotNull @Unmodifiable List<ExchangeCatalogFactionLinkDto> allies,
    @NotNull @Unmodifiable List<ExchangeCatalogFactionLinkDto> enemies,
    @NotNull @Unmodifiable List<UUID> earnedScopeGuids,
    @NotNull @Unmodifiable List<ExchangeCatalogFactionScopePublicDto> scopes,
    @NotNull @Unmodifiable List<ExchangeCatalogFactionPerkListPublicDto> perkLists,
    @NotNull @Unmodifiable List<ExchangeCatalogGameFactionPublicDto> gameFactions,
    @NotNull @Unmodifiable List<ExchangeCatalogCorrectionPublicDto> corrections)
    implements ExchangeCatalogRow {

  /** Copies the lists. */
  public ExchangeCatalogFactionPublicDto {
    allies = List.copyOf(allies);
    enemies = List.copyOf(enemies);
    earnedScopeGuids = List.copyOf(earnedScopeGuids);
    scopes = List.copyOf(scopes);
    perkLists = List.copyOf(perkLists);
    gameFactions = List.copyOf(gameFactions);
    corrections = List.copyOf(corrections);
  }
}
