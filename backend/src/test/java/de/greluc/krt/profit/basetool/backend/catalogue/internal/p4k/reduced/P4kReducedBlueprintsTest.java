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

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kBlueprintDto;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kCatalogueFormatException;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kCells;
import java.util.List;
import java.util.Objects;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.ObjectNode;

/** The cost tree of a blueprint tier, rebuilt from its costs by position (REQ-P4K-082). */
class P4kReducedBlueprintsTest {

  private static final JsonMapper MAPPER = JsonMapper.builder().build();

  /** The record index of the blueprint the tiers belong to. */
  private static final long BLUEPRINT = 7;

  /** Levels of a chain whose costs each offer the next twice: 2^13 - 1 costs to walk. */
  private static final int DOUBLINGS = 12;

  @NotNull
  private static ObjectNode position(int option) {
    ObjectNode position = MAPPER.createObjectNode().put("tierIndex", 0);
    position.putObject("root").put("type", "mandatory");
    position.putArray("options").add(option);
    return position;
  }

  @NotNull
  private static ObjectNode cost(int position, int... options) {
    ObjectNode cost = MAPPER.createObjectNode();
    cost.set("position", position(position));
    ArrayNode list = cost.putObject("meaning").put("type", "select").putArray("options");
    for (int option : options) {
      list.add(position(option));
    }
    cost.putObject("context");
    return cost;
  }

  @NotNull
  private static ObjectNode tier(ObjectNode... costs) {
    ObjectNode tier = MAPPER.createObjectNode().put("tierIndex", 0).put("craftTimeSeconds", 10);
    tier.set("mandatory", position(0));
    tier.putObject("blueprint").put("recordIndex", BLUEPRINT);
    tier.putArray("costs").addAll(List.of(costs));
    tier.putArray("optional");
    return tier;
  }

  @NotNull
  private static P4kReducedBlueprints withTier(@NotNull ObjectNode tier) {
    P4kReducedBlueprints blueprints = new P4kReducedBlueprints();
    blueprints.accept(
        P4kReducedBlueprints.BLUEPRINTS, MAPPER.createObjectNode().put("recordIndex", BLUEPRINT));
    blueprints.accept(P4kReducedBlueprints.TIERS, tier);
    return blueprints;
  }

  @Test
  void aCostOptionThatNamesItsOwnPosition_isAbsent() {
    P4kBlueprintDto blueprint =
        withTier(tier(cost(0, 0, 1), cost(1))).blueprints(new P4kReducedTexts(), true).getFirst();

    P4kBlueprintDto.CostLine mandatory =
        Objects.requireNonNull(blueprint.tiers()).getFirst().mandatory();
    assertThat(mandatory).isNotNull();
    assertThat(mandatory.options()).hasSize(2);
    assertThat(mandatory.options().getFirst()).isNull();
    assertThat(mandatory.options().getLast()).isNotNull();
    assertThat(mandatory.options().getLast().options()).isEmpty();
  }

  @Test
  void theValuesACostStatesButCannotBeRead_areNamedInTheirPart() {
    ObjectNode cost = cost(0);
    ObjectNode meaning = (ObjectNode) cost.get("meaning");
    meaning.set("quantityScu", unreadable());
    meaning.putObject("resourceGuid").put("status", "present").put("guid", "Aurora");
    meaning.set("options", unreadable());
    ArrayNode modifiers = ((ObjectNode) cost.get("context")).putArray("modifiers");
    modifiers.add(unreadable());
    ObjectNode modifier = modifiers.addObject();
    modifier.putArray("ranges").addObject().put("startQuality", 0).set("atEnd", unreadable());

    P4kBlueprintDto.Tier tier = firstTier(tier(cost));

    P4kBlueprintDto.CostLine line = Objects.requireNonNull(tier.mandatory());
    assertThat(line.unread()).containsExactlyInAnyOrder("quantityScu", "resourceGuid", "options");
    List<P4kBlueprintDto.Modifier> read = Objects.requireNonNull(line.modifiers());
    assertThat(read.getFirst()).isNull();
    assertThat(read.getLast().unread()).isEmpty();
    assertThat(Objects.requireNonNull(read.getLast().ranges()).getFirst().unread())
        .containsExactly("atEnd");
    assertThat(tier.whole()).isFalse();
  }

  @Test
  void aCostWhoseMeaningOrPlaceCannotBeRead_leavesTheTierUnread() {
    ObjectNode blank = cost(0);
    blank.set("meaning", unreadable());
    ObjectNode misplaced = tier(cost(1));

    assertThat(firstTier(tier(blank)).whole()).isFalse();
    assertThat(firstTier(misplaced).unread()).containsExactly("mandatory");
  }

  @Test
  void aTierThatStatesNoCost_isWhole() {
    ObjectNode empty = tier();
    empty.set("mandatory", P4kCells.withState("absent"));

    assertThat(firstTier(empty).whole()).isTrue();
    assertThat(firstTier(tier(cost(0))).whole()).isTrue();
  }

  @NotNull
  private static ObjectNode unreadable() {
    return P4kCells.withState("unreadable");
  }

  @NotNull
  private static P4kBlueprintDto.Tier firstTier(@NotNull ObjectNode tier) {
    P4kBlueprintDto blueprint = withTier(tier).blueprints(new P4kReducedTexts(), true).getFirst();
    return Objects.requireNonNull(blueprint.tiers()).getFirst();
  }

  @Test
  void aCostTreeThatExpandsPastTheVisitLimit_refusesTheCatalogue() {
    ObjectNode[] costs = new ObjectNode[DOUBLINGS + 1];
    for (int position = 0; position < DOUBLINGS; position++) {
      costs[position] = cost(position, position + 1, position + 1);
    }
    costs[DOUBLINGS] = cost(DOUBLINGS);
    ObjectNode tier = tier(costs);

    assertThatThrownBy(() -> withTier(tier)).isInstanceOf(P4kCatalogueFormatException.class);
  }
}
