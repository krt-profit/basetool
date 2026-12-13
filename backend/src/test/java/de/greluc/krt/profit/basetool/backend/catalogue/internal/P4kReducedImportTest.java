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

import de.greluc.krt.profit.basetool.backend.catalogue.api.BlueprintStatProperty;
import de.greluc.krt.profit.basetool.backend.catalogue.api.GameItem;
import de.greluc.krt.profit.basetool.backend.catalogue.api.GameItemRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.api.GameItemStat;
import de.greluc.krt.profit.basetool.backend.catalogue.api.GameItemStatRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.api.P4kImportJobRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipTypeRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipVehicleKind;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kKind;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.annotation.Transactional;

/**
 * An APPLY of the reduced catalogue after an APPLY of the version-2 catalogue of the same Build
 * keeps what the first stored and reports only the differences ADR-0446 names (REQ-P4K-001,
 * REQ-P4K-030, REQ-P4K-031).
 */
@SpringBootTest
@Transactional
class P4kReducedImportTest {

  /** The version-2 export of the reduced fixture's records. */
  private static final String VERSION_2 = "/p4k/catalogue-v2-live-pair-trimmed.json";

  /** A ship gun whose ammunition the reduced catalogue does not link. */
  private static final UUID GUN_WITHOUT_AMMO =
      UUID.fromString("00ab31a0-7de2-44f7-a567-7ff88fdbad49");

  /** An exosuit, which only the reduced catalogue lists as a vehicle. */
  private static final UUID EXOSUIT = UUID.fromString("09c9fa95-5b5a-4200-9ff8-3b288df9925b");

  @Autowired private P4kImportService service;
  @Autowired private P4kImportJobRepository jobRepository;
  @Autowired private P4kImportChangeRepository changeRepository;
  @Autowired private P4kImportRunRepository runRepository;
  @Autowired private GameItemRepository gameItemRepository;
  @Autowired private GameItemStatRepository statRepository;
  @Autowired private ShipTypeRepository shipTypeRepository;

  private P4kImportRuns runs;

  @BeforeEach
  void setUp() {
    runs = new P4kImportRuns(service, jobRepository);
  }

  @NotNull
  private UUID applyBoth() {
    runs.apply(P4kTestCatalogues.resourceBytes(VERSION_2), true);
    return runs.apply(P4kTestCatalogues.resourceBytes(P4kTestCatalogues.REDUCED_FIXTURE), true)
        .runId();
  }

  @Test
  void theReducedApply_reportsWhatARepeatedVersion2ApplyReports_plusTheExosuit() {
    byte[] version2 = P4kTestCatalogues.resourceBytes(VERSION_2);
    runs.apply(version2, true);
    runs.apply(version2, true);
    List<String> repeated = report(runs.apply(version2, true).runId());

    List<String> reduced =
        report(
            runs.apply(P4kTestCatalogues.resourceBytes(P4kTestCatalogues.REDUCED_FIXTURE), true)
                .runId());

    List<String> expected = new ArrayList<>(repeated);
    expected.add("SHIP ADDED ARGO_ATLS null null -> null");
    assertThat(repeated).isNotEmpty();
    assertThat(reduced).containsExactlyInAnyOrderElementsOf(expected);
  }

  /**
   * Reads a run's report as comparable lines.
   *
   * @param runId the run
   * @return one line per report row: kind, change type, class name, field, old and new value
   */
  @NotNull
  private List<String> report(@NotNull UUID runId) {
    return P4kImportRuns.report(changeRepository, runId).stream()
        .map(change ->
            change.getKind()
                + " "
                + change.getChangeType()
                + " "
                + change.getClassName()
                + " "
                + change.getFieldName()
                + " "
                + change.getOldValue()
                + " -> "
                + change.getNewValue())
        .toList();
  }

  @Test
  void theRun_recordsTheReducedExport_withEveryKindComplete() {
    P4kImportRun run = runRepository.findById(applyBoth()).orElseThrow();

    assertThat(run.getToolVersion()).isEqualTo("0.5.0");
    assertThat(run.getChangeNumber()).isEqualTo(13_220_821L);
    assertThat(run.getKinds())
        .extracting(P4kImportRunKind::getKind)
        .containsExactlyInAnyOrder(P4kKind.values());
    assertThat(run.getKinds())
        .allSatisfy(k -> assertThat(k.getCompleteness()).isEqualTo(P4kCompleteness.COMPLETE));
  }

  @Test
  void aStatTheReducedCatalogueLeavesUnstated_keepsTheStoredValue() {
    applyBoth();

    GameItem gun = gameItemRepository.findByP4kUuid(GUN_WITHOUT_AMMO).orElseThrow();
    Map<BlueprintStatProperty, GameItemStat> stats =
        statRepository.findByGameItemId(gun.getId()).stream()
            .collect(Collectors.toMap(GameItemStat::getProperty, stat -> stat));
    assertThat(stats).containsKey(BlueprintStatProperty.WEAPON_DAMAGE);
    assertThat(stats.get(BlueprintStatProperty.WEAPON_DAMAGE).getBaseValue()).isPositive();
  }

  @Test
  void theExosuit_isStoredAsAVehicleOfItsOwnKind() {
    applyBoth();

    assertThat(shipTypeRepository.findByP4kUuid(EXOSUIT).orElseThrow().getVehicleKind())
        .isEqualTo(ShipVehicleKind.EXOSUIT);
  }
}
