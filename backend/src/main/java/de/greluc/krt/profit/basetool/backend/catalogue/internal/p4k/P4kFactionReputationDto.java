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

import de.greluc.krt.profit.basetool.backend.catalogue.api.P4kValueOrigin;
import java.util.List;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * A faction reputation of the catalogue: a faction as the reputation system knows it, with the
 * context that names its scopes and its relations to other factions (REQ-P4K-089), each value with
 * its origin (REQ-P4K-114).
 *
 * @param guid the Record GUID
 * @param className the Record name
 * @param recordPath the record path without {@code .xml}
 * @param identityOrigin the origin of the GUID, the class name and the record path
 * @param recordName the faction's own name in the game data
 * @param name the display name, a game text
 * @param lawful whether the faction is lawful; the absent value when the record states it not
 *     exactly once
 * @param npc whether the faction is an NPC faction
 * @param contextGuid the GUID of the reputation context; the absent value for none
 * @param allyGuids the GUIDs of the allied faction reputations, a dangling link read as {@code
 *     null}; {@code null} when the catalogue states no list
 * @param alliesOrigin the strictest origin of the ally list and its entries
 * @param enemyGuids the GUIDs of the hostile faction reputations, read like {@code allyGuids}
 * @param enemiesOrigin the strictest origin of the enemy list and its entries
 * @param hostility the standing at which the faction turns hostile
 * @param hostilityOrigin the strictest origin of the hostility rule's values
 * @param allied the standing at which the faction counts a player as allied
 * @param alliedOrigin the strictest origin of the allied rule's values
 * @param earnedScopeGuids the GUIDs of the scopes released contracts grant the faction's reputation
 *     in, in GUID order
 * @param earnedScopesOrigin the strictest origin of every reputation gain naming the faction and of
 *     its contract's release flags; {@link P4kValueOrigin#ENCRYPTED} when no gain names it
 * @param perkListGuids the GUIDs of the perk lists the faction rewards from, read like {@code
 *     allyGuids}
 * @param perkListsOrigin the strictest origin of the perk-list links and their list
 */
public record P4kFactionReputationDto(
    @Nullable String guid,
    @Nullable String className,
    @Nullable String recordPath,
    @NotNull P4kValueOrigin identityOrigin,
    @NotNull P4kSourced<String> recordName,
    @Nullable P4kLocalisedText name,
    @NotNull P4kSourced<Boolean> lawful,
    @NotNull P4kSourced<Boolean> npc,
    @NotNull P4kSourced<String> contextGuid,
    @Nullable List<String> allyGuids,
    @NotNull P4kValueOrigin alliesOrigin,
    @Nullable List<String> enemyGuids,
    @NotNull P4kValueOrigin enemiesOrigin,
    @NotNull P4kStandingRule hostility,
    @NotNull P4kValueOrigin hostilityOrigin,
    @NotNull P4kStandingRule allied,
    @NotNull P4kValueOrigin alliedOrigin,
    @NotNull List<String> earnedScopeGuids,
    @NotNull P4kValueOrigin earnedScopesOrigin,
    @Nullable List<String> perkListGuids,
    @NotNull P4kValueOrigin perkListsOrigin)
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
