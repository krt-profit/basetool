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

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipType;
import de.greluc.krt.profit.basetool.backend.hangar.api.Ship;
import de.greluc.krt.profit.basetool.backend.hangar.api.ShipLoadoutObserver;
import de.greluc.krt.profit.basetool.backend.hangar.api.ShipOrigin;
import de.greluc.krt.profit.basetool.backend.hangar.api.ShipRequestDto;
import de.greluc.krt.profit.basetool.backend.hangar.internal.HangarService;
import de.greluc.krt.profit.basetool.backend.identity.api.User;
import de.greluc.krt.profit.basetool.backend.support.CommittedRows;
import de.greluc.krt.profit.basetool.backend.support.HangarFixtures;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.ApplicationContext;
import org.springframework.context.support.GenericApplicationContext;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.support.TransactionTemplate;

/** A ship write whose loadout effect fails is rolled back as a whole (REQ-LOADOUT-026). */
@SpringBootTest
class ShipLoadoutRollbackTest {

  @Autowired private ApplicationContext context;
  @Autowired private TransactionTemplate transactions;
  @Autowired private JdbcTemplate jdbc;

  /** Removes the member and the ship types with the ship. */
  @RegisterExtension private final CommittedRows committed = new CommittedRows();

  @Test
  void aFailingEffectOfATypeChange_leavesTheShipAndTheAuditAsTheyWere() {
    HangarFixtures hangar =
        HangarFixtures.of(context).withTag("ShipRollback").withCommitted(committed);
    User member = hangar.user("member");
    ShipType type = hangar.shipType("Gladius " + UUID.randomUUID(), true);
    ShipType other = hangar.shipType("Arrow " + UUID.randomUUID(), true);
    Ship ship = hangar.ship(member, type);
    ShipLoadoutObserver failing = mock(ShipLoadoutObserver.class);
    when(failing.typeChanged(ship.getId())).thenThrow(new IllegalStateException("loadout effect"));
    ShipRequestDto retyped =
        new ShipRequestDto(
            "Renamed",
            other.getId(),
            "LTI",
            null,
            false,
            ship.getVersion(),
            null,
            ShipOrigin.PLEDGE);

    // The bean of the same name in the child context hides the module's own implementation.
    try (GenericApplicationContext child = new GenericApplicationContext(context)) {
      child.registerBean("shipLoadoutEffects", ShipLoadoutObserver.class, () -> failing);
      child.registerBean(HangarService.class);
      child.refresh();
      HangarService hangarWithFailure = child.getBean(HangarService.class);

      assertThatThrownBy(() ->
              transactions.executeWithoutResult(
                  _ -> hangarWithFailure.updateShip(member.getId(), ship.getId(), retyped)))
          .isInstanceOf(IllegalStateException.class)
          .hasMessage("loadout effect");
    }

    assertThat(
            jdbc.queryForObject(
                "SELECT ship_type_id FROM ship WHERE id = ?", UUID.class, ship.getId()))
        .isEqualTo(type.getId());
    assertThat(
            jdbc.queryForObject(
                "SELECT COUNT(*) FROM audit_event WHERE event_type = 'HANGAR_SHIP_UPDATED'"
                    + " AND target_user_id = ?",
                Integer.class,
                member.getId()))
        .isZero();
  }
}
