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

package de.greluc.krt.profit.basetool.backend.traderoute.internal.flight;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/** What a flight's unit still knows once its ship left the hangar (REQ-TRADE-136, -154). */
class FlownUnitTest {

  private static final UUID SHIP = UUID.randomUUID();

  @Test
  void aNamedShipCountsWithItsLoadout() {
    assertThat(new FlownUnit(UUID.randomUUID(), SHIP, false, false).withLoadout()).isTrue();
    assertThat(new FlownUnit(UUID.randomUUID(), null, false, false).withLoadout()).isFalse();
  }

  @Test
  void aForgottenShipIsFlownByNobody_andItsLoadoutStillCounts() {
    FlownUnit unit = new FlownUnit(UUID.randomUUID(), SHIP, true, true);

    FlownUnit forgotten = unit.without(Set.of(SHIP));

    assertThat(forgotten).isEqualTo(new FlownUnit(unit.unitId(), null, true, true));
    assertThat(unit.without(Set.of(UUID.randomUUID()))).isEqualTo(unit);
    assertThat(unit.flies(SHIP)).isTrue();
    assertThat(unit.flies(null)).isFalse();
    assertThat(forgotten.flies(null)).isFalse();
    assertThat(forgotten.flies(SHIP)).isFalse();
    assertThat(new FlownUnit(unit.unitId(), null, false, false).flies(null)).isTrue();
  }
}
