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

package de.greluc.krt.profit.basetool.backend.catalogue.internal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;

import de.greluc.krt.profit.basetool.backend.catalogue.api.Blueprint;
import de.greluc.krt.profit.basetool.backend.catalogue.api.BlueprintRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.api.GameItem;
import de.greluc.krt.profit.basetool.backend.catalogue.api.GameItemKind;
import de.greluc.krt.profit.basetool.backend.catalogue.api.GameItemRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.api.GameItemSourceSystem;
import de.greluc.krt.profit.basetool.backend.catalogue.api.P4kImportJobRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.correction.P4kCorrectionRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kKind;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.ObjectNode;

/**
 * A blueprint naming a covered item is linked to the covering item when that item has none of its
 * own; a repeated one is left out and a differing one is reported as a conflict (REQ-P4K-028).
 */
@SpringBootTest
@Transactional
class P4kCoveredBlueprintImportTest {

  /** An item no blueprint of the fixture produces. */
  private static final UUID SMG = UUID.fromString("00335844-8889-4c40-b4c5-e4d8496838cf");

  /** Two copies of {@link #SMG}, which its row covers. */
  private static final UUID COPY = UUID.fromString("0f000000-0000-4000-8000-0000000d0001");

  private static final UUID OTHER_COPY = UUID.fromString("0f000000-0000-4000-8000-0000000d0002");

  /** The fixture's blueprint of {@link #ARMS}. */
  private static final UUID ARMS_BLUEPRINT =
      UUID.fromString("0037f308-adfc-4c4e-994f-cd477e895aab");

  private static final String ARMS_KEY = "BP_CRAFT_vgl_armor_light_arms_01_01_20";
  private static final UUID ARMS = UUID.fromString("de20695c-eb2f-4b68-be6f-9806cbd205a7");

  private static final UUID FIRST = UUID.fromString("0f000000-0000-4000-8000-0000000d0011");
  private static final UUID SECOND = UUID.fromString("0f000000-0000-4000-8000-0000000d0012");

  /** The GUID {@link #FIRST} had in an earlier catalogue. */
  private static final UUID FORMER = UUID.fromString("0f000000-0000-4000-8000-0000000d0010");

  private static final UUID THIRD = UUID.fromString("0f000000-0000-4000-8000-0000000d0013");

  /** An item like {@link #SMG} whose GUID comes before those of the others. */
  private static final UUID LOWEST = UUID.fromString("00000000-0000-4000-8000-0000000d0003");

  private static final String FIRST_KEY = "BP_CRAFT_first_copy";
  private static final String SECOND_KEY = "BP_CRAFT_second_copy";
  private static final String THIRD_KEY = "BP_CRAFT_third_copy";

  /** The name the game gives an item it does not name. */
  private static final String PLACEHOLDER = "<= PLACEHOLDER =>";

  /** A craft time no blueprint of the fixture has. */
  private static final int OTHER_CRAFT_TIME = 7;

  @Autowired private P4kImportService service;
  @Autowired private P4kImportJobRepository jobs;
  @Autowired private P4kImportChangeRepository changes;
  @Autowired private P4kCorrectionRepository corrections;
  @Autowired private BlueprintRepository blueprints;
  @Autowired private GameItemRepository items;

  private P4kImportRuns runs;

  @BeforeEach
  void setUp() {
    runs = new P4kImportRuns(service, jobs);
  }

  @Test
  void aBlueprintOfACoveredItem_isLinkedToTheItemThatCoversIt() {
    P4kImportResultDto result = applyLikeItsPreview(withCopy(SMG, COPY, FIRST, FIRST_KEY));

    Blueprint linked = blueprints.findByP4kUuid(FIRST).orElseThrow();
    assertThat(linked.getOutputItem().getP4kUuid()).isEqualTo(SMG);
    assertThat(linked.getOutputName()).isEqualTo(linked.getOutputItem().getName());
    assertThat(linked.getProducedItemGuid()).isEqualTo(COPY);
    assertThat(linked.getIsAvailableByDefault()).isFalse();
    assertThat(linesOf(result, FIRST_KEY)).containsExactly("ADDED " + FIRST_KEY);
  }

  @Test
  void aBlueprintKnownByDefault_staysKnownByDefaultOnTheCoveringItem() {
    ObjectNode root = withCopy(SMG, COPY, FIRST, FIRST_KEY);
    P4kReducedRecords.blueprintPresentation(root, FIRST).put("defaultAvailable", true);

    applyLikeItsPreview(root);

    assertThat(blueprints.findByP4kUuid(FIRST))
        .hasValueSatisfying(row -> {
          assertThat(row.getOutputItem().getP4kUuid()).isEqualTo(SMG);
          assertThat(row.getIsAvailableByDefault()).isTrue();
        });
  }

  @Test
  void aBlueprintRepeatingTheItemsOwn_isLeftOut_andReportedCovered() {
    P4kImportResultDto result = applyLikeItsPreview(withCopy(ARMS, COPY, FIRST, FIRST_KEY));

    assertThat(blueprints.findByP4kUuid(ARMS_BLUEPRINT)).isPresent();
    assertThat(blueprints.findByP4kUuid(FIRST)).isEmpty();
    assertThat(linesOf(result, FIRST_KEY)).containsExactly("COVERED " + FIRST_KEY);
  }

  @ParameterizedTest
  @ValueSource(booleans = {false, true})
  void aBlueprintDifferingFromTheItemsOwn_isAConflictNamingBoth_inEitherOrder(boolean reversed) {
    ObjectNode root = withCopy(ARMS, COPY, FIRST, FIRST_KEY);
    craftTime(root, FIRST);
    order(root, reversed);

    P4kImportResultDto result = applyLikeItsPreview(root);

    assertThat(blueprints.findByP4kUuid(ARMS_BLUEPRINT)).isPresent();
    assertThat(blueprints.findByP4kUuid(FIRST)).isEmpty();
    assertThat(conflicts(result))
        .singleElement()
        .satisfies(conflict -> {
          assertThat(conflict.getClassName()).isEqualTo(FIRST_KEY);
          assertThat(conflict.getOldValue())
              .isEqualTo(items.findByP4kUuid(ARMS).orElseThrow().getName());
          assertThat(conflict.getNewValue()).isEqualTo(ARMS_KEY);
        });
  }

  @ParameterizedTest
  @ValueSource(booleans = {false, true})
  void differingBlueprintsOfTwoCoveredItems_areAConflict_inEitherOrder(boolean reversed) {
    ObjectNode root = withTwoCopies();
    craftTime(root, SECOND);
    order(root, reversed);

    P4kImportResultDto result = applyLikeItsPreview(root);

    assertThat(blueprints.findByP4kUuid(FIRST)).isEmpty();
    assertThat(blueprints.findByP4kUuid(SECOND)).isEmpty();
    assertThat(conflicts(result))
        .extracting(P4kImportChange::getClassName, P4kImportChange::getNewValue)
        .containsExactlyInAnyOrder(tuple(FIRST_KEY, SECOND_KEY), tuple(SECOND_KEY, FIRST_KEY));
  }

  @ParameterizedTest
  @ValueSource(booleans = {false, true})
  void identicalBlueprintsOfTwoCoveredItems_linkTheSameOne_inEitherOrder(boolean reversed) {
    ObjectNode root = withTwoCopies();
    order(root, reversed);

    P4kImportResultDto result = applyLikeItsPreview(root);

    assertThat(blueprints.findByP4kUuid(FIRST)).isPresent();
    assertThat(blueprints.findByP4kUuid(SECOND)).isEmpty();
    assertThat(linesOf(result, SECOND_KEY)).containsExactly("COVERED " + SECOND_KEY);
    assertThat(conflicts(result)).isEmpty();
  }

  @Test
  void aSecondImport_changesNoBlueprint() {
    ObjectNode root = withTwoCopies();
    P4kReducedRecords.copyItem(root, ARMS, UUID.randomUUID(), "arms_unused_copy");
    byte[] catalogue = P4kTestCatalogues.bytes(root);
    runs.apply(catalogue, true);

    P4kImportResultDto second = runs.apply(catalogue, true);

    assertThat(second.blueprints().created()).isZero();
    assertThat(second.blueprints().enriched()).isZero();
    assertThat(conflicts(second)).isEmpty();
    assertThat(blueprints.findByP4kUuid(FIRST))
        .hasValueSatisfying(row -> assertThat(row.getOutputItem().getP4kUuid()).isEqualTo(SMG));
    assertThat(blueprints.findByP4kUuid(SECOND)).isEmpty();
  }

  @Test
  void aBlueprintTheScWikiListedFirst_isLinkedInPlace() {
    Blueprint wiki = wikiBlueprint(FIRST_KEY, FIRST, null);

    applyLikeItsPreview(withCopy(SMG, COPY, FIRST, FIRST_KEY));

    assertThat(blueprints.findByP4kUuid(FIRST))
        .hasValueSatisfying(row -> {
          assertThat(row.getId()).isEqualTo(wiki.getId());
          assertThat(row.getOutputItem().getP4kUuid()).isEqualTo(SMG);
        });
  }

  @Test
  void aStoredBlueprintRepeatingTheItemsOwn_isReportedCovered_andGetsNoItem() {
    wikiBlueprint(FIRST_KEY, FIRST, null);

    P4kImportResultDto result = applyLikeItsPreview(withCopy(ARMS, COPY, FIRST, FIRST_KEY));

    assertThat(blueprints.findByP4kUuid(FIRST))
        .hasValueSatisfying(row -> assertThat(row.getOutputItem()).isNull());
    assertThat(linesOf(result, FIRST_KEY)).contains("COVERED " + FIRST_KEY);
  }

  @Test
  void ofTwoIdenticalBlueprints_theStoredOneIsLinked() {
    Blueprint wiki = wikiBlueprint(SECOND_KEY, SECOND, null);

    P4kImportResultDto result = applyLikeItsPreview(withTwoCopies());

    assertThat(blueprints.findByP4kUuid(FIRST)).isEmpty();
    assertThat(blueprints.findByP4kUuid(SECOND))
        .hasValueSatisfying(row -> {
          assertThat(row.getId()).isEqualTo(wiki.getId());
          assertThat(row.getOutputItem().getP4kUuid()).isEqualTo(SMG);
        });
    assertThat(linesOf(result, FIRST_KEY)).containsExactly("COVERED " + FIRST_KEY);
  }

  @Test
  void ofTwoIdenticalBlueprints_theOneHeldForReviewIsNotLinked() {
    Blueprint former = wikiBlueprint(FIRST_KEY, null, null);
    former.setP4kUuid(FORMER);
    blueprints.saveAndFlush(former);

    P4kImportResultDto result = applyLikeItsPreview(withTwoCopies());

    assertThat(blueprints.findByP4kUuid(FIRST)).isEmpty();
    assertThat(blueprints.findByP4kUuid(SECOND))
        .hasValueSatisfying(row -> assertThat(row.getOutputItem().getP4kUuid()).isEqualTo(SMG));
    assertThat(linesOf(result, FIRST_KEY)).anyMatch(line -> line.startsWith("REVIEW " + FIRST_KEY));
  }

  @Test
  void aLinkedBlueprintHeldForReview_isNoRivalOfItself() {
    applyLikeItsPreview(withCopy(SMG, COPY, FIRST, FIRST_KEY));
    ObjectNode root = withCopy(SMG, COPY, SECOND, FIRST_KEY);
    craftTime(root, SECOND);

    P4kImportResultDto result = applyLikeItsPreview(root);

    assertThat(blueprints.findByP4kUuid(FIRST))
        .hasValueSatisfying(row -> assertThat(row.getOutputItem().getP4kUuid()).isEqualTo(SMG));
    assertThat(blueprints.findByP4kUuid(SECOND)).isEmpty();
    assertThat(linesOf(result, FIRST_KEY)).anyMatch(line -> line.startsWith("REVIEW " + FIRST_KEY));
    assertThat(conflicts(result)).isEmpty();
  }

  @ParameterizedTest
  @ValueSource(booleans = {false, true})
  void aSweptBlueprintWhoseSuccessorIsHeld_leavesItsItemToAnIdenticalOne(boolean linked) {
    applyLikeItsPreview(withCopy(SMG, COPY, FIRST, FIRST_KEY));
    if (!linked) {
      Blueprint first = blueprints.findByP4kUuid(FIRST).orElseThrow();
      first.setOutputItem(null);
      blueprints.saveAndFlush(first);
    }

    P4kImportResultDto result =
        runs.apply(P4kTestCatalogues.bytes(withASuccessorAndAThird()), true, true);

    assertThat(blueprints.findByP4kUuid(FIRST))
        .hasValueSatisfying(row -> assertThat(row.getP4kDeletedAt()).isNotNull());
    assertThat(blueprints.findByP4kUuid(SECOND)).isEmpty();
    assertThat(linesOf(result, FIRST_KEY)).anyMatch(line -> line.startsWith("REVIEW " + FIRST_KEY));
    assertThat(blueprints.findByP4kUuid(THIRD))
        .hasValueSatisfying(row -> assertThat(row.getOutputItem().getP4kUuid()).isEqualTo(SMG));
  }

  @Test
  void aBlueprintAHeldSweepKeeps_keepsItsItemFromAnIdenticalOne() {
    applyLikeItsPreview(withCopy(SMG, COPY, FIRST, FIRST_KEY));

    P4kImportResultDto result = applyLikeItsPreview(withASuccessorAndAThird());

    assertThat(blueprints.findByP4kUuid(FIRST))
        .hasValueSatisfying(row -> assertThat(row.getP4kDeletedAt()).isNull());
    assertThat(blueprints.findByP4kUuid(THIRD)).isEmpty();
    assertThat(linesOf(result, THIRD_KEY)).containsExactly("COVERED " + THIRD_KEY);
  }

  @Test
  void twoBlueprintsOfOneKeyBesideAStoredOne_leaveTheItemToAnIdenticalOne() {
    wikiBlueprint(FIRST_KEY, null, null);
    ObjectNode root = withCopy(SMG, COPY, FIRST, FIRST_KEY);
    addCopy(root, SMG, OTHER_COPY, SECOND, FIRST_KEY);
    addCopy(root, SMG, UUID.randomUUID(), THIRD, THIRD_KEY);

    P4kImportResultDto result = applyLikeItsPreview(root);

    assertThat(linesOf(result, FIRST_KEY)).anyMatch(line -> line.startsWith("REVIEW " + FIRST_KEY));
    assertThat(blueprints.findByP4kUuid(THIRD))
        .hasValueSatisfying(row -> assertThat(row.getOutputItem().getP4kUuid()).isEqualTo(SMG));
  }

  @Test
  void theItemOfABlueprint_staysTheSame_whenAnotherCoveringOneMovesToItsOwnRecord() {
    item(LOWEST, null);
    item(COPY, SMG);
    ObjectNode root = withCopy(SMG, COPY, FIRST, FIRST_KEY);
    P4kReducedRecords.copyItem(root, SMG, LOWEST, "smg_lowest");
    applyLikeItsPreview(root);
    UUID chosen = blueprints.findByP4kUuid(FIRST).orElseThrow().getOutputItem().getP4kUuid();

    P4kImportResultDto second = applyLikeItsPreview(root);

    assertThat(chosen).isEqualTo(LOWEST);
    assertThat(blueprints.findByP4kUuid(FIRST))
        .hasValueSatisfying(row -> assertThat(row.getOutputItem().getP4kUuid()).isEqualTo(chosen));
    assertThat(second.blueprints().enriched()).isZero();
  }

  @Test
  void aBlueprintLinkedToACoveringItem_staysThere_whenAnotherOneHasASmallerGuid() {
    item(LOWEST, null);
    Blueprint stored = wikiBlueprint(FIRST_KEY, FIRST, item(SMG, null));

    applyLikeItsPreview(withALowestItem());

    assertThat(stored.getP4kUuid()).isEqualTo(FIRST);
    assertThat(stored.getOutputItem().getP4kUuid()).isEqualTo(SMG);
  }

  @ParameterizedTest
  @ValueSource(booleans = {false, true})
  void aNewBlueprintOfACoveredItem_goesWhereAStoredOneOfThatItemIsLinked(boolean differing) {
    item(LOWEST, null);
    Blueprint stored = wikiBlueprint(FIRST_KEY, FIRST, item(SMG, null));
    ObjectNode root = withALowestItem();
    P4kReducedRecords.copyBlueprint(root, ARMS_BLUEPRINT, SECOND, SECOND_KEY);
    P4kReducedRecords.blueprintPresentation(root, SECOND).put("producedItem", COPY.toString());
    if (differing) {
      craftTime(root, SECOND);
    }

    P4kImportResultDto result = applyLikeItsPreview(root);

    assertThat(stored.getOutputItem().getP4kUuid()).isEqualTo(SMG);
    assertThat(blueprints.findByP4kUuid(SECOND)).isEmpty();
    assertThat(linesOf(result, SECOND_KEY).contains("COVERED " + SECOND_KEY)).isEqualTo(!differing);
    assertThat(conflicts(result))
        .extracting(P4kImportChange::getClassName, P4kImportChange::getNewValue)
        .isEqualTo(differing ? List.of(tuple(SECOND_KEY, FIRST_KEY)) : List.of());
  }

  @Test
  void aNewBlueprintOfACoveredItem_goesWhereAKeptOneTheCatalogueLacksIsLinked() {
    item(LOWEST, null);
    Blueprint kept = wikiBlueprint("BP_WIKI_ONLY", UUID.randomUUID(), item(SMG, null));
    kept.setProducedItemGuid(COPY);
    blueprints.saveAndFlush(kept);

    P4kImportResultDto result = applyLikeItsPreview(withALowestItem());

    assertThat(blueprints.findByP4kUuid(FIRST)).isEmpty();
    assertThat(conflicts(result))
        .extracting(P4kImportChange::getClassName, P4kImportChange::getNewValue)
        .containsExactly(tuple(FIRST_KEY, "BP_WIKI_ONLY"));
  }

  @ParameterizedTest
  @ValueSource(strings = {"1", "null"})
  void aNewBlueprintOfACoveredItem_goesWhereOneWhoseRecordGivesNoItemIsLinked(String cell) {
    item(LOWEST, null);
    Blueprint stored = wikiBlueprint(FIRST_KEY, FIRST, item(SMG, null));
    stored.setProducedItemGuid(COPY);
    blueprints.saveAndFlush(stored);
    ObjectNode root = withALowestItem();
    P4kReducedRecords.blueprintPresentation(root, FIRST)
        .set("producedItem", JsonMapper.shared().readTree(cell));
    P4kReducedRecords.copyBlueprint(root, ARMS_BLUEPRINT, SECOND, SECOND_KEY);
    P4kReducedRecords.blueprintPresentation(root, SECOND).put("producedItem", COPY.toString());

    P4kImportResultDto result = applyLikeItsPreview(root);

    assertThat(stored.getOutputItem().getP4kUuid()).isEqualTo(SMG);
    assertThat(stored.getProducedItemGuid()).isEqualTo(COPY);
    assertThat(blueprints.findByP4kUuid(SECOND)).isEmpty();
    assertThat(conflicts(result))
        .extracting(P4kImportChange::getClassName, P4kImportChange::getNewValue)
        .containsExactly(tuple(SECOND_KEY, FIRST_KEY));
  }

  @Test
  void anItemWithoutAUsableName_isCoveredByTheRowOfItsScWikiUuid() {
    GameItem row = item(OTHER_COPY, COPY);
    row.setClassName("smg_unnamed");
    items.saveAndFlush(row);
    ObjectNode root = withCopy(SMG, COPY, FIRST, FIRST_KEY);
    P4kReducedRecords.copyItem(root, SMG, OTHER_COPY, "smg_unnamed");
    P4kReducedRecords.itemName(root, COPY, PLACEHOLDER);
    P4kReducedRecords.itemName(root, OTHER_COPY, PLACEHOLDER);
    P4kReducedRecords.copyBlueprint(root, ARMS_BLUEPRINT, SECOND, SECOND_KEY);
    P4kReducedRecords.blueprintPresentation(root, SECOND)
        .put("producedItem", OTHER_COPY.toString());
    craftTime(root, SECOND);

    P4kImportResultDto result = applyLikeItsPreview(root);

    assertThat(blueprints.findByP4kUuid(SECOND)).isPresent();
    assertThat(blueprints.findByP4kUuid(FIRST)).isEmpty();
    assertThat(conflicts(result))
        .extracting(P4kImportChange::getClassName, P4kImportChange::getNewValue)
        .containsExactly(tuple(FIRST_KEY, SECOND_KEY));
  }

  @Test
  void aBlueprintOfACoveredItem_goesToAVisibleItemBeforeAHiddenOne() {
    hide(item(LOWEST, null));
    item(SMG, null);

    applyLikeItsPreview(withALowestItem());

    assertThat(blueprints.findByP4kUuid(FIRST))
        .hasValueSatisfying(row -> assertThat(row.getOutputItem().getP4kUuid()).isEqualTo(SMG));
  }

  @Test
  void aBlueprintLinkedToAHiddenItem_movesToAVisibleOne_andTheReportTellsThemApart() {
    GameItem hidden = hide(item(LOWEST, null));
    item(SMG, null);
    Blueprint stored = wikiBlueprint(FIRST_KEY, FIRST, hidden);

    P4kImportResultDto result = applyLikeItsPreview(withALowestItem());

    assertThat(stored.getOutputItem().getP4kUuid()).isEqualTo(SMG);
    assertThat(P4kImportRuns.report(changes, result.runId()))
        .filteredOn(change -> "output_item_id".equals(change.getFieldName()))
        .singleElement()
        .satisfies(change -> {
          assertThat(change.getOldValue()).isEqualTo("Custodian SMG (" + LOWEST + ")");
          assertThat(change.getNewValue()).isEqualTo("Custodian SMG (" + SMG + ")");
        });
  }

  @Test
  void aBlueprintOfACoveredItem_passesAnItemTheRunRetires() {
    item(LOWEST, null).setSourceSystems(GameItemSourceSystem.P4K);
    item(SMG, null);
    ObjectNode root = withALowestItem();
    P4kReducedRecords.item(root, LOWEST).put("playability", "mission");

    applyLikeItsPreview(root);

    assertThat(items.findByP4kUuid(LOWEST))
        .hasValueSatisfying(row -> assertThat(row.getP4kHiddenAt()).isNotNull());
    assertThat(blueprints.findByP4kUuid(FIRST))
        .hasValueSatisfying(row -> assertThat(row.getOutputItem().getP4kUuid()).isEqualTo(SMG));
  }

  @Test
  void aLinkedBlueprintBesideALaterOwnOne_keepsItsLink_andIsReported() {
    applyLikeItsPreview(withCopy(SMG, COPY, FIRST, FIRST_KEY));
    ObjectNode root = withCopy(SMG, COPY, FIRST, FIRST_KEY);
    P4kReducedRecords.copyBlueprint(root, ARMS_BLUEPRINT, SECOND, SECOND_KEY);
    P4kReducedRecords.blueprintPresentation(root, SECOND).put("producedItem", SMG.toString());

    P4kImportResultDto result = applyLikeItsPreview(root);

    for (UUID blueprint : List.of(FIRST, SECOND)) {
      assertThat(blueprints.findByP4kUuid(blueprint))
          .hasValueSatisfying(row -> assertThat(row.getOutputItem().getP4kUuid()).isEqualTo(SMG));
    }
    assertThat(conflicts(result))
        .extracting(P4kImportChange::getClassName, P4kImportChange::getNewValue)
        .containsExactly(tuple(FIRST_KEY, SECOND_KEY));
  }

  @Test
  void aBlueprintAHeldSweepKeeps_stillCounts() {
    ObjectNode root = withCopy(ARMS, COPY, FIRST, FIRST_KEY);
    craftTime(root, FIRST);
    applyLikeItsPreview(root);
    P4kReducedRecords.remove(root, P4kReducedRecords.BLUEPRINTS, "guid", ARMS_BLUEPRINT.toString());

    P4kImportResultDto held = applyLikeItsPreview(root);

    assertThat(blueprints.findByP4kUuid(ARMS_BLUEPRINT))
        .hasValueSatisfying(row -> assertThat(row.getP4kDeletedAt()).isNull());
    assertThat(blueprints.findByP4kUuid(FIRST)).isEmpty();
    assertThat(conflicts(held))
        .extracting(P4kImportChange::getClassName, P4kImportChange::getNewValue)
        .containsExactly(tuple(FIRST_KEY, ARMS_KEY));
  }

  @Test
  void aStoredBlueprintOfTheItem_keepsItsPlace_andTheDifferingOneIsAConflict() {
    GameItem smg = item(SMG, null);
    Blueprint own = wikiBlueprint("BP_WIKI_ONLY", UUID.randomUUID(), smg);

    P4kImportResultDto result = applyLikeItsPreview(withCopy(SMG, COPY, FIRST, FIRST_KEY));

    assertThat(own.getOutputItem()).isEqualTo(smg);
    assertThat(blueprints.findByP4kUuid(FIRST)).isEmpty();
    assertThat(conflicts(result))
        .singleElement()
        .satisfies(conflict -> assertThat(conflict.getNewValue()).isEqualTo("BP_WIKI_ONLY"));
  }

  @Test
  void aBlueprintTheCompleteCatalogueNoLongerLists_givesItsPlaceUpInTheSameRun() {
    runs.apply(P4kTestCatalogues.bytes(withCopy(ARMS, COPY, FIRST, FIRST_KEY)), true);
    ObjectNode root = withCopy(ARMS, COPY, FIRST, FIRST_KEY);
    P4kReducedRecords.remove(root, P4kReducedRecords.BLUEPRINTS, "guid", ARMS_BLUEPRINT.toString());
    byte[] catalogue = P4kTestCatalogues.bytes(root);

    runs.apply(catalogue, true, true);
    P4kImportResultDto repeated = runs.apply(catalogue, true, true);

    assertThat(blueprints.findByP4kUuid(FIRST))
        .hasValueSatisfying(row -> assertThat(row.getOutputItem().getP4kUuid()).isEqualTo(ARMS));
    assertThat(repeated.blueprints().created()).isZero();
    assertThat(repeated.blueprints().enriched()).isZero();
  }

  @Test
  void aCorrectedProducedItem_winsOverTheCoverage() {
    corrections.saveAndFlush(
        P4kTestCorrections.curators(
            P4kKind.BLUEPRINT, FIRST, "producedItemGuid", null, "\"" + ARMS + "\""));

    applyLikeItsPreview(withCopy(SMG, COPY, FIRST, FIRST_KEY));

    assertThat(blueprints.findByP4kUuid(FIRST))
        .hasValueSatisfying(row -> assertThat(row.getOutputItem().getP4kUuid()).isEqualTo(ARMS));
  }

  /**
   * Previews and applies a catalogue, and checks that both report the same blueprints.
   *
   * @param root the catalogue tree
   * @return the result of the APPLY
   */
  private P4kImportResultDto applyLikeItsPreview(ObjectNode root) {
    byte[] catalogue = P4kTestCatalogues.bytes(root);
    P4kImportService.P4kPreview preview = runs.previewWithReport(catalogue);

    P4kImportResultDto applied = runs.apply(catalogue, true);

    P4kImportRuns.assertAlike(
        preview.changes(), P4kImportRuns.report(changes, applied.runId()), P4kKind.BLUEPRINT);
    assertThat(preview.result().blueprints().created()).isEqualTo(applied.blueprints().created());
    assertThat(preview.result().blueprints().unmatched())
        .isEqualTo(applied.blueprints().unmatched());
    return applied;
  }

  /**
   * Lists the report lines of one blueprint.
   *
   * @param result the run's result
   * @param key the blueprint's key
   * @return its lines
   */
  private List<String> linesOf(P4kImportResultDto result, String key) {
    return P4kImportRuns.lines(P4kImportRuns.report(changes, result.runId()), P4kKind.BLUEPRINT)
        .stream()
        .filter(line -> line.contains(key))
        .toList();
  }

  /**
   * Lists the blueprint conflicts of a run.
   *
   * @param result the run's result
   * @return the report rows
   */
  private List<P4kImportChange> conflicts(P4kImportResultDto result) {
    return P4kImportRuns.report(changes, result.runId()).stream()
        .filter(change -> change.getChangeType() == P4kChangeType.BLUEPRINT_CONFLICT)
        .toList();
  }

  /**
   * Stores an item under the name of {@link #SMG}.
   *
   * @param p4kUuid the GUID it holds
   * @param scwikiUuid the record its SC Wiki UUID names, or {@code null}
   * @return the saved row
   */
  private GameItem item(UUID p4kUuid, @Nullable UUID scwikiUuid) {
    GameItem item = new GameItem();
    item.setName("Custodian SMG");
    item.setP4kUuid(p4kUuid);
    item.setExternalUuid(scwikiUuid);
    item.setKind(GameItemKind.GENERIC);
    item.setSourceSystems(GameItemSourceSystem.BOTH);
    return items.saveAndFlush(item);
  }

  private GameItem hide(GameItem item) {
    item.setP4kHiddenAt(Instant.EPOCH);
    return items.saveAndFlush(item);
  }

  /**
   * Stores a blueprint only the SC Wiki lists.
   *
   * @param key its key
   * @param scwikiUuid its SC Wiki UUID
   * @param output the item it produces, or {@code null}
   * @return the saved row
   */
  private Blueprint wikiBlueprint(
      String key, @Nullable UUID scwikiUuid, @Nullable GameItem output) {
    Blueprint blueprint = new Blueprint();
    blueprint.setScwikiKey(key);
    blueprint.setScwikiUuid(scwikiUuid);
    blueprint.setOutputItem(output);
    blueprint.setCraftTimeSeconds(OTHER_CRAFT_TIME);
    return blueprints.saveAndFlush(blueprint);
  }

  /**
   * Builds the fixture with a copy of an item and a copy of the light-armour blueprint producing
   * it.
   *
   * @param item the item to copy
   * @param copy the copy's GUID
   * @param blueprint the blueprint's GUID
   * @param key the blueprint's key
   * @return the catalogue tree
   */
  private static ObjectNode withCopy(UUID item, UUID copy, UUID blueprint, String key) {
    ObjectNode root = P4kTestCatalogues.tree();
    addCopy(root, item, copy, blueprint, key);
    return root;
  }

  private static ObjectNode withTwoCopies() {
    ObjectNode root = withCopy(SMG, COPY, FIRST, FIRST_KEY);
    addCopy(root, SMG, OTHER_COPY, SECOND, SECOND_KEY);
    return root;
  }

  /** The first blueprint's key under a new GUID, beside an identical blueprint of another copy. */
  private static ObjectNode withASuccessorAndAThird() {
    ObjectNode root = withCopy(SMG, COPY, SECOND, FIRST_KEY);
    addCopy(root, SMG, OTHER_COPY, THIRD, THIRD_KEY);
    return root;
  }

  /** A blueprint of a copy that the rows of {@link #SMG} and {@link #LOWEST} cover. */
  private static ObjectNode withALowestItem() {
    ObjectNode root = withCopy(SMG, COPY, FIRST, FIRST_KEY);
    P4kReducedRecords.copyItem(root, SMG, LOWEST, "smg_lowest");
    return root;
  }

  private static void addCopy(ObjectNode root, UUID item, UUID copy, UUID blueprint, String key) {
    P4kReducedRecords.copyItem(root, item, copy, "copy_of_" + key);
    P4kReducedRecords.copyBlueprint(root, ARMS_BLUEPRINT, blueprint, key);
    P4kReducedRecords.blueprintPresentation(root, blueprint).put("producedItem", copy.toString());
  }

  private static void craftTime(ObjectNode root, UUID blueprint) {
    P4kReducedRecords.blueprintTiers(root, blueprint)
        .getFirst()
        .put("craftTimeSeconds", OTHER_CRAFT_TIME);
  }

  /**
   * Turns the order of the catalogue's blueprints around.
   *
   * @param root the catalogue tree
   * @param reversed whether to turn it
   */
  private static void order(ObjectNode root, boolean reversed) {
    if (reversed) {
      ArrayNode rows = P4kReducedRecords.rows(root, P4kReducedRecords.BLUEPRINTS);
      List<JsonNode> turned = rows.valueStream().toList().reversed();
      rows.removeAll();
      rows.addAll(turned);
    }
  }
}
