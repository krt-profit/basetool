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

package de.greluc.krt.profit.basetool.backend.travel;

import de.greluc.krt.profit.basetool.backend.travel.api.DriveSource;
import de.greluc.krt.profit.basetool.backend.travel.api.QuantumDrive;
import de.greluc.krt.profit.basetool.backend.travel.api.ShipDrive;
import java.util.Set;

/** Three drives of the game with their values of 4.10.0, one of each common size. */
public final class TestDrives {

  /** A size 1 drive. */
  public static final QuantumDrive BEACON =
      new QuantumDrive(161_410_900, 1_500, 9_393_000, 22_045_500, 4.4, 11.9);

  /** A size 2 drive. */
  public static final QuantumDrive HURACAN =
      new QuantumDrive(303_537_200, 84_000_000, 7_927_542, 10_993_710, 7.2, 16.2);

  /** A size 3 drive. */
  public static final QuantumDrive TS_2 =
      new QuantumDrive(509_717_800, 190_000_000, 5_075_606, 6_349_736, 6.3, 13.9);

  private TestDrives() {}

  /**
   * Fits a ship with a drive as it leaves the factory.
   *
   * @param values the drive's values
   * @return the ship's effective drive
   */
  public static ShipDrive.Known known(QuantumDrive values) {
    return new ShipDrive.Known(values, null, DriveSource.FACTORY, false, Set.of(), null);
  }
}
