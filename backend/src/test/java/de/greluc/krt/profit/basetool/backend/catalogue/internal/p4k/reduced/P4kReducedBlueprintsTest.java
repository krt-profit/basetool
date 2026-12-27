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

import de.greluc.krt.profit.basetool.backend.catalogue.api.P4kValueOrigin;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kBlueprintDto;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kCatalogueFormatException;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kCells;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kGap;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kSourced;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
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

  /** More digits than the largest double has. */
  private static final int BEYOND_DOUBLE = 400;

  private static final String GUID = "7f4599b0-a2b2-4178-8c7e-13292054ab20";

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
    ObjectNode meaning =
        cost.putObject("meaning").put("type", "select").put("count", 1).putNull("debugName");
    ArrayNode list = meaning.putArray("options");
    for (int option : options) {
      list.add(position(option));
    }
    cost.putObject("context").putNull("quantityMultiplier").putArray("modifiers");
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
  private static P4kReducedBlueprints withTier(@NotNull ObjectNode... tiers) {
    P4kReducedBlueprints blueprints = new P4kReducedBlueprints();
    blueprints.accept(
        P4kReducedBlueprints.BLUEPRINTS, MAPPER.createObjectNode().put("recordIndex", BLUEPRINT));
    for (ObjectNode tier : tiers) {
      blueprints.accept(P4kReducedBlueprints.TIERS, tier);
    }
    return blueprints;
  }

  @Test
  void aRecordNumberTwoBlueprintsState_givesNeitherAPresentationNorTiers() {
    P4kReducedBlueprints blueprints = withTier(tier(cost(0)));
    blueprints.accept(
        P4kReducedBlueprints.BLUEPRINTS, MAPPER.createObjectNode().put("recordIndex", BLUEPRINT));
    blueprints.accept(P4kReducedBlueprints.PRESENTATION, presentation("[]"));

    assertThat(blueprints.blueprints(new P4kReducedTexts(), false))
        .hasSize(2)
        .allSatisfy(blueprint -> {
          assertThat(blueprint.ingredients().gap()).isEqualTo(P4kGap.UNKNOWN);
          assertThat(blueprint.craftTimeSeconds().gap()).isEqualTo(P4kGap.UNKNOWN);
          assertThat(blueprint.tiers()).isEmpty();
        });
  }

  @Test
  void ofSeveralPresentationsOfABlueprint_theFirstCounts() {
    P4kReducedBlueprints blueprints = withTier(tier(cost(0)));
    blueprints.accept(P4kReducedBlueprints.PRESENTATION, presentation("[]"));
    blueprints.accept(P4kReducedBlueprints.PRESENTATION, presentation("5"));

    assertThat(blueprints.blueprints(new P4kReducedTexts(), true).getFirst().ingredients().value())
        .isEmpty();
  }

  @NotNull
  private static ObjectNode presentation(@NotNull String ingredients) {
    ObjectNode presentation = MAPPER.createObjectNode();
    presentation.putObject("blueprint").put("recordIndex", BLUEPRINT);
    presentation.set("ingredients", MAPPER.readTree(ingredients));
    return presentation;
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
    range(modifiers).set("atEnd", unreadable());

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
  void aPresentValueTheImportCannotUse_isNamedInItsPart() {
    ObjectNode cost = cost(0);
    ObjectNode meaning = (ObjectNode) cost.get("meaning");
    meaning.put("count", 3_000_000_000L).put("quantityUnits", 1.5).put("minQuality", "high");
    meaning.putObject("quantityScu").put("type", "f32").putNull("finite");
    meaning.putObject("debugName").put("type", "gameText").put("sourceText", 7);
    ObjectNode context = (ObjectNode) cost.get("context");
    context.put("quantityMultiplier", "twice");
    range(context.putArray("modifiers")).put("atEnd", true);

    P4kBlueprintDto.Tier tier = firstTier(tier(cost));

    P4kBlueprintDto.CostLine line = Objects.requireNonNull(tier.mandatory());
    assertThat(line.unread())
        .containsExactlyInAnyOrder(
            "count", "quantityUnits", "minQuality", "quantityScu", "slot", "quantityMultiplier");
    P4kBlueprintDto.Modifier modifier = Objects.requireNonNull(line.modifiers()).getFirst();
    assertThat(Objects.requireNonNull(modifier.ranges()).getFirst().unread())
        .containsExactly("atEnd");
    assertThat(tier.whole()).isFalse();
  }

  @Test
  void aValueTheSourceLeavesOut_isNotUnread() {
    ObjectNode cost = cost(0);
    ObjectNode meaning = (ObjectNode) cost.get("meaning");
    meaning.putNull("quantityScu").set("minQuality", P4kCells.withState("absent"));
    meaning.putObject("debugName").put("type", "gameText").putNull("sourceText");
    ((ObjectNode) cost.get("context")).putNull("quantityMultiplier");

    P4kBlueprintDto.Tier tier = firstTier(tier(cost));

    assertThat(Objects.requireNonNull(tier.mandatory()).unread()).isEmpty();
    assertThat(tier.whole()).isTrue();
  }

  @Test
  void aLineWithoutAKindOrWithATextForAGuid_leavesTheTierUnread() {
    ObjectNode kindless = cost(0);
    ((ObjectNode) kindless.get("meaning")).remove("type");

    assertThat(firstTier(tier(kindless)).whole()).isFalse();
    assertThat(line("resource", "Aurora").whole()).isFalse();
    assertThat(line("resource", GUID).whole()).isTrue();
    assertThat(line("item", GUID).whole()).isFalse();
  }

  @Test
  void aTierWithAnUnreadCost_countsAsEncrypted() {
    ObjectNode whole = tier(cost(0));
    whole.set("craftTimeSeconds", MAPPER.readTree(P4kCells.cell("10")));
    ObjectNode dangling = whole.deepCopy();
    ((ObjectNode) dangling.get("costs").get(0).get("meaning"))
        .put("type", "resource")
        .put("quantityScu", 1)
        .putNull("minQuality")
        .putObject("resourceGuid")
        .put("status", "dangling")
        .putNull("guid");

    assertThat(firstTier(whole).origin()).isEqualTo(P4kValueOrigin.UNENCRYPTED);
    assertThat(firstTier(dangling).origin()).isEqualTo(P4kValueOrigin.ENCRYPTED);
  }

  @NotNull
  private static P4kBlueprintDto.Tier line(@NotNull String kind, @NotNull String resourceGuid) {
    return new P4kBlueprintDto.Tier(
        P4kSourced.absent(),
        new P4kBlueprintDto.CostLine(
            kind,
            null,
            null,
            null,
            resourceGuid,
            null,
            1.0,
            null,
            null,
            null,
            null,
            null,
            Set.of()),
        null,
        P4kValueOrigin.UNENCRYPTED,
        Set.of());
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

  /**
   * Adds a modifier with one range, both with every field.
   *
   * @param modifiers the list of modifiers
   * @return the range
   */
  @NotNull
  private static ObjectNode range(@NotNull ArrayNode modifiers) {
    ObjectNode modifier = modifiers.addObject().put("propertyGuid", GUID);
    return modifier
        .putArray("ranges")
        .addObject()
        .put("kind", "multiplier")
        .put("startQuality", 0)
        .put("endQuality", 1000)
        .put("atStart", 0.9)
        .put("atEnd", 1.1);
  }

  /**
   * Builds a cost of a kind with every field the kind has.
   *
   * @param kind the kind
   * @return the cost
   */
  @NotNull
  private static ObjectNode costOf(@NotNull String kind) {
    ObjectNode cost = cost(0);
    ObjectNode meaning = (ObjectNode) cost.get("meaning");
    if (!"select".equals(kind)) {
      meaning.removeAll();
      meaning.put("type", kind).put(kind + "Guid", GUID).put("minQuality", 0);
      meaning.put("resource".equals(kind) ? "quantityScu" : "quantityUnits", 1);
    }
    range((ArrayNode) cost.get("context").get("modifiers"));
    return cost;
  }

  @ParameterizedTest
  @CsvSource({
    "select, /meaning, count",
    "select, /meaning, debugName",
    "select, /meaning, options",
    "resource, /meaning, resourceGuid",
    "resource, /meaning, quantityScu",
    "resource, /meaning, minQuality",
    "item, /meaning, itemGuid",
    "item, /meaning, quantityUnits",
    "item, /meaning, minQuality",
    "select, /context, quantityMultiplier",
    "select, /context, modifiers",
    "select, /context/modifiers/0, propertyGuid",
    "select, /context/modifiers/0, ranges",
    "select, /context/modifiers/0/ranges/0, kind",
    "select, /context/modifiers/0/ranges/0, startQuality",
    "select, /context/modifiers/0/ranges/0, endQuality",
    "select, /context/modifiers/0/ranges/0, atStart",
    "select, /context/modifiers/0/ranges/0, atEnd"
  })
  void aFieldTheRowLacks_leavesTheTierUnread(
      @NotNull String kind, @NotNull String part, @NotNull String field) {
    ObjectNode cost = costOf(kind);
    assertThat(firstTier(tier(cost)).whole()).isTrue();

    ((ObjectNode) cost.at(part)).remove(field);

    assertThat(firstTier(tier(cost)).whole()).isFalse();
  }

  @Test
  void aTierThatLacksItsListOfOptionalCosts_isUnread() {
    ObjectNode tier = tier(cost(0));
    tier.remove("optional");

    assertThat(firstTier(tier).unread()).containsExactly("optional");
  }

  @ParameterizedTest
  @ValueSource(
      strings = {
        "7",
        "true",
        "[]",
        "{}",
        "{\"status\":\"present\"}",
        "{\"status\":\"present\",\"guid\":7}",
        "{\"kind\":\"tag\",\"value\":\"stat\"}",
        "{\"kind\":\"record\",\"value\":5}"
      })
  void aStatLinkOfAnotherForm_isUnread(@NotNull String link) {
    assertThat(modifierWithLink(link).unread()).containsExactly("propertyGuid");
  }

  @ParameterizedTest
  @ValueSource(
      strings = {
        "null",
        "{\"status\":\"dangling\",\"guid\":null}",
        "{\"kind\":\"authored\",\"value\":\"stat\"}",
        "{\"kind\":\"record\",\"value\":null}",
        "{\"kind\":\"record\",\"value\":" + P4kCells.ABSENT + "}",
        "{\"guid\":" + P4kCells.ABSENT + "}",
        "{\"kind\":\"record\",\"value\":{\"status\":\"dangling\",\"guid\":null}}"
      })
  void aStatLinkThatLeadsToNoRecord_isNoStat(@NotNull String link) {
    P4kBlueprintDto.Modifier modifier = modifierWithLink(link);

    assertThat(modifier.propertyGuid()).isNull();
    assertThat(modifier.unread()).isEmpty();
  }

  @NotNull
  private static P4kBlueprintDto.Modifier modifierWithLink(@NotNull String link) {
    ObjectNode cost = costOf("select");
    ((ObjectNode) cost.at("/context/modifiers/0")).set("propertyGuid", MAPPER.readTree(link));
    P4kBlueprintDto.CostLine line = Objects.requireNonNull(firstTier(tier(cost)).mandatory());
    return Objects.requireNonNull(line.modifiers()).getFirst();
  }

  @ParameterizedTest
  @ValueSource(strings = {"/context/modifiers", "/context/modifiers/0/ranges"})
  void aNullInAListOfParts_leavesTheTierUnread(@NotNull String list) {
    ObjectNode cost = costOf("select");
    ((ArrayNode) cost.at(list)).addNull();

    assertThat(firstTier(tier(cost)).whole()).isFalse();
  }

  @ParameterizedTest
  @CsvSource({"0, ", "1, 1", "1, 2"})
  void tiersWhoseOrderIsUnknown_giveNoRecipeAndNoCraftTime(int first, @Nullable Integer second) {
    ObjectNode one = tier(cost(0)).put("tierIndex", first);
    ObjectNode other = tier(cost(0));
    if (second == null) {
      other.set("tierIndex", unreadable());
    } else {
      other.put("tierIndex", second);
    }

    P4kBlueprintDto blueprint =
        withTier(one, other).blueprints(new P4kReducedTexts(), true).getFirst();

    assertThat(blueprint.craftTimeSeconds()).isEqualTo(P4kSourced.missing(P4kGap.UNREADABLE));
    assertThat(blueprint.tiers())
        .hasSize(2)
        .allSatisfy(tier -> {
          assertThat(tier.whole()).isFalse();
          assertThat(tier.origin()).isEqualTo(P4kValueOrigin.ENCRYPTED);
        });
  }

  @Test
  void anOnlyTierWithAnUnreadableIndex_givesItsRecipe() {
    ObjectNode only = tier(cost(0));
    only.set("tierIndex", unreadable());

    assertThat(firstTier(only).givesRecipe()).isTrue();
  }

  @ParameterizedTest
  @ValueSource(strings = {"1.5", "\"first\"", "9223372036854775808"})
  void aDismantleLinkToNoWholeTier_isUnread(@NotNull String place) {
    P4kReducedBlueprints blueprints = withTier(tier(cost(0)));
    ObjectNode presentation = MAPPER.createObjectNode();
    presentation.putObject("blueprint").put("recordIndex", BLUEPRINT);
    presentation
        .putObject("dismantle")
        .put("processGuid", GUID)
        .set("tier", MAPPER.readTree(place));
    blueprints.accept(P4kReducedBlueprints.PRESENTATION, presentation);

    P4kBlueprintDto blueprint = blueprints.blueprints(new P4kReducedTexts(), true).getFirst();

    assertThat(blueprint.dismantle().gap()).isEqualTo(P4kGap.UNREADABLE);
  }

  /** The ingredients of a blueprint whose only cost takes a resource. */
  @NotNull
  private static P4kSourced<List<P4kBlueprintDto.Ingredient>> ingredients(
      @NotNull String kind, @NotNull Consumer<ObjectNode> cost, @NotNull String list) {
    ObjectNode one = costOf(kind);
    cost.accept(one);
    return ingredients(tier(one), list);
  }

  /** The ingredients of a blueprint with one tier. */
  @NotNull
  private static P4kSourced<List<P4kBlueprintDto.Ingredient>> ingredients(
      @NotNull ObjectNode tier, @NotNull String list) {
    P4kReducedBlueprints blueprints = withTier(tier);
    blueprints.accept(
        P4kReducedBlueprints.PRESENTATION,
        presentation(list.replace("AT", position(0).toString())));
    return blueprints.blueprints(new P4kReducedTexts(), true).getFirst().ingredients();
  }

  @Test
  void anIngredient_namesTheResourceOfItsCost_andNoneOfAnotherKind() {
    assertThat(ingredients("resource", _ -> {}, "[{\"cost\":AT}]").value())
        .extracting(P4kBlueprintDto.Ingredient::resourceGuid)
        .containsExactly(GUID);
    assertThat(ingredients("item", _ -> {}, "[{\"cost\":AT}]").value())
        .extracting(P4kBlueprintDto.Ingredient::resourceGuid)
        .containsOnlyNulls()
        .hasSize(1);
  }

  @ParameterizedTest
  @CsvSource({
    "5, UNREADABLE",
    "null, UNSTATED",
    "[5], UNREADABLE",
    "[null], UNREADABLE",
    "[{}], UNKNOWN",
    "[{\"cost\":5}], UNREADABLE",
    "[{\"cost\":{}}], UNREADABLE",
    "'[{\"cost\":{\"tierIndex\":3,\"root\":{\"type\":\"mandatory\"},\"options\":[]}}]', UNKNOWN"
  })
  void ingredientsTheCatalogueDoesNotTell_sayWhy(@NotNull String list, @NotNull P4kGap gap) {
    assertThat(ingredients("resource", _ -> {}, list).gap()).isEqualTo(gap);
  }

  @Test
  void anIngredientOfATierWhoseIndexCannotBeRead_isUnreadable() {
    ObjectNode tier = tier(costOf("resource")).put("tierIndex", "first");

    assertThat(ingredients(tier, "[{\"cost\":AT}]").gap()).isEqualTo(P4kGap.UNREADABLE);
  }

  @ParameterizedTest
  @ValueSource(strings = {"type", "resourceGuid"})
  void anIngredientWhoseCostNamesNoReadableResource_isUnreadable(@NotNull String field) {
    assertThat(
            ingredients(
                    "resource",
                    cost -> ((ObjectNode) cost.get("meaning")).put(field, 5),
                    "[{\"cost\":AT}]")
                .gap())
        .isEqualTo(P4kGap.UNREADABLE);
  }

  @Test
  void aNumberBeyondTheRangeOfADouble_isUnread() {
    ObjectNode cost = costOf("resource");
    ((ObjectNode) cost.get("meaning"))
        .set("quantityScu", MAPPER.readTree("9".repeat(BEYOND_DOUBLE)));

    P4kBlueprintDto.CostLine line = Objects.requireNonNull(firstTier(tier(cost)).mandatory());

    assertThat(line.quantityScu()).isNull();
    assertThat(line.unread()).containsExactly("quantityScu");
  }

  @ParameterizedTest
  @ValueSource(
      strings = {
        "5",
        "{\"processSpecificData\":5}",
        "{\"processSpecificData\":{\"efficiency\":\"half\",\"timeSeconds\":15}}"
      })
  void aDismantleProcessOfAnotherForm_hasNoReadableEfficiency(@NotNull String process) {
    P4kReducedBlueprints blueprints = new P4kReducedBlueprints();
    ObjectNode row = MAPPER.createObjectNode().put("guid", GUID);
    row.set("blueprint", MAPPER.readTree(process));
    blueprints.accept(P4kReducedBlueprints.PROCESSES, row);

    assertThat(
            blueprints
                .references(new P4kReducedTexts())
                .dismantleProcesses()
                .get(UUID.fromString(GUID))
                .efficiency()
                .gap())
        .isEqualTo(P4kGap.UNREADABLE);
  }
}
