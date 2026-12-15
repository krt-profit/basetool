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
import org.jetbrains.annotations.Unmodifiable;

/**
 * The reputation records of a catalogue (REQ-P4K-089, REQ-P4K-090): the standings, the scopes whose
 * ladders order them, the contexts that group the scopes, the perk lists, the faction reputations
 * that name a context and the factions whose behaviour the game defines.
 *
 * @param standings the standings, empty when the file has none
 * @param scopes the scopes, empty when the file has none
 * @param contexts the contexts, empty when the file has none
 * @param perkLists the perk lists, empty when the file has none
 * @param factionReputations the faction reputations, empty when the file has none
 * @param gameFactions the factions, empty when the file has none
 */
public record P4kReputationCatalogue(
    @NotNull @Unmodifiable List<P4kReputationStandingDto> standings,
    @NotNull @Unmodifiable List<P4kReputationScopeDto> scopes,
    @NotNull @Unmodifiable List<P4kReputationContextDto> contexts,
    @NotNull @Unmodifiable List<P4kReputationPerkListDto> perkLists,
    @NotNull @Unmodifiable List<P4kFactionReputationDto> factionReputations,
    @NotNull @Unmodifiable List<P4kGameFactionDto> gameFactions) {

  /** A catalogue without reputation records. */
  public static final P4kReputationCatalogue EMPTY =
      new P4kReputationCatalogue(List.of(), List.of(), List.of(), List.of(), List.of(), List.of());

  /**
   * Copies every list.
   *
   * @param standings the standings
   * @param scopes the scopes
   * @param contexts the contexts
   * @param perkLists the perk lists
   * @param factionReputations the faction reputations
   * @param gameFactions the factions
   */
  public P4kReputationCatalogue {
    standings = List.copyOf(standings);
    scopes = List.copyOf(scopes);
    contexts = List.copyOf(contexts);
    perkLists = List.copyOf(perkLists);
    factionReputations = List.copyOf(factionReputations);
    gameFactions = List.copyOf(gameFactions);
  }
}
