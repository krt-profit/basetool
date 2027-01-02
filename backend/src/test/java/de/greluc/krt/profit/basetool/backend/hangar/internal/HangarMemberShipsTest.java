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

package de.greluc.krt.profit.basetool.backend.hangar.internal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipType;
import de.greluc.krt.profit.basetool.backend.hangar.api.Ship;
import de.greluc.krt.profit.basetool.backend.hangar.api.ShipRepository;
import de.greluc.krt.profit.basetool.backend.identity.api.User;
import de.greluc.krt.profit.basetool.backend.travel.api.MemberShip;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

/** Whose ships the travel model gets to see (REQ-MAP-004). */
@ExtendWith(MockitoExtension.class)
class HangarMemberShipsTest {

  private static final UUID MEMBER = UUID.randomUUID();

  @Mock private ShipRepository ships;
  @Mock private ShownMemberShipRepository shown;
  @InjectMocks private HangarMemberShips memberShips;

  private final Ship ship = shipOf(MEMBER);

  @Test
  void aPickerDetailCannotBypassTheVisibilityCheck() {
    when(shown.findByShipAndOwner(ship.getId(), MEMBER)).thenReturn(Optional.empty());

    assertThat(memberShips.findShown(ship.getId(), MEMBER)).isEmpty();
    verifyNoInteractions(ships);
  }

  @Test
  @DisplayName("a ship is found for its owner and for nobody else")
  void aShipIsFoundForItsOwnerOnly() {
    when(ships.findById(ship.getId())).thenReturn(Optional.of(ship));

    assertThat(memberShips.find(ship.getId(), MEMBER)).contains(expected());
    assertThat(memberShips.find(ship.getId(), UUID.randomUUID())).isEmpty();
  }

  private MemberShip expected() {
    return new MemberShip(ship.getId(), ship.getShipType().getId(), "Mine");
  }

  private static Ship shipOf(UUID ownerId) {
    User owner = new User();
    owner.setId(ownerId);
    ShipType type = new ShipType();
    type.setId(UUID.randomUUID());
    Ship ship = new Ship();
    ship.setId(UUID.randomUUID());
    ship.setName("Mine");
    ship.setOwner(owner);
    ship.setShipType(type);
    return ship;
  }
}
