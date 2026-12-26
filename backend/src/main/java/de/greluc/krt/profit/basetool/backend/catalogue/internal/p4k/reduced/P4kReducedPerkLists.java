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
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kGap;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kReputationPerk;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kReputationPerkListDto;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kSourced;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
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

  /** The field of an entry that holds its perk. */
  private static final String PERK = "perk";

  /** The components of a perk by the field each is read from. */
  private static final Map<String, String> COMPONENTS =
      Map.of(
          "scope",
          "scopeGuid",
          "standing",
          "standingGuid",
          PERK + ".sourceType",
          "perkType",
          PERK + ".name",
          "perkName",
          PERK + ".displayName",
          "name",
          PERK + ".displayDescription",
          "description",
          PERK + ".details",
          "rewardItemGuid");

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
                P4kSourced.mapEntries(perks, perk -> perk.apply(texts)),
                Map.of(
                    "name", P4kReputationPerk::name,
                    "description", P4kReputationPerk::description))));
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
    return P4kReducedEntry.readList(
        node,
        COMPONENTS,
        entry -> P4kReducedCells.gap(P4kReducedCells.child(entry, PERK)) != P4kGap.UNSTATED,
        entry -> perk(entry, listOrigin));
  }

  /**
   * Reads one entry of a perk list.
   *
   * @param entry the entry
   * @param listOrigin the origin of the list's own cell
   * @return the perk, once the texts are known; {@code null} for an entry without one
   */
  @Nullable
  private static Function<P4kReducedTexts, P4kReputationPerk> perk(
      @NotNull P4kReducedEntry entry, @NotNull P4kValueOrigin listOrigin) {
    P4kReducedEntry perk = entry.in(PERK);
    if (!perk.isObject()) {
      return null;
    }
    P4kReducedEntry details = perk.in("details");
    P4kSourced<String> rewardItem = details.sourced("rewardItem", P4kReducedCells::sourcedLink);
    P4kSourced<String> perkType = perk.sourced("sourceType", P4kReducedCells::sourcedText);
    P4kSourced<String> perkName = perk.sourced("name", P4kReducedCells::sourcedText);
    P4kSourced<String> nameId = perk.sourced("displayName", P4kReducedCells::sourcedText);
    P4kSourced<String> descriptionId =
        perk.sourced("displayDescription", P4kReducedCells::sourcedText);
    String scope = entry.link("scope");
    String standing = entry.link("standing");
    P4kValueOrigin origin =
        listOrigin
            .and(entry.originWith())
            .and(perk.originWith())
            .and(strictest(entry, "scope"))
            .and(strictest(entry, "standing"))
            .and(perkType.origin())
            .and(perkName.origin())
            .and(
                rewardItem.value() == null
                    ? P4kValueOrigin.UNENCRYPTED
                    : strictest(details, "rewardItem"));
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

  @NotNull
  private static P4kValueOrigin strictest(@NotNull P4kReducedEntry object, @NotNull String name) {
    return P4kReducedCells.strictest(P4kReducedCells.child(object.cell(), name));
  }
}
