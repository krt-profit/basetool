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

import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kReputationPerk;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kReputationPerkListDto;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kSourced;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import tools.jackson.databind.JsonNode;

/**
 * Builds the perk lists of {@code definitions.reputationPerks} (REQ-P4K-090); a perk's display name
 * and description are game-text ids resolved once every text table is read.
 */
final class P4kReducedPerkLists {

  /** The perk lists. */
  static final String PERK_LISTS = "definitions.reputationPerks";

  private final List<Function<P4kReducedTexts, P4kReputationPerkListDto>> lists = new ArrayList<>();

  /**
   * Takes one perk-list row.
   *
   * @param row the row
   */
  void accept(@NotNull JsonNode row) {
    String guid = P4kReducedCells.text(row.get("guid"));
    String className = P4kReducedCells.text(row.get("className"));
    String recordPath = P4kReducedCells.text(row.get("recordPath"));
    List<Function<P4kReducedTexts, P4kReputationPerk>> perks = perks(row.get("perks"));
    lists.add(texts ->
        new P4kReputationPerkListDto(
            guid,
            className,
            recordPath,
            perks == null ? null : perks.stream().map(perk -> perk.apply(texts)).toList()));
  }

  /**
   * Builds the perk lists in the order of the dataset.
   *
   * @param texts the text tables
   * @return the perk lists
   */
  @NotNull
  List<P4kReputationPerkListDto> build(@NotNull P4kReducedTexts texts) {
    return lists.stream().map(list -> list.apply(texts)).toList();
  }

  /**
   * Reads the perks of a list; an entry without a perk is left out.
   *
   * @param node the list's cell, or {@code null}
   * @return the perks in the catalogue's order, once the texts are known; {@code null} when the
   *     catalogue states no list
   */
  @Nullable
  private static List<Function<P4kReducedTexts, P4kReputationPerk>> perks(@Nullable JsonNode node) {
    if (!P4kReducedCells.value(node).isArray()) {
      return null;
    }
    List<Function<P4kReducedTexts, P4kReputationPerk>> perks = new ArrayList<>();
    for (JsonNode entry : P4kReducedCells.list(node)) {
      JsonNode perk = P4kReducedCells.field(entry, "perk");
      if (perk.isObject()) {
        perks.add(perk(entry, perk));
      }
    }
    return perks;
  }

  /**
   * Reads one perk.
   *
   * @param entry the list entry naming the scope and the standing
   * @param perk the entry's perk
   * @return the perk, once the texts are known
   */
  @NotNull
  private static Function<P4kReducedTexts, P4kReputationPerk> perk(
      @NotNull JsonNode entry, @NotNull JsonNode perk) {
    String scope = P4kReducedCells.link(entry.get("scope"));
    String standing = P4kReducedCells.link(entry.get("standing"));
    String perkType = P4kReducedCells.text(perk.get("sourceType"));
    String perkName = P4kReducedCells.text(perk.get("name"));
    P4kSourced<String> nameId = P4kReducedCells.sourcedText(perk.get("displayName"));
    P4kSourced<String> descriptionId = P4kReducedCells.sourcedText(perk.get("displayDescription"));
    String rewardItem =
        P4kReducedCells.link(P4kReducedCells.child(perk.get("details"), "rewardItem"));
    return texts ->
        new P4kReputationPerk(
            scope,
            standing,
            perkType,
            perkName,
            texts.resolve(nameId),
            texts.resolve(descriptionId),
            rewardItem);
  }
}
