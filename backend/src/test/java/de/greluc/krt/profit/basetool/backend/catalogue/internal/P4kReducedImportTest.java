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
import de.greluc.krt.profit.basetool.backend.catalogue.api.GameItemStatSource;
import de.greluc.krt.profit.basetool.backend.catalogue.api.P4kImportJobRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipTypeRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipVehicleKind;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kKind;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.node.ObjectNode;

/**
 * An APPLY of the reduced LIVE fixture records the export, keeps a stat the catalogue leaves
 * unstated and stores the exosuit as a vehicle of its own kind (REQ-P4K-001, REQ-P4K-030,
 * REQ-P4K-031).
 */
@SpringBootTest
@Transactional
class P4kReducedImportTest {

  /** A multitool that fires the ammunition of the magazine attached to it. */
  private static final UUID TOOL = UUID.fromString("396ccb0d-c251-484d-998e-cc3616a37ee5");

  /** The energy damage of the ammunition the multitool's default attachment names. */
  private static final double TOOL_DAMAGE = 18.0;

  /** An exosuit, which the reduced catalogue lists as a vehicle. */
  private static final UUID EXOSUIT = UUID.fromString("09c9fa95-5b5a-4200-9ff8-3b288df9925b");

  /** A damage value no catalogue states for the multitool. */
  private static final double STORED_DAMAGE = 42.5;

  @Autowired private P4kImportService service;
  @Autowired private P4kImportJobRepository jobRepository;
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
  private UUID apply() {
    return apply(P4kTestCatalogues.resourceBytes(P4kTestCatalogues.REDUCED_FIXTURE));
  }

  @NotNull
  private UUID apply(byte @NotNull [] catalogue) {
    return runs.apply(catalogue, true).runId();
  }

  @Test
  void theRun_recordsTheReducedExport_withEveryKindComplete() {
    P4kImportRun run = runRepository.findById(apply()).orElseThrow();

    assertThat(run.getToolVersion()).isEqualTo("0.5.2");
    assertThat(run.getChangeNumber()).isEqualTo(13_220_821L);
    assertThat(run.getKinds())
        .extracting(P4kImportRunKind::getKind)
        .containsExactlyInAnyOrder(P4kKind.values());
    assertThat(run.getKinds())
        .allSatisfy(k -> assertThat(k.getCompleteness()).isEqualTo(P4kCompleteness.COMPLETE));
  }

  @Test
  void aWeaponFiringItsAttachedMagazine_storesTheDamageOfItsAmmunition() {
    apply();
    GameItem tool = gameItemRepository.findByP4kUuid(TOOL).orElseThrow();

    assertThat(statRepository.findByGameItemId(tool.getId()))
        .filteredOn(stat -> stat.getProperty() == BlueprintStatProperty.WEAPON_DAMAGE)
        .singleElement()
        .extracting(GameItemStat::getBaseValue)
        .isEqualTo(TOOL_DAMAGE);
  }

  @Test
  void aStatTheReducedCatalogueLeavesUnstated_keepsTheStoredValue() {
    ObjectNode root = P4kTestCatalogues.reducedTree();
    ((ObjectNode)
            P4kReducedRecords.row(
                    root,
                    "projections.weaponProjectileAmmoSelections",
                    "ownerGuid",
                    TOOL.toString())
                .get("selection")
                .get("value"))
        .put("defaultAttachmentsComplete", false);
    byte[] withoutAmmo = P4kTestCatalogues.bytes(root);
    apply(withoutAmmo);
    GameItem tool = gameItemRepository.findByP4kUuid(TOOL).orElseThrow();
    assertThat(statRepository.findByGameItemId(tool.getId()))
        .noneMatch(stat -> stat.getProperty() == BlueprintStatProperty.WEAPON_DAMAGE);
    GameItemStat stored = new GameItemStat();
    stored.setGameItem(tool);
    stored.setProperty(BlueprintStatProperty.WEAPON_DAMAGE);
    stored.setBaseValue(STORED_DAMAGE);
    stored.setSource(GameItemStatSource.P4K);
    statRepository.save(stored);

    apply(withoutAmmo);

    assertThat(statRepository.findByGameItemId(tool.getId()))
        .filteredOn(stat -> stat.getProperty() == BlueprintStatProperty.WEAPON_DAMAGE)
        .singleElement()
        .extracting(GameItemStat::getBaseValue)
        .isEqualTo(STORED_DAMAGE);
  }

  @Test
  void theExosuit_isStoredAsAVehicleOfItsOwnKind() {
    apply();

    assertThat(shipTypeRepository.findByP4kUuid(EXOSUIT).orElseThrow().getVehicleKind())
        .isEqualTo(ShipVehicleKind.EXOSUIT);
  }
}
