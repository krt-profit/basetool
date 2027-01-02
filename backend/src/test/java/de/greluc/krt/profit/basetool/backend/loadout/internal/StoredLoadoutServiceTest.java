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

import de.greluc.krt.profit.basetool.backend.hangar.api.Ship;
import de.greluc.krt.profit.basetool.backend.identity.api.User;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutCommands;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutCreateRequest;
import de.greluc.krt.profit.basetool.backend.loadout.api.StoredLoadout;
import de.greluc.krt.profit.basetool.backend.loadout.api.StoredLoadouts;
import de.greluc.krt.profit.basetool.backend.support.HangarFixtures;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.ApplicationContext;
import org.springframework.transaction.annotation.Transactional;

/** Other modules list a member's stored loadouts by name (REQ-TRADE-017). */
@SpringBootTest
@Transactional
class StoredLoadoutServiceTest {

  @Autowired private StoredLoadouts stored;
  @Autowired private LoadoutCommands commands;
  @Autowired private ApplicationContext context;

  @Test
  void aMemberListsTheLoadoutsOfTheirOwnShipsOnly() {
    HangarFixtures hangar = HangarFixtures.of(context).withTag("Stored" + UUID.randomUUID());
    EquipmentFixtures parts = new EquipmentFixtures(context, hangar);
    User member = hangar.user("member");
    User other = hangar.user("other");
    Ship ship = hangar.ship(member, parts.type);
    Ship unselected = hangar.ship(member, parts.type);
    Ship foreign = hangar.ship(other, parts.type);
    UUID loadout =
        commands
            .create(member.getId(), ship.getId(), new LoadoutCreateRequest("Escort", null))
            .id();
    commands.create(other.getId(), foreign.getId(), new LoadoutCreateRequest("Racing", null));

    commands.create(member.getId(), unselected.getId(), new LoadoutCreateRequest("Cargo", null));
    assertThat(stored.ofShips(Set.of(ship.getId(), foreign.getId()), member.getId()))
        .containsExactly(new StoredLoadout(loadout, ship.getId(), "Escort"));
    assertThat(stored.ofShips(Set.of(), member.getId())).isEmpty();
  }
}
