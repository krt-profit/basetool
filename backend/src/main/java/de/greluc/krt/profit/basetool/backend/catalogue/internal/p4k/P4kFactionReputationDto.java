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
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * A faction reputation of the catalogue: a faction as the reputation system knows it, with the
 * context that names its scopes and its relations to other factions (REQ-P4K-089).
 *
 * @param guid the Record GUID
 * @param className the Record name
 * @param recordPath the record path without {@code .xml}
 * @param recordName the faction's own name in the game data
 * @param name the display name, a game text
 * @param lawful whether the faction is lawful; {@code null} when the record states it not exactly
 *     once
 * @param npc whether the faction is an NPC faction
 * @param contextGuid the GUID of the reputation context, or {@code null}
 * @param allyGuids the GUIDs of the allied faction reputations, a dangling link read as {@code
 *     null}; {@code null} when the catalogue states no list
 * @param enemyGuids the GUIDs of the hostile faction reputations, read like {@code allyGuids}
 * @param hostility the standing at which the faction turns hostile
 * @param allied the standing at which the faction counts a player as allied
 * @param earnedScopeGuids the GUIDs of the scopes released contracts grant the faction's reputation
 *     in, in GUID order
 * @param perkListGuids the GUIDs of the perk lists the faction rewards from, read like {@code
 *     allyGuids}
 */
public record P4kFactionReputationDto(
    @Nullable String guid,
    @Nullable String className,
    @Nullable String recordPath,
    @Nullable String recordName,
    @Nullable P4kLocalisedText name,
    @Nullable Boolean lawful,
    @Nullable Boolean npc,
    @Nullable String contextGuid,
    @Nullable List<String> allyGuids,
    @Nullable List<String> enemyGuids,
    @NotNull P4kStandingRule hostility,
    @NotNull P4kStandingRule allied,
    @NotNull List<String> earnedScopeGuids,
    @Nullable List<String> perkListGuids)
    implements P4kRecord {

  /**
   * Returns no name for the change report, because the display name is a game text (REQ-P4K-033).
   *
   * @return {@code null}
   */
  @Override
  @Nullable
  public String reportName() {
    return null;
  }
}
