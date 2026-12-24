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

import static org.assertj.core.api.Assertions.assertThat;

import de.greluc.krt.profit.basetool.backend.catalogue.api.QuantumDriveCatalogue;
import de.greluc.krt.profit.basetool.backend.catalogue.api.QuantumDriveSupport;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipType;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipTypeRepository;
import java.util.List;
import java.util.UUID;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.annotation.Transactional;

/** Which ship types take a quantum drive (REQ-TRADE-019). */
@SpringBootTest
@Transactional
class QuantumCapableShipTypesTest {

  @Autowired private ShipTypeRepository shipTypes;
  @Autowired private ShipTypeLoadoutPortRepository ports;
  @Autowired private QuantumDriveCatalogue catalogue;

  @ParameterizedTest
  @CsvSource({
    "QuantumDrive, false, true",
    "quantumdrive.QDRV, , true",
    "QuantumFuelTank, true, false",
    "Cooler, true, false",
    ", true, true",
    ", false, false",
    ", , false"
  })
  @DisplayName("the port tree decides, and UEX's flag only without one")
  void theTreeDecidesBeforeUex(
      @Nullable String portType, @Nullable Boolean uexFlag, boolean capable) {
    ShipType type = new ShipType();
    type.setName("Capable " + UUID.randomUUID());
    type.setIsQuantumCapable(uexFlag);
    shipTypes.saveAndFlush(type);
    if (portType != null) {
      ports.saveAndFlush(port(type, portType));
    }

    assertThat(catalogue.capableShipTypes().contains(type.getId())).isEqualTo(capable);
    assertThat(catalogue.supportOf(type) != QuantumDriveSupport.NONE).isEqualTo(capable);
  }

  private static ShipTypeLoadoutPort port(ShipType type, String takes) {
    ShipTypeLoadoutPort port = new ShipTypeLoadoutPort();
    port.setId(UUID.randomUUID());
    port.setShipTypeId(type.getId());
    port.setName("hardpoint");
    port.setTypes(List.of(takes));
    port.setFlags(List.of());
    port.setPortTags(List.of());
    port.setRequiredTags(List.of());
    return port;
  }
}
