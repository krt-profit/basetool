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

package de.greluc.krt.profit.basetool.backend.loadout.internal;

import static de.greluc.krt.profit.basetool.backend.catalogue.api.BlueprintStatProperty.SHIELD_MAX_HEALTH;
import static de.greluc.krt.profit.basetool.backend.loadout.internal.EquipmentFixtures.SHIELD;
import static de.greluc.krt.profit.basetool.backend.loadout.internal.EquipmentFixtures.entry;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.spy;

import de.greluc.krt.profit.basetool.backend.catalogue.api.GameItemStatRepository;
import de.greluc.krt.profit.basetool.backend.identity.api.User;
import de.greluc.krt.profit.basetool.backend.support.CommittedRows;
import de.greluc.krt.profit.basetool.backend.support.HangarFixtures;
import jakarta.persistence.EntityManager;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.ApplicationContext;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

/** Checks that one editor calculation reads one catalogue snapshot (REQ-LCALC-007). */
@SpringBootTest
@RequiredArgsConstructor(onConstructor_ = @Autowired)
class LoadoutCalculationIsolationTest {

  private static final double ORIGINAL_CAPACITY = 1000.0;
  private static final double REVISED_CAPACITY = 5000.0;

  private final ApplicationContext context;
  private final PlatformTransactionManager transactionManager;
  private final EntityManager entityManager;
  private final GameItemStatRepository stats;
  private final LoadoutCalculationService service;

  @RegisterExtension private final CommittedRows committed = new CommittedRows();

  @Test
  void aShieldChangeCommittedAfterTheShipRead_onlyAffectsTheNextCalculation() {
    TransactionTemplate writer = new TransactionTemplate(transactionManager);
    writer.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
    Fixture fixture = writer.execute(_ -> seed());
    var request =
        new LoadoutCalculationRequest(List.of(entry(SHIELD, fixture.shield())), List.of());
    var duringChange = spy(request);

    // The editor asks for entries between checking the ship and reading its parts.
    doAnswer(
            _ -> {
              writer.executeWithoutResult(_ ->
                  stats
                      .findByGameItemId(fixture.shield())
                      .getFirst()
                      .setBaseValue(REVISED_CAPACITY));
              return request.entries();
            })
        .when(duringChange)
        .entries();

    var first = service.calculate(fixture.member(), fixture.ship(), duringChange);
    var next = service.calculate(fixture.member(), fixture.ship(), request);

    assertThat(first.values().defence().shieldCapacity().value()).isEqualTo(ORIGINAL_CAPACITY);
    assertThat(next.values().defence().shieldCapacity().value()).isEqualTo(REVISED_CAPACITY);
  }

  private @NotNull Fixture seed() {
    HangarFixtures hangar =
        HangarFixtures.of(context).withTag("Snapshot" + UUID.randomUUID()).withCommitted(committed);
    EquipmentFixtures parts = new EquipmentFixtures(context, hangar);
    parts.recordIn(committed);
    User member = hangar.user("member");
    UUID ship = hangar.ship(member, parts.type).getId();
    new PartValueFixtures(entityManager)
        .stat(parts.otherShield, SHIELD_MAX_HEALTH, ORIGINAL_CAPACITY);
    return new Fixture(member.getId(), ship, parts.otherShield);
  }

  /** Identifies the member, the ship and the shield selected in the editor. */
  private record Fixture(UUID member, UUID ship, UUID shield) {}
}
