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

import de.greluc.krt.profit.basetool.backend.catalogue.api.ConceptOverride;
import de.greluc.krt.profit.basetool.backend.catalogue.api.P4kImportJobRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipType;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipTypeRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kKind;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.annotation.Transactional;

/**
 * Every P4K run's report lists the concept-ship overrides that contradict its result, in the
 * preview and in the applied run (REQ-P4K-081).
 */
@SpringBootTest
@Transactional
class P4kConceptOverrideReportTest {

  @Autowired private P4kImportService importService;
  @Autowired private P4kImportJobRepository jobRepository;
  @Autowired private P4kImportChangeRepository changeRepository;
  @Autowired private ShipTypeRepository shipTypeRepository;

  private ShipType javelin;
  private ShipType hullD;
  private ShipType flightReady;

  @BeforeEach
  void setUp() {
    javelin = overridden("Report concept Javelin", UUID.randomUUID(), ConceptOverride.CONCEPT_SHIP);
    hullD = overridden("Report concept Hull D", null, ConceptOverride.CONCEPT_SHIP);
    flightReady =
        overridden("Report flight-ready Cutter", UUID.randomUUID(), ConceptOverride.FLIGHT_READY);
  }

  @Test
  void anAppliedRunReportsEveryOverrideThatContradictsItsResult() {
    P4kImportResultDto result =
        new P4kImportRuns(importService, jobRepository)
            .apply(P4kTestCatalogues.fixtureBytes(), false);

    List<P4kImportChange> rows =
        P4kImportRuns.report(changeRepository, result.runId()).stream()
            .filter(c -> c.getChangeType() == P4kChangeType.CONCEPT_OVERRIDE_CONTRADICTED)
            .toList();

    assertThat(rows)
        .extracting(P4kImportChange::getNameEn)
        .contains(javelin.getName(), hullD.getName())
        .doesNotContain(flightReady.getName());
    assertThat(rows)
        .filteredOn(c -> javelin.getName().equals(c.getNameEn()))
        .singleElement()
        .satisfies(c -> {
          assertThat(c.getKind()).isEqualTo(P4kKind.SHIP);
          assertThat(c.getGuid()).isEqualTo(javelin.getP4kUuid());
          assertThat(c.getFieldName()).isEqualTo("conceptOverride");
          assertThat(c.getOldValue()).isEqualTo("FLIGHT_READY");
          assertThat(c.getNewValue()).isEqualTo("CONCEPT_SHIP");
        });
    assertThat(rows)
        .filteredOn(c -> hullD.getName().equals(c.getNameEn()))
        .singleElement()
        .satisfies(c -> {
          assertThat(c.getGuid()).isNull();
          assertThat(c.getOldValue()).isEqualTo("NOT_IN_GAME");
        });
  }

  @Test
  void aPreviewReportsTheSameRows() {
    P4kImportService.P4kPreview preview =
        new P4kImportRuns(importService, jobRepository)
            .previewWithReport(P4kTestCatalogues.fixtureBytes());

    assertThat(preview.changes())
        .filteredOn(c -> c.getChangeType() == P4kChangeType.CONCEPT_OVERRIDE_CONTRADICTED)
        .extracting(P4kImportChange::getNameEn)
        .contains(javelin.getName(), hullD.getName())
        .doesNotContain(flightReady.getName());
  }

  /**
   * Saves a ship type and sets its override.
   *
   * @param name its name, made unique
   * @param p4kUuid its P4K GUID, or {@code null}
   * @param override the concept-ship override it is saved with
   * @return the ship type as saved
   */
  private ShipType overridden(String name, UUID p4kUuid, ConceptOverride override) {
    ShipType shipType = new ShipType();
    shipType.setName(name + " " + UUID.randomUUID());
    shipType.setP4kUuid(p4kUuid);
    shipType = shipTypeRepository.saveAndFlush(shipType);
    shipTypeRepository.changeConceptOverrideIfVersionMatches(shipType.getId(), override, 0L);
    return shipType;
  }
}
