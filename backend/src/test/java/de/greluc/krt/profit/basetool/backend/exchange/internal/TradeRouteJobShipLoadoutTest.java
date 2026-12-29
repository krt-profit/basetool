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

package de.greluc.krt.profit.basetool.backend.exchange.internal;

import static org.assertj.core.api.Assertions.assertThat;

import de.greluc.krt.profit.basetool.backend.catalogue.api.LoadoutSlotKind;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeTradeRouteJobDto.ExchangeTradeJobLoadoutDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeTradeRouteJobDto.ExchangeTradeStandInDto;
import de.greluc.krt.profit.basetool.backend.loadout.api.StandInPart;
import de.greluc.krt.profit.basetool.backend.loadout.api.StandInReason;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteJobLoadout;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteJobShip;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteShipDrive;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteShipValues;
import de.greluc.krt.profit.basetool.backend.travel.TestDrives;
import de.greluc.krt.profit.basetool.backend.travel.api.DriveSource;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.Test;

/** What a client reads about the loadout of a job's ship (REQ-LXCH-010, REQ-TXCH-013). */
class TradeRouteJobShipLoadoutTest {

  private static final UUID LOADOUT = new UUID(1, 3);

  @Test
  void aStoredLoadoutNamesItselfItsCraftedDriveAndItsStandIns() {
    StandInPart part =
        new StandInPart(
            "hardpoint/drive", LoadoutSlotKind.QUANTUM_DRIVE, StandInReason.PART_RETIRED);

    assertThat(marks(new RouteJobLoadout(LOADOUT, false, List.of(part)), true))
        .isEqualTo(
            new ExchangeTradeJobLoadoutDto(
                LOADOUT,
                false,
                true,
                List.of(
                    new ExchangeTradeStandInDto(
                        "hardpoint/drive",
                        LoadoutSlotKind.QUANTUM_DRIVE,
                        StandInReason.PART_RETIRED))));
  }

  @Test
  void aChosenLoadoutThatIsGoneIsToldWithoutAnotherOne() {
    assertThat(marks(new RouteJobLoadout(null, true, List.of()), false))
        .isEqualTo(new ExchangeTradeJobLoadoutDto(null, true, false, List.of()));
  }

  @Test
  void theDefaultLoadoutAndAShipTypeCarryNoMark() {
    assertThat(marks(new RouteJobLoadout(null, false, List.of()), false)).isNull();
    assertThat(marks(null, false)).isNull();
  }

  @Nullable
  private static ExchangeTradeJobLoadoutDto marks(
      @Nullable RouteJobLoadout loadout, boolean crafted) {
    RouteShipDrive drive =
        new RouteShipDrive(
            new UUID(1, 2), DriveSource.LOADOUT, crafted, Set.of(), TestDrives.BEACON, null);
    RouteJobShip ship =
        new RouteJobShip(
            new UUID(1, 1),
            loadout == null ? null : new UUID(1, 4),
            64,
            new RouteShipValues(64, List.of(), false, drive),
            loadout);
    return TradeRouteJobAnswers.ships(List.of(ship)).getFirst().loadout();
  }
}
