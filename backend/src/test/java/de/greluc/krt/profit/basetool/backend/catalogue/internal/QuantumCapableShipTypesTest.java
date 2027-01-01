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
import de.greluc.krt.profit.basetool.backend.catalogue.api.QuantumDrivePort;
import de.greluc.krt.profit.basetool.backend.catalogue.api.QuantumDriveSupport;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipType;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipTypeRepository;
import de.greluc.krt.profit.basetool.backend.support.StatementCounter;
import jakarta.persistence.EntityManager;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.hibernate.Session;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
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
  @Autowired private EntityManager entities;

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
    ShipType type = shipType(uexFlag);
    if (portType != null) {
      ports.saveAndFlush(port(type, portType));
    }

    assertThat(catalogue.capableShipTypes().contains(type.getId())).isEqualTo(capable);
    assertThat(catalogue.supportOf(type) != QuantumDriveSupport.NONE).isEqualTo(capable);
  }

  @Test
  @DisplayName(
      "one scalar query distinguishes a missing tree, a different port and the selected drive")
  void readsDriveCandidatesAndTreePresenceOnly() throws Exception {
    ShipType flying = shipType(false);
    ShipType grounded = shipType(true);
    ShipType unknown = shipType(true);
    for (int i = 0; i < 32; i++) {
      entities.persist(port(flying, "Cooler"));
      entities.persist(port(grounded, "QuantumFuelTank"));
    }
    ShipTypeLoadoutPort first = port(flying, "Cooler", "qUantumDrive.QDRV");
    first.setName("a");
    first.setMaxSize(3);
    entities.persist(first);
    entities.persist(port(flying, "QuantumDrive"));
    entities.flush();
    entities.clear();

    var ids = Set.of(flying.getId(), grounded.getId(), unknown.getId());
    var read = StatementCounter.measured(() -> catalogue.portsOf(ids));

    assertThat(read.statements()).isEqualTo(1);
    assertThat(read.result()).containsOnlyKeys(flying.getId(), grounded.getId());
    assertThat(read.result().get(flying.getId()).maxSize()).isEqualTo(3);
    assertThat(read.result().get(grounded.getId())).isEqualTo(QuantumDrivePort.NONE);
    assertThat(entities.unwrap(Session.class).getStatistics().getEntityCount()).isZero();
    assertThat(ports.findCandidatesTaking(ids, "quantumdrive")).hasSize(4);
  }

  private ShipType shipType(@Nullable Boolean uexFlag) {
    ShipType type = new ShipType();
    type.setName("Capable " + UUID.randomUUID());
    type.setIsQuantumCapable(uexFlag);
    return shipTypes.saveAndFlush(type);
  }

  private static ShipTypeLoadoutPort port(ShipType type, String... takes) {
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
