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

package de.greluc.krt.profit.basetool.backend.travel.internal.drive;

import static de.greluc.krt.profit.basetool.backend.travel.internal.drive.DriveFactsBuilder.drive;
import static org.assertj.core.api.Assertions.assertThat;

import de.greluc.krt.profit.basetool.backend.catalogue.api.QuantumDriveFacts;
import de.greluc.krt.profit.basetool.backend.travel.TestDrives;
import de.greluc.krt.profit.basetool.backend.travel.api.QuantumDrive;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** Which values a drive flies with and what stands in for it (REQ-TRADE-016). */
class DriveTableTest {

  private static final QuantumDrive SLOW = new QuantumDrive(100, 10, 1, 8, 5, 30);
  private static final QuantumDrive MIDDLE = new QuantumDrive(200, 40, 3, 6, 7, 10);
  private static final QuantumDrive FAST = new QuantumDrive(300, 20, 2, 9, 6, 20);

  @Test
  @DisplayName("the substitute takes the median of each value over the drives of the size")
  void theSubstituteIsTheMedianPerValue() {
    DriveTable table =
        new DriveTable(
            List.of(drive(1, FAST), drive(1, SLOW), drive(1, MIDDLE), drive(2, TestDrives.TS_2)),
            null);

    assertThat(table.medianOfSize(1)).isEqualTo(new QuantumDrive(200, 20, 2, 8, 6, 20));
    assertThat(table.medianOfSize(2)).isEqualTo(TestDrives.TS_2);
  }

  @Test
  @DisplayName("of an even number of drives the two in the middle are averaged")
  void anEvenNumberIsAveraged() {
    DriveTable table = new DriveTable(List.of(drive(1, FAST), drive(1, SLOW)), null);

    assertThat(table.medianOfSize(1)).isEqualTo(new QuantumDrive(200, 15, 1.5, 8.5, 5.5, 25));
  }

  @Test
  @DisplayName("an incomplete, implausible, sizeless or withdrawn drive counts for no median")
  void onlyCompleteDrivesCount() {
    DriveTable table =
        new DriveTable(
            List.of(
                drive(1, MIDDLE),
                drive(1, true, null, 1.0, SLOW),
                drive(1, true, 50.0, 50.0, SLOW),
                drive(1, false, 5.0, 1.0, SLOW),
                drive(null, SLOW),
                drive(3, true, 50.0, null, SLOW)),
            null);

    assertThat(table.medianOfSize(1)).isEqualTo(MIDDLE);
    assertThat(table.medianOfSize(3)).isNull();
    assertThat(table.medianOfSize(4)).isNull();
    assertThat(table.medianOfSize(null)).isNull();
  }

  @Test
  @DisplayName("a drive without one of the six values has none the model can use")
  void aMissingValueMakesADriveUnusable() {
    Double value = 1.0;
    List<QuantumDriveFacts> incomplete =
        List.of(
            facts(null, value, value, value, value),
            facts(value, null, value, value, value),
            facts(value, value, null, value, value),
            facts(value, value, value, null, value),
            facts(value, value, value, value, null));

    assertThat(incomplete).allMatch(drive -> DriveTable.valuesOf(drive, 2.0) == null);
    QuantumDriveFacts complete = facts(value, value, value, value, value);
    assertThat(DriveTable.valuesOf(complete, null)).isNull();
    assertThat(DriveTable.valuesOf(complete, 2.0)).isEqualTo(new QuantumDrive(2, 1, 1, 1, 1, 1));
  }

  @Test
  @DisplayName("a drive is found by its item, another item is not")
  void aDriveIsFoundByItsItem() {
    QuantumDriveFacts drive = drive(1, SLOW);
    DriveTable table = new DriveTable(List.of(drive), null);

    assertThat(table.find(drive.gameItemId())).isEqualTo(drive);
    assertThat(table.find(UUID.randomUUID())).isNull();
    assertThat(table.find(null)).isNull();
  }

  private static QuantumDriveFacts facts(
      Double engageSpeed, Double stageOne, Double stageTwo, Double spoolUp, Double cooldown) {
    return new QuantumDriveFacts(
        UUID.randomUUID(), null, 1, true, 2.0, engageSpeed, stageOne, stageTwo, spoolUp, cooldown);
  }
}
