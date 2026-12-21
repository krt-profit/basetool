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
 * A game faction a faction reputation rates, in the public variant (REQ-CATX-023): each value when
 * attested as unencrypted, else {@code null} or empty; no display name.
 *
 * @param guid the game faction's GUID
 * @param className the record name
 * @param factionType the faction type as the game names it
 * @param defaultReaction the reaction to a stranger as the game names it
 * @param ableToArrest whether the faction may arrest a player
 * @param policesLawfulTrespass whether it acts on trespass in lawful space
 * @param policesCriminality whether it acts on a player's crime status
 * @param noLegalRights whether its members have no legal rights
 * @param allyGuids the allied game factions' GUIDs
 * @param enemyGuids the enemy game factions' GUIDs
 * @param friendlyFire the friendly-fire overrides
 */
public record ExchangeCatalogGameFactionPublicDto(
    @NotNull UUID guid,
    @Nullable String className,
    @Nullable String factionType,
    @Nullable String defaultReaction,
    @Nullable Boolean ableToArrest,
    @Nullable Boolean policesLawfulTrespass,
    @Nullable Boolean policesCriminality,
    @Nullable Boolean noLegalRights,
    @NotNull @Unmodifiable List<UUID> allyGuids,
    @NotNull @Unmodifiable List<UUID> enemyGuids,
    @NotNull @Unmodifiable List<ExchangeCatalogGameFactionFriendlyFireDto> friendlyFire) {

  /** Copies the lists. */
  public ExchangeCatalogGameFactionPublicDto {
    allyGuids = List.copyOf(allyGuids);
    enemyGuids = List.copyOf(enemyGuids);
    friendlyFire = List.copyOf(friendlyFire);
  }
}
