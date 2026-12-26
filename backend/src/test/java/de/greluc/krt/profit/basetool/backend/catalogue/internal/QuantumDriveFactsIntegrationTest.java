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
import de.greluc.krt.profit.basetool.backend.catalogue.api.GameItemFact;
import de.greluc.krt.profit.basetool.backend.catalogue.api.GameItemRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.api.GameItemStat;
import de.greluc.krt.profit.basetool.backend.catalogue.api.GameItemStatRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.api.GameItemStatSource;
import de.greluc.krt.profit.basetool.backend.catalogue.api.P4kValueOrigin;
import de.greluc.krt.profit.basetool.backend.catalogue.api.QuantumDriveCatalogue;
import de.greluc.krt.profit.basetool.backend.catalogue.api.QuantumDriveFacts;
import java.time.Instant;
import java.util.Map;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.annotation.Transactional;

/** Which quantum drives the catalogue hands to the travel model (REQ-TRADE-011). */
@SpringBootTest
@Transactional
class QuantumDriveFactsIntegrationTest {

  @Autowired private GameItemRepository items;
  @Autowired private GameItemStatRepository stats;
  @Autowired private GameItemFactValueRepository facts;
  @Autowired private QuantumDriveCatalogue catalogue;

  @Test
  @DisplayName("a drive carries its six values, whatever other facts it has")
  void aDriveCarriesItsValues() {
    GameItem drive = item("QuantumDrive");
    store(
        drive,
        Map.of(
            GameItemFact.QUANTUM_ENGAGE_SPEED, 2.0,
            GameItemFact.QUANTUM_STAGE_ONE_ACCEL_RATE, 3.0,
            GameItemFact.QUANTUM_STAGE_TWO_ACCEL_RATE, 4.0,
            GameItemFact.QUANTUM_SPOOL_UP_TIME, 5.0,
            GameItemFact.QUANTUM_COOLDOWN_TIME, 6.0,
            GameItemFact.QUANTUM_SPLINE_ENGAGE_SPEED, 7.0));

    assertThat(catalogue.drives())
        .contains(
            new QuantumDriveFacts(drive.getId(), "Medium", 2, true, 1.0, 2.0, 3.0, 4.0, 5.0, 6.0));
  }

  @Test
  @DisplayName("a value the game files do not state stays empty, and a hidden drive is marked")
  void aMissingValueStaysEmpty() {
    GameItem drive = item("QuantumDrive");
    drive.setUnobtainableSince(Instant.now());

    assertThat(catalogue.drives())
        .contains(
            new QuantumDriveFacts(
                drive.getId(), "Medium", 2, false, 1.0, null, null, null, null, null));
  }

  @Test
  @DisplayName("an item of another type is no drive")
  void anotherItemIsNoDrive() {
    GameItem jumpDrive = item("JumpDrive");

    assertThat(catalogue.drives())
        .extracting(QuantumDriveFacts::gameItemId)
        .doesNotContain(jumpDrive.getId());
  }

  @Test
  @DisplayName("a drive only the game files describe is a drive with their subtype and size")
  void aDriveOfTheGameFilesIsADrive() {
    GameItem drive = item(null);
    drive.setWikiSubType(null);
    drive.setSizeClass(null);
    drive.setP4kType("QuantumDrive");
    drive.setP4kSubType("Large");
    drive.setP4kSize(3);

    assertThat(catalogue.drives())
        .contains(
            new QuantumDriveFacts(
                drive.getId(), "Large", 3, true, 1.0, null, null, null, null, null));
  }

  @Test
  @DisplayName("the game files' type counts before the Wiki's")
  void theGameFilesTypeCountsFirst() {
    GameItem jumpDrive = item("QuantumDrive");
    jumpDrive.setP4kType("JumpDrive");

    assertThat(catalogue.drives())
        .extracting(QuantumDriveFacts::gameItemId)
        .doesNotContain(jumpDrive.getId());
  }

  /** Stores an item of size 2 with a drive speed. */
  private GameItem item(String type) {
    GameItem item = new GameItem();
    item.setName("Drive facts " + type);
    item.setWikiType(type);
    item.setWikiSubType("Medium");
    item.setSizeClass(2);
    items.save(item);
    GameItemStat speed = new GameItemStat();
    speed.setGameItem(item);
    speed.setProperty(BlueprintStatProperty.QUANTUM_SPEED);
    speed.setBaseValue(1.0);
    speed.setSource(GameItemStatSource.P4K);
    stats.save(speed);
    return item;
  }

  private void store(GameItem item, Map<GameItemFact, Double> values) {
    values.forEach((fact, value) -> {
      GameItemFactValue row = new GameItemFactValue();
      row.setGameItem(item);
      row.setFact(fact);
      row.setFactValue(value);
      row.setP4kValueOrigin(P4kValueOrigin.UNENCRYPTED);
      facts.save(row);
    });
  }
}
