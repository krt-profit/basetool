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

package de.greluc.krt.profit.basetool.backend.catalogue.api;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.Test;

/**
 * The capacity a trade route plans with is the confirmed freight, else the stored cargo unless it
 * is only the installed total (REQ-P4K-031, REQ-TRADE-018).
 */
class ShipTypeTradeCapacityTest {

  private static final BigDecimal TOTAL = new BigDecimal("96");
  private static final BigDecimal FREIGHT = new BigDecimal("64");

  @Test
  void aCompleteFreight_winsOverTheTotal_onAMiningShipAsWell() {
    assertThat(ship(true, true, false).tradeCapacityScu()).isEqualTo(FREIGHT);
  }

  @Test
  void aCompleteFreightOfZero_isACapacityOfZero() {
    ShipType ship = ship(true, false, true);
    ship.setFreightScu(BigDecimal.ZERO);

    assertThat(ship.tradeCapacityScu()).isZero();
  }

  @Test
  void anIncompleteOrUnstatedFreight_fallsBackToTheTotal() {
    assertThat(ship(false, null, null).tradeCapacityScu()).isEqualTo(TOTAL);
    assertThat(ship(null, false, false).tradeCapacityScu()).isEqualTo(TOTAL);
    assertThat(ship(false, true, true).tradeCapacityScu()).isEqualTo(TOTAL);
  }

  @Test
  void theFallback_leavesOutAMiningShipThatIsNoCargoShip() {
    assertThat(ship(false, true, false).tradeCapacityScu()).isNull();
    assertThat(ship(null, true, null).tradeCapacityScu()).isNull();
  }

  @Test
  void aCargoThatIsOnlyTheInstalledTotal_isNoCapacity_whileTheFreightIsOpen() {
    ShipType open = ship(false, false, true);
    open.setInstalledScu(new BigDecimal("96.000"));

    assertThat(open.isScuInstalledTotal()).isTrue();
    assertThat(open.cargoCapacityScu()).isNull();
    assertThat(open.tradeCapacityScu()).isNull();
  }

  @Test
  void aCargoBesideAnotherInstalledTotal_orOnARowWithoutFreightState_staysACapacity() {
    ShipType differs = ship(false, false, true);
    differs.setInstalledScu(new BigDecimal("98"));
    ShipType unstated = ship(null, false, true);
    unstated.setInstalledScu(TOTAL);

    assertThat(differs.tradeCapacityScu()).isEqualTo(TOTAL);
    assertThat(unstated.tradeCapacityScu()).isEqualTo(TOTAL);
  }

  @NotNull
  private static ShipType ship(
      @Nullable Boolean freightComplete, @Nullable Boolean mining, @Nullable Boolean cargo) {
    ShipType ship = new ShipType();
    ship.setScu(TOTAL);
    ship.setFreightScu(FREIGHT);
    ship.setFreightComplete(freightComplete);
    ship.setIsMining(mining);
    ship.setIsCargo(cargo);
    return ship;
  }
}
