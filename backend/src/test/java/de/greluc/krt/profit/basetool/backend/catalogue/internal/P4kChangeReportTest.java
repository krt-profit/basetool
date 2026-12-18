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

import de.greluc.krt.profit.basetool.backend.catalogue.api.Blueprint;
import de.greluc.krt.profit.basetool.backend.catalogue.api.BlueprintRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.api.GameItem;
import de.greluc.krt.profit.basetool.backend.catalogue.api.GameItemRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.api.P4kImportJobRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kKind;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Stream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.node.ObjectNode;

/**
 * Every run keeps a change report of identifiers, short names and fact values, never a game text
 * (REQ-P4K-014).
 */
@SpringBootTest
@Transactional
class P4kChangeReportTest {

  /**
   * The report columns whose new value is the time of the run that sets them; a run sets them on
   * the materials and items other tests leave in the shared database as well.
   */
  private static final Set<String> RUN_TIME_COLUMNS =
      Set.of(P4kMaterialRetirement.HIDDEN_COLUMN, P4kSourcelessMaterials.COLUMN);

  /** Stands in for the run's own time in a compared row. */
  private static final String RUN_TIME = "<the run's time>";

  /** The fields of a record that name a description or a display type by its text id. */
  private static final Set<String> GAME_TEXT_FIELDS = Set.of("description", "displayType");

  @Autowired private P4kImportService service;
  @Autowired private P4kImportJobRepository jobRepository;
  @Autowired private GameItemRepository gameItemRepository;
  @Autowired private BlueprintRepository blueprintRepository;
  @Autowired private P4kImportChangeRepository changeRepository;
  @Autowired private P4kImportRunRepository runRepository;
  @Autowired private JdbcTemplate jdbc;

  private P4kImportRuns runs;

  @BeforeEach
  void setUp() {
    runs = new P4kImportRuns(service, jobRepository);
  }

  @Test
  void aRenamedItem_anAddedShip_andAVanishedBlueprint_eachWriteOneRowWithTheirValues() {
    GameItem shield = new GameItem();
    shield.setName("Report shield");
    shield.setP4kUuid(P4kTestCatalogues.SHIELD);
    shield.setNameKey("item_NameSHLD_Old_Name");
    gameItemRepository.save(shield);
    Blueprint gone = new Blueprint();
    gone.setScwikiUuid(UUID.randomUUID());
    gone.setScwikiKey("BP_REPORT_GONE");
    gone.setOutputName("Report gone blueprint");
    gone.setP4kUuid(UUID.randomUUID());
    blueprintRepository.save(gone);

    P4kImportResultDto result = runs.apply(P4kTestCatalogues.fixtureBytes(), true, true);
    List<P4kImportChange> report = P4kImportRuns.report(changeRepository, result.runId());

    assertThat(report)
        .filteredOn(c -> c.getChangeType() == P4kChangeType.CHANGED)
        .filteredOn(c -> P4kTestCatalogues.SHIELD.equals(c.getGuid()))
        .filteredOn(c -> "name_key".equals(c.getFieldName()))
        .singleElement()
        .satisfies(c -> {
          assertThat(c.getOldValue()).isEqualTo("item_NameSHLD_Old_Name");
          assertThat(c.getNewValue()).isEqualTo("item_NameSHLD_GODI_S01_AllStop");
        });
    assertThat(report)
        .filteredOn(c -> c.getChangeType() == P4kChangeType.ADDED)
        .filteredOn(c -> c.getKind() == P4kKind.SHIP)
        .singleElement()
        .satisfies(c -> assertThat(c.getGuid()).isEqualTo(P4kTestCatalogues.PLAYER_SHIP));
    assertThat(report)
        .filteredOn(c -> c.getChangeType() == P4kChangeType.VANISHED)
        .filteredOn(c -> c.getKind() == P4kKind.BLUEPRINT)
        .singleElement()
        .satisfies(c -> {
          assertThat(c.getGuid()).isEqualTo(gone.getP4kUuid());
          assertThat(c.getClassName()).isEqualTo("BP_REPORT_GONE");
          assertThat(c.getNameEn()).isEqualTo("Report gone blueprint");
        });
  }

  @Test
  void noReportRowHoldsADescriptionOrADisplayType() {
    GameItem shield = new GameItem();
    shield.setName("Text shield");
    shield.setP4kUuid(P4kTestCatalogues.SHIELD);
    gameItemRepository.save(shield);
    ObjectNode root = P4kTestCatalogues.tree();
    List<String> gameTexts = gameTexts(root);

    P4kImportResultDto result = runs.apply(P4kTestCatalogues.bytes(root), true);
    List<P4kImportChange> report = P4kImportRuns.report(changeRepository, result.runId());

    assertThat(gameTexts).isNotEmpty();
    assertThat(report)
        .filteredOn(c -> P4kTestCatalogues.SHIELD.equals(c.getGuid()))
        .extracting(P4kImportChange::getFieldName)
        .contains("description_en", "description_de");
    assertThat(report)
        .flatExtracting(c -> Stream.of(c.getOldValue(), c.getNewValue()).toList())
        .filteredOn(Objects::nonNull)
        .noneMatch(gameTexts::contains);
  }

  @Test
  void aPreviewComputesTheReportTheApplyThenWrites() {
    GameItem shield = new GameItem();
    shield.setName("Preview shield");
    shield.setP4kUuid(P4kTestCatalogues.SHIELD);
    shield.setNameKey("item_NameSHLD_Old_Name");
    gameItemRepository.save(shield);

    List<P4kImportChangeDto> previewed =
        runs.previewWithReport(P4kTestCatalogues.fixtureBytes()).changes().stream()
            .map(P4kImportChangeDto::of)
            .map(P4kChangeReportTest::withoutRunTime)
            .toList();
    P4kImportResultDto applied = runs.apply(P4kTestCatalogues.fixtureBytes(), true);
    List<P4kImportChangeDto> written =
        P4kImportRuns.report(changeRepository, applied.runId()).stream()
            .map(P4kImportChangeDto::of)
            .map(P4kChangeReportTest::withoutRunTime)
            .toList();

    assertThat(previewed).isNotEmpty();
    assertThat(written).containsExactlyInAnyOrderElementsOf(previewed);
  }

  @Test
  void aLaterApply_replacesTheUnmatchedRowsOfTheKindsItReadCompletely_andKeepsTheRest() {
    P4kImportResultDto first = runs.apply(P4kTestCatalogues.fixtureBytes(), false);
    Set<P4kKind> complete = runRepository.findById(first.runId()).orElseThrow().completeKinds();
    List<P4kImportChange> firstReport = P4kImportRuns.report(changeRepository, first.runId());
    List<P4kImportChange> replaced =
        firstReport.stream().filter(c -> isUnmatchedOf(c, complete)).toList();
    List<Map<String, Object>> firstCounts = unmatchedCounts(first.runId());

    P4kImportResultDto second = runs.apply(P4kTestCatalogues.fixtureBytes(), false);

    assertThat(replaced).isNotEmpty();
    assertThat(firstCounts).isNotEmpty();
    assertThat(unmatchedCounts(first.runId())).isEqualTo(firstCounts);
    assertThat(P4kImportRuns.report(changeRepository, first.runId()))
        .containsExactlyInAnyOrderElementsOf(
            firstReport.stream().filter(c -> !isUnmatchedOf(c, complete)).toList());
    assertThat(P4kImportRuns.report(changeRepository, second.runId()))
        .filteredOn(c -> isUnmatchedOf(c, complete))
        .hasSameSizeAs(replaced);
  }

  /**
   * Reads a run's stored unmatched count per kind.
   *
   * @param runId the run
   * @return the kind and unmatched count of each of the run's kinds, ordered by kind
   */
  private List<Map<String, Object>> unmatchedCounts(UUID runId) {
    return jdbc.queryForList(
        "SELECT kind, unmatched FROM p4k_import_run_kind WHERE run_id = ? ORDER BY kind", runId);
  }

  /**
   * Tells whether a report row is an {@code UNMATCHED} row of one of some kinds.
   *
   * @param change the report row
   * @param kinds the kinds
   * @return whether the row lists an unmatched record of one of the kinds
   */
  private static boolean isUnmatchedOf(P4kImportChange change, Set<P4kKind> kinds) {
    return change.getChangeType() == P4kChangeType.UNMATCHED && kinds.contains(change.getKind());
  }

  /**
   * Replaces the new value of a row that stamps the run's own time with {@link #RUN_TIME}: a
   * preview and the APPLY after it read the clock apart, so those values never agree.
   *
   * @param change the report row
   * @return the row as compared
   */
  private static P4kImportChangeDto withoutRunTime(P4kImportChangeDto change) {
    if (change.newValue() == null || !RUN_TIME_COLUMNS.contains(change.fieldName())) {
      return change;
    }
    return new P4kImportChangeDto(
        change.kind(),
        change.changeType(),
        change.guid(),
        change.fieldName(),
        change.oldValue(),
        RUN_TIME,
        change.className(),
        change.nameEn(),
        change.recordPath(),
        change.stillLiveElsewhere(),
        change.matchKey());
  }

  /**
   * Collects every description and display-type text of the catalogue's manufacturers, items,
   * ships, commodities and blueprints.
   *
   * @param root the catalogue tree
   * @return the texts in English and German
   */
  private static List<String> gameTexts(ObjectNode root) {
    Set<String> ids = new HashSet<>();
    Stream.of(
            P4kReducedRecords.MANUFACTURERS,
            P4kReducedRecords.ITEM_DEFINITIONS,
            P4kReducedRecords.SHIPS,
            P4kReducedRecords.COMMODITY_PRESENTATION,
            P4kReducedRecords.BLUEPRINT_PRESENTATION)
        .flatMap(path -> P4kReducedRecords.rows(root, path).valueStream())
        .forEach(row -> collectTextIds(row, ids));
    return Stream.of(P4kReducedRecords.PUBLIC_NAMES, P4kReducedRecords.GAME_TEXTS)
        .flatMap(path -> P4kReducedRecords.rows(root, path).valueStream())
        .filter(row -> ids.contains(P4kReducedRecords.text(row, "id")))
        .flatMap(row ->
            Stream.of(
                P4kReducedRecords.displayText(row, "en"), P4kReducedRecords.displayText(row, "de")))
        .filter(value -> value != null && !value.isBlank())
        .toList();
  }

  /**
   * Adds the text ids the description and display-type fields of a node hold, at any depth.
   *
   * @param node a row or a part of one
   * @param ids receives the text ids
   */
  private static void collectTextIds(JsonNode node, Set<String> ids) {
    for (String field : GAME_TEXT_FIELDS) {
      String id = P4kReducedRecords.text(node, field);
      if (id != null) {
        ids.add(id);
      }
    }
    node.values().forEach(child -> collectTextIds(child, ids));
  }
}
