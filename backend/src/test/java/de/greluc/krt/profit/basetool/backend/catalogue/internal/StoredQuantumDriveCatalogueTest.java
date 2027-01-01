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
import static org.mockito.Mockito.when;

import de.greluc.krt.profit.basetool.backend.catalogue.api.AcceptedItemTypes;
import de.greluc.krt.profit.basetool.backend.catalogue.api.QuantumDrivePort;
import de.greluc.krt.profit.basetool.backend.catalogue.api.QuantumDriveSupport;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipType;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.ShipTypeLoadoutPortRepository.DriveCandidate;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.projection.SpelAwareProxyProjectionFactory;

/** What is known of a ship type's quantum drive and its port (REQ-TRADE-017). */
@ExtendWith(MockitoExtension.class)
class StoredQuantumDriveCatalogueTest {

  private static final AcceptedItemTypes DRIVES = new AcceptedItemTypes(List.of("QuantumDrive"));

  @Mock private ShipTypeLoadoutPortRepository ports;
  @Mock private QuantumDriveRepository drives;
  private StoredQuantumDriveCatalogue catalogue;

  @BeforeEach
  void setUp() {
    catalogue = new StoredQuantumDriveCatalogue(new QuantumDriveReads(ports, drives));
  }

  private static List<DriveCandidate> candidates(ShipTypeLoadoutPort... ports) {
    var factory = new SpelAwareProxyProjectionFactory();
    return java.util.Arrays.stream(ports)
        .map(port -> factory.createProjection(DriveCandidate.class, port))
        .toList();
  }

  @Test
  @DisplayName("a port for a quantum drive makes the drive known, whatever UEX says")
  void aDrivePortIsKnown() {
    ShipType shipType = shipType(false);
    when(ports.findByShipTypeId(shipType.getId()))
        .thenReturn(List.of(port("Cooler"), port("QuantumDrive.QDRV")));

    assertThat(catalogue.supportOf(shipType)).isEqualTo(QuantumDriveSupport.KNOWN_PORT);
  }

  @Test
  @DisplayName("a port tree without a drive port means no drive, whatever UEX says")
  void aTreeWithoutADrivePortMeansNone() {
    ShipType shipType = shipType(true);
    when(ports.findByShipTypeId(shipType.getId())).thenReturn(List.of(port("Cooler")));

    assertThat(catalogue.supportOf(shipType)).isEqualTo(QuantumDriveSupport.NONE);
  }

  @ParameterizedTest
  @CsvSource({"true, UNKNOWN_DRIVE", "false, NONE", ", NONE"})
  @DisplayName("without a port tree UEX's flag decides, and the drive stays unknown")
  void withoutATreeUexDecides(@Nullable Boolean capable, QuantumDriveSupport expected) {
    ShipType shipType = shipType(capable);
    when(ports.findByShipTypeId(shipType.getId())).thenReturn(List.of());

    assertThat(catalogue.supportOf(shipType)).isEqualTo(expected);
  }

  @Test
  @DisplayName("the drive port is the one with an item, then the ship's own")
  void theDrivePortIsFound() {
    UUID typeId = UUID.randomUUID();
    ShipTypeLoadoutPort nested = drivePort(typeId, "a_nested");
    nested.setParentId(UUID.randomUUID());
    ShipTypeLoadoutPort empty = drivePort(typeId, "b_empty");
    ShipTypeLoadoutPort filled = drivePort(typeId, "c_filled");
    filled.setMinSize(1);
    filled.setMaxSize(2);
    filled.setGameItemId(UUID.randomUUID());
    ShipTypeLoadoutPort cooler = port("Cooler");
    cooler.setShipTypeId(typeId);
    cooler.setGameItemId(UUID.randomUUID());

    when(ports.findCandidatesTaking(Set.of(typeId), "quantumdrive"))
        .thenReturn(candidates(nested, empty, filled, cooler));
    assertThat(catalogue.portsOf(Set.of(typeId)))
        .isEqualTo(Map.of(typeId, new QuantumDrivePort(DRIVES, 1, 2, filled.getGameItemId())));

    empty.setMaxSize(3);
    when(ports.findCandidatesTaking(Set.of(typeId), "quantumdrive"))
        .thenReturn(candidates(nested, empty));
    assertThat(catalogue.portsOf(Set.of(typeId)))
        .isEqualTo(Map.of(typeId, new QuantumDrivePort(DRIVES, null, 3, null)));
  }

  @Test
  @DisplayName("a tree without a drive port has none, a type without a tree is absent")
  void aTreeWithoutADrivePortHasNone() {
    UUID withTree = UUID.randomUUID();
    UUID withoutTree = UUID.randomUUID();
    ShipTypeLoadoutPort cooler = port("Cooler");
    cooler.setShipTypeId(withTree);
    when(ports.findCandidatesTaking(Set.of(withTree, withoutTree), "quantumdrive"))
        .thenReturn(candidates(cooler));

    assertThat(catalogue.portsOf(Set.of(withTree, withoutTree)))
        .isEqualTo(Map.of(withTree, QuantumDrivePort.NONE));
    assertThat(catalogue.portsOf(Set.of())).isEmpty();
  }

  private static ShipTypeLoadoutPort drivePort(UUID shipTypeId, String name) {
    ShipTypeLoadoutPort port = port(DRIVES.entries().getFirst());
    port.setId(UUID.randomUUID());
    port.setShipTypeId(shipTypeId);
    port.setName(name);
    return port;
  }

  private static ShipType shipType(@Nullable Boolean quantumCapable) {
    ShipType shipType = new ShipType();
    shipType.setId(UUID.randomUUID());
    shipType.setIsQuantumCapable(quantumCapable);
    return shipType;
  }

  private static ShipTypeLoadoutPort port(String type) {
    ShipTypeLoadoutPort port = new ShipTypeLoadoutPort();
    port.setTypes(List.of(type));
    port.setFlags(List.of());
    port.setPortTags(List.of());
    port.setRequiredTags(List.of());
    return port;
  }
}
