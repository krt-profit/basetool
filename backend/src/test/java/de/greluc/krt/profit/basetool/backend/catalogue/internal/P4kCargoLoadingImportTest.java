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

import static de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kCells.cell;
import static de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kCells.encrypted;
import static de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kCells.number;
import static de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kCells.object;
import static de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kCells.text;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;

import de.greluc.krt.profit.basetool.backend.catalogue.api.CargoBoxValue;
import de.greluc.krt.profit.basetool.backend.catalogue.api.P4kImportJobRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.api.P4kValueOrigin;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kCells;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kKind;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.ObjectNode;

/** The P4K import stores the game's cargo loading times and fees per box size (REQ-P4K-120). */
@SpringBootTest
@Transactional
class P4kCargoLoadingImportTest {

  private static final JsonMapper MAPPER = JsonMapper.builder().build();
  private static final String LOADING = "configurations.cargoLoadingGlobals";
  private static final String FEES = "configurations.shopCommodityGlobals";
  private static final UUID TIMES_GUID = UUID.fromString("00000000-0000-4000-8000-000000004183");
  private static final UUID FEES_GUID = UUID.fromString("00000000-0000-4000-8000-000000004184");

  @Autowired private P4kImportService service;
  @Autowired private P4kImportJobRepository jobRepository;
  @Autowired private P4kImportChangeRepository changeRepository;
  @Autowired private CargoLoadingRuleRepository repository;

  private P4kImportRuns runs;

  @BeforeEach
  void setUp() {
    runs = new P4kImportRuns(service, jobRepository);
  }

  @Test
  void anApply_storesTheTimesAndTheFees_byAscendingBoxSize_anExplicitZeroIncluded() {
    P4kImportResultDto result = runs.apply(catalogue("18"), false);

    assertThat(result.cargoLoadingRules()).isNotNull();
    assertThat(result.cargoLoadingRules().created()).isEqualTo(2);
    CargoLoadingRule times = stored(TIMES_GUID);
    assertThat(times.getBaseLoadingSeconds()).isEqualTo(120.0);
    assertThat(times.getBaseUnloadingSeconds()).isEqualTo(90.0);
    assertThat(times.getDeckSecondsPerScu()).isEqualTo(0.024);
    assertThat(times.getBoxLoadingSeconds())
        .containsExactly(
            new CargoBoxValue(0.125, 0), new CargoBoxValue(2, 3), new CargoBoxValue(32, 18));
    assertThat(times.getBoxUnloadingSeconds()).containsExactly(new CargoBoxValue(1, 2));
    assertThat(times.getBaseFee()).isNull();
    assertThat(times.getBoxFees()).isNull();
    CargoLoadingRule fees = stored(FEES_GUID);
    assertThat(fees.getBaseFee()).isEqualTo(150.0);
    assertThat(fees.getBoxFees()).containsExactly(new CargoBoxValue(32, 680));
    assertThat(fees.getBaseLoadingSeconds()).isNull();
  }

  @Test
  void anApply_attestsEachColumnWithTheOriginOfItsCells() {
    runs.apply(catalogue("18"), false);

    CargoLoadingRule times = stored(TIMES_GUID);
    assertThat(times.getP4kValueOrigins().originOf("base_loading_seconds", 120.0))
        .isEqualTo(P4kValueOrigin.UNENCRYPTED);
    assertThat(times.getP4kValueOrigins().originOf("base_unloading_seconds", 90.0))
        .isEqualTo(P4kValueOrigin.ENCRYPTED);
    assertThat(
            times
                .getP4kValueOrigins()
                .originOf("box_loading_seconds", times.getBoxLoadingSeconds()))
        .isEqualTo(P4kValueOrigin.UNENCRYPTED);
  }

  @Test
  void aSecondApply_reportsAChangedTime_andNothingElse() {
    runs.apply(catalogue("18"), false);
    assertThat(runs.apply(catalogue("18"), false).cargoLoadingRules().enriched()).isZero();

    P4kImportResultDto result = runs.apply(catalogue("20"), false);

    assertThat(result.cargoLoadingRules().enriched()).isEqualTo(1);
    assertThat(P4kImportRuns.report(changeRepository, result.runId()))
        .filteredOn(change -> change.getKind() == P4kKind.CARGO_LOADING_RULE)
        .singleElement()
        .satisfies(change -> {
          assertThat(change.getFieldName()).isEqualTo("box_loading_seconds");
          assertThat(change.getOldValue()).isEqualTo("0.125=0.0, 2.0=3.0, 32.0=18.0");
          assertThat(change.getNewValue()).isEqualTo("0.125=0.0, 2.0=3.0, 32.0=20.0");
        });
  }

  @Test
  void timesTheCatalogueCannotRead_keepTheStoredOnes_andAreReported() {
    runs.apply(catalogue("18"), false);
    ObjectNode root = (ObjectNode) MAPPER.readTree(catalogue("20"));
    ObjectNode times = P4kReducedRecords.row(root, LOADING, "className", "GlobalCargoLoadingData");
    times.set("autoLoadingBaseLoadingTime", P4kCells.withState("unreadable"));
    ((ObjectNode)
            P4kReducedRecords.value(
                P4kReducedRecords.value(times.get("autoLoadingBoxSizeLoadingTime")).get("byScu")))
        .set("2", P4kCells.withState("invalid"));

    UUID runId = runs.apply(P4kTestCatalogues.bytes(root), false).runId();

    CargoLoadingRule stored = stored(TIMES_GUID);
    assertThat(stored.getBaseLoadingSeconds()).isEqualTo(120.0);
    assertThat(stored.getBoxLoadingSeconds())
        .containsExactly(
            new CargoBoxValue(0.125, 0), new CargoBoxValue(2, 3), new CargoBoxValue(32, 18));
    assertThat(P4kImportRuns.report(changeRepository, runId))
        .filteredOn(change -> change.getKind() == P4kKind.CARGO_LOADING_RULE)
        .extracting(P4kImportChange::getFieldName, P4kImportChange::getNewValue)
        .containsExactlyInAnyOrder(
            tuple("base_loading_seconds", "unreadable"),
            tuple("box_loading_seconds", "unreadable"));
  }

  /**
   * Builds the fixture catalogue with a record of the loading times and one of the fees.
   *
   * @param largestBoxSeconds the loading seconds of a 32 SCU box
   * @return the catalogue's bytes
   */
  @NotNull
  private static byte[] catalogue(@NotNull String largestBoxSeconds) {
    ObjectNode root = P4kTestCatalogues.tree();
    record(
        root,
        LOADING,
        TIMES_GUID,
        "GlobalCargoLoadingData",
        "autoLoadingBaseLoadingTime",
        number(120),
        "autoLoadingBaseUnloadingTime",
        encrypted("90"),
        "cargoDeckLoadingTimePerSCU",
        cell("0.024"),
        "autoLoadingBoxSizeLoadingTime",
        byScu("0.125", number(0), "32", cell(largestBoxSeconds), "2", number(3)),
        "autoLoadingBoxSizeUnloadingTime",
        byScu("1", number(2)));
    record(
        root,
        FEES,
        FEES_GUID,
        "GlobalShopCommodityData",
        "autoLoadingBasePrice",
        cell("150"),
        "autoLoadingBoxSizePrices",
        byScu("32", cell("680")));
    return P4kTestCatalogues.bytes(root);
  }

  /**
   * Replaces the rows of a dataset with one record.
   *
   * @param root the catalogue
   * @param path the dataset
   * @param guid the record's GUID
   * @param className the record's name
   * @param fields the names and cells of its values
   */
  private static void record(
      @NotNull ObjectNode root,
      @NotNull String path,
      @NotNull UUID guid,
      @NotNull String className,
      @NotNull String... fields) {
    ArrayNode rows = P4kReducedRecords.rows(root, path);
    rows.removeAll();
    ObjectNode row = (ObjectNode) MAPPER.readTree(object(fields));
    row.set("guid", MAPPER.readTree(text(guid.toString())));
    row.set("className", MAPPER.readTree(text(className)));
    row.set("recordPath", MAPPER.readTree(text("libs/foundry/records/" + className)));
    rows.add(row);
  }

  @NotNull
  private static String byScu(@NotNull String... values) {
    return cell(object("byScu", object(values)));
  }

  @NotNull
  private CargoLoadingRule stored(@NotNull UUID guid) {
    return repository.findAll().stream()
        .filter(row -> guid.equals(row.getP4kUuid()))
        .findFirst()
        .orElseThrow();
  }
}
