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

import de.greluc.krt.profit.basetool.backend.catalogue.api.P4kValueOrigin;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kReputationPerk;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kReputationPerkListDto;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kSourced;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.function.Function;
import java.util.stream.Stream;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import tools.jackson.databind.JsonNode;

/**
 * Builds the perk lists of {@code definitions.reputationPerks} (REQ-P4K-090), each perk with the
 * origin of its values (REQ-P4K-114); a perk's display name and description are game-text ids
 * resolved once every text table is read.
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
    P4kValueOrigin identityOrigin = P4kReducedCells.identityOrigin(row);
    P4kSourced<List<Function<P4kReducedTexts, P4kReputationPerk>>> perks = perks(row.get("perks"));
    lists.add(texts ->
        new P4kReputationPerkListDto(
            guid,
            className,
            recordPath,
            identityOrigin,
            P4kReducedTexts.whole(
                perks.map(read -> read.stream().map(perk -> perk.apply(texts)).toList()),
                perk -> Stream.of(perk.name(), perk.description()))));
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
   * @return the perks in the catalogue's order, once the texts are known
   */
  @NotNull
  private static P4kSourced<List<Function<P4kReducedTexts, P4kReputationPerk>>> perks(
      @Nullable JsonNode node) {
    P4kValueOrigin listOrigin = P4kReducedCells.origin(node);
    return P4kReducedCells.sourcedList(node, cell -> perkOf(cell, listOrigin))
        .map(perks -> perks.stream().filter(Objects::nonNull).toList());
  }

  /**
   * Reads one entry of a perk list.
   *
   * @param cell the entry's cell
   * @param listOrigin the origin of the list's own cell
   * @return the perk, once the texts are known; {@code null} for an entry without one
   */
  @Nullable
  private static Function<P4kReducedTexts, P4kReputationPerk> perkOf(
      @NotNull JsonNode cell, @NotNull P4kValueOrigin listOrigin) {
    JsonNode entry = P4kReducedCells.value(cell);
    JsonNode perkCell = P4kReducedCells.child(entry, "perk");
    JsonNode perk = P4kReducedCells.value(perkCell);
    return perk.isObject()
        ? perk(
            entry,
            perk,
            listOrigin.and(P4kReducedCells.origin(cell)).and(P4kReducedCells.origin(perkCell)))
        : null;
  }

  /**
   * Reads one perk.
   *
   * @param entry the list entry naming the scope and the standing
   * @param perk the entry's perk
   * @param entryOrigin the origin of the list, the entry and the perk's own cell
   * @return the perk, once the texts are known
   */
  @NotNull
  private static Function<P4kReducedTexts, P4kReputationPerk> perk(
      @NotNull JsonNode entry, @NotNull JsonNode perk, @NotNull P4kValueOrigin entryOrigin) {
    JsonNode scopeNode = entry.get("scope");
    JsonNode standingNode = entry.get("standing");
    JsonNode rewardNode = P4kReducedCells.child(perk.get("details"), "rewardItem");
    String scope = P4kReducedCells.link(scopeNode);
    String standing = P4kReducedCells.link(standingNode);
    P4kSourced<String> perkType = P4kReducedCells.sourcedText(perk.get("sourceType"));
    P4kSourced<String> perkName = P4kReducedCells.sourcedText(perk.get("name"));
    P4kSourced<String> nameId = P4kReducedCells.sourcedText(perk.get("displayName"));
    P4kSourced<String> descriptionId = P4kReducedCells.sourcedText(perk.get("displayDescription"));
    P4kSourced<String> rewardItem = P4kReducedCells.sourcedLink(rewardNode);
    P4kValueOrigin origin =
        entryOrigin
            .and(P4kReducedCells.strictest(scopeNode))
            .and(P4kReducedCells.strictest(standingNode))
            .and(perkType.origin())
            .and(perkName.origin())
            .and(
                rewardItem.value() == null
                    ? P4kValueOrigin.UNENCRYPTED
                    : P4kReducedCells.strictest(rewardNode));
    return texts ->
        new P4kReputationPerk(
            scope,
            standing,
            perkType.value(),
            perkName.value(),
            texts.resolve(nameId),
            texts.resolve(descriptionId),
            rewardItem.value(),
            origin);
  }
}
