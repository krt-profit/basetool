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

package de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k;

import java.util.List;
import org.jetbrains.annotations.Nullable;

/**
 * A faction of the catalogue ({@code definitions.factions}): how the game's actors of the faction
 * behave towards a player and which faction reputation rates the player's standing with it
 * (REQ-P4K-090).
 *
 * @param guid the Record GUID
 * @param className the Record name
 * @param recordPath the record path without {@code .xml}
 * @param name the display name, a public name of the game
 * @param factionType the faction type as the catalogue writes it, e.g. {@code PrivateSecurity}
 * @param defaultReaction the reaction to a stranger as the catalogue writes it, e.g. {@code
 *     Neutral}
 * @param ableToArrest whether the faction may arrest a player
 * @param policesLawfulTrespass whether the faction acts on trespass in lawful space
 * @param policesCriminality whether the faction acts on a player's crime status
 * @param noLegalRights whether the faction's members have no legal rights
 * @param allyGuids the GUIDs of the allied factions; {@code null} when the catalogue states no list
 * @param enemyGuids the GUIDs of the hostile factions, read like {@code allyGuids}
 * @param friendlyFire the reactions to friendly fire; {@code null} when the catalogue states none
 * @param factionReputationGuid the GUID of the faction reputation, or {@code null} for none
 */
public record P4kGameFactionDto(
    @Nullable String guid,
    @Nullable String className,
    @Nullable String recordPath,
    @Nullable P4kLocalisedText name,
    @Nullable String factionType,
    @Nullable String defaultReaction,
    @Nullable Boolean ableToArrest,
    @Nullable Boolean policesLawfulTrespass,
    @Nullable Boolean policesCriminality,
    @Nullable Boolean noLegalRights,
    @Nullable List<String> allyGuids,
    @Nullable List<String> enemyGuids,
    @Nullable List<P4kFriendlyFireOverride> friendlyFire,
    @Nullable String factionReputationGuid)
    implements P4kRecord {}
