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

import static de.greluc.krt.profit.basetool.backend.catalogue.api.P4kValueOrigin.UNENCRYPTED;
import static org.assertj.core.api.Assertions.assertThat;

import de.greluc.krt.profit.basetool.backend.catalogue.api.CargoGridValues;
import de.greluc.krt.profit.basetool.backend.catalogue.api.DamageByType;
import de.greluc.krt.profit.basetool.backend.catalogue.api.FlightValues;
import de.greluc.krt.profit.basetool.backend.catalogue.api.GameItem;
import de.greluc.krt.profit.basetool.backend.catalogue.api.GameItemCargoGrid;
import de.greluc.krt.profit.basetool.backend.catalogue.api.GameItemFact;
import de.greluc.krt.profit.basetool.backend.catalogue.api.GameItemFlightController;
import de.greluc.krt.profit.basetool.backend.catalogue.api.GameItemMissile;
import de.greluc.krt.profit.basetool.backend.catalogue.api.GameItemPilotControl;
import de.greluc.krt.profit.basetool.backend.catalogue.api.GameItemResourceOutput;
import de.greluc.krt.profit.basetool.backend.catalogue.api.GameItemSignature;
import de.greluc.krt.profit.basetool.backend.catalogue.api.GameItemUnstatedDraw;
import de.greluc.krt.profit.basetool.backend.catalogue.api.LoadoutItemValues;
import de.greluc.krt.profit.basetool.backend.catalogue.api.LoadoutItemValuesReader;
import de.greluc.krt.profit.basetool.backend.catalogue.api.MissileValues;
import de.greluc.krt.profit.basetool.backend.catalogue.api.PilotControlValues;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ResourceFlowUnit;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ResourceOutputValues;
import de.greluc.krt.profit.basetool.backend.catalogue.api.SignatureValues;
import de.greluc.krt.profit.basetool.backend.catalogue.api.UnstatedDrawValues;
import de.greluc.krt.profit.basetool.backend.support.StatementCounter;
import jakarta.persistence.EntityManager;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.annotation.Transactional;

/** Checks the bulk read of optional item values for the loadout calculator (REQ-LCALC-003). */
@SpringBootTest
@Transactional
@RequiredArgsConstructor(onConstructor_ = @Autowired)
class LoadoutItemValuesReaderTest {

  private static final int MAX_STATEMENTS = 4;
  private final EntityManager entityManager;
  private final LoadoutItemValuesReader reader;

  @Test
  void combinesTheSevenValueKindsWithoutLosingSparseOrUnknownItems() throws Exception {
    UUID combined = item().getId();
    UUID single = item().getId();
    UUID empty = item().getId();
    UUID missing = UUID.randomUUID();
    var grid = new CargoGridValues(4.0, null, List.of(1.0, 2.0));
    var damage = new DamageByType(12.0, 0.0, null, null, null, null);
    var missile = new MissileValues(damage, null, 2.0);
    var output = new ResourceOutputValues(null, null, 7.0, ResourceFlowUnit.SRU_PER_SECOND);
    var signature = new SignatureValues(8.0, null, 9.0, null);
    var flight = new FlightValues(215.0, null, null, null, null, null, null);
    var draw = new UnstatedDrawValues(true, false);
    var pilot = new PilotControlValues(true);
    var otherPilot = new PilotControlValues(false);
    entityManager.persist(new GameItemCargoGrid(combined, grid, UNENCRYPTED));
    entityManager.persist(new GameItemMissile(combined, missile, UNENCRYPTED));
    entityManager.persist(new GameItemResourceOutput(combined, output, UNENCRYPTED));
    entityManager.persist(new GameItemSignature(combined, signature, UNENCRYPTED));
    entityManager.persist(new GameItemFlightController(combined, flight, UNENCRYPTED));
    entityManager.persist(new GameItemUnstatedDraw(combined, draw, UNENCRYPTED));
    entityManager.persist(new GameItemPilotControl(combined, pilot, UNENCRYPTED));
    entityManager.persist(new GameItemPilotControl(single, otherPilot, UNENCRYPTED));
    entityManager.flush();
    entityManager.clear();

    var read =
        StatementCounter.measured(
            () -> reader.read(List.of(combined, empty, single, missing, combined)));

    assertThat(read.result())
        .containsOnlyKeys(combined, single, empty, missing)
        .containsEntry(
            combined,
            new LoadoutItemValues(
                Map.of(), Map.of(), List.of(), grid, missile, output, signature, flight, draw,
                pilot))
        .containsEntry(
            single,
            new LoadoutItemValues(
                Map.of(), Map.of(), List.of(), null, null, null, null, null, null, otherPilot))
        .containsEntry(empty, LoadoutItemValues.NONE)
        .containsEntry(missing, LoadoutItemValues.NONE);
    assertThat(read.statements()).isPositive().isLessThanOrEqualTo(MAX_STATEMENTS);
  }

  @Test
  void keepsEveryFactForAnItemWithoutOptionalComponents() {
    GameItem shield = item();
    Map<GameItemFact, Double> facts =
        Map.of(GameItemFact.SHIELD_MAX_REGEN, 18.0, GameItemFact.SHIELD_DAMAGED_REGEN_DELAY, 1.5);
    facts.forEach((fact, value) -> {
      var row = new GameItemFactValue();
      row.setGameItem(shield);
      row.setFact(fact);
      row.setFactValue(value);
      row.setP4kValueOrigin(UNENCRYPTED);
      entityManager.persist(row);
    });
    entityManager.flush();
    entityManager.clear();

    assertThat(reader.read(List.of(shield.getId())))
        .containsEntry(
            shield.getId(),
            new LoadoutItemValues(
                Map.of(), facts, List.of(), null, null, null, null, null, null, null));
  }

  @Test
  void anEmptyRequestReadsNothing() throws Exception {
    var read = StatementCounter.measured(() -> reader.read(List.of()));
    assertThat(read.result()).isEmpty();
    assertThat(read.statements()).isZero();
  }

  private @NotNull GameItem item() {
    GameItem item = new GameItem();
    item.setName("Loadout values " + UUID.randomUUID());
    entityManager.persist(item);
    return item;
  }
}
