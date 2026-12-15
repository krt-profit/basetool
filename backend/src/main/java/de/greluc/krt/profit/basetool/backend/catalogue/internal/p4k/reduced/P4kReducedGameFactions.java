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

package de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.reduced;

import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kFriendlyFireOverride;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kGameFactionDto;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kSourced;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import tools.jackson.databind.JsonNode;

/**
 * Builds the factions of {@code definitions.factions} (REQ-P4K-090); a display name is a game-text
 * id resolved once every text table is read.
 */
final class P4kReducedGameFactions {

  /** The factions. */
  static final String FACTIONS = "definitions.factions";

  private final List<Function<P4kReducedTexts, P4kGameFactionDto>> factions = new ArrayList<>();

  /**
   * Takes one faction row.
   *
   * @param row the row
   */
  void accept(@NotNull JsonNode row) {
    P4kSourced<String> nameId = P4kReducedCells.sourcedReference(row.get("name"));
    String guid = P4kReducedCells.text(row.get("guid"));
    String className = P4kReducedCells.text(row.get("className"));
    String recordPath = P4kReducedCells.text(row.get("recordPath"));
    String factionType = P4kReducedCells.text(row.get("factionType"));
    String defaultReaction = P4kReducedCells.text(row.get("defaultReaction"));
    Boolean ableToArrest = P4kReducedCells.bool(row.get("ableToArrest"));
    Boolean policesLawfulTrespass = P4kReducedCells.bool(row.get("policesLawfulTrespass"));
    Boolean policesCriminality = P4kReducedCells.bool(row.get("policesCriminality"));
    Boolean noLegalRights = P4kReducedCells.bool(row.get("noLegalRights"));
    List<String> allies = P4kReducedCells.links(row.get("alliedFactions"));
    List<String> enemies = P4kReducedCells.links(row.get("enemyFactions"));
    List<P4kFriendlyFireOverride> friendlyFire =
        friendlyFire(row.get("friendlyFireBehaviorOverrides"));
    String reputation = P4kReducedCells.link(row.get("factionReputationRef"));
    factions.add(texts ->
        new P4kGameFactionDto(
            guid,
            className,
            recordPath,
            texts.resolve(nameId),
            factionType,
            defaultReaction,
            ableToArrest,
            policesLawfulTrespass,
            policesCriminality,
            noLegalRights,
            allies,
            enemies,
            friendlyFire,
            reputation));
  }

  /**
   * Builds the factions in the order of the dataset.
   *
   * @param texts the text tables
   * @return the factions
   */
  @NotNull
  List<P4kGameFactionDto> build(@NotNull P4kReducedTexts texts) {
    return factions.stream().map(faction -> faction.apply(texts)).toList();
  }

  /**
   * Reads the friendly-fire overrides of a faction.
   *
   * @param node the list's cell, or {@code null}
   * @return the overrides in the catalogue's order, or {@code null} when it states no list
   */
  @Nullable
  private static List<P4kFriendlyFireOverride> friendlyFire(@Nullable JsonNode node) {
    if (!P4kReducedCells.value(node).isArray()) {
      return null;
    }
    List<P4kFriendlyFireOverride> overrides = new ArrayList<>();
    for (JsonNode entry : P4kReducedCells.list(node)) {
      overrides.add(
          new P4kFriendlyFireOverride(
              P4kReducedCells.text(P4kReducedCells.child(entry, "reactionType")),
              P4kReducedCells.bool(P4kReducedCells.child(entry, "shouldAllowFriendlyFire"))));
    }
    return overrides;
  }
}
