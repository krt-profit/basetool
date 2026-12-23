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

import de.greluc.krt.profit.basetool.backend.catalogue.api.GameItem;
import de.greluc.krt.profit.basetool.backend.catalogue.api.GameItemRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.api.QuantumDriveSupport;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipType;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

/** What is known of a ship type's quantum drive, and which items are one (REQ-TRADE-017). */
@ExtendWith(MockitoExtension.class)
class StoredQuantumDriveCatalogueTest {

  @Mock private ShipTypeLoadoutPortRepository ports;
  @Mock private GameItemRepository gameItems;
  @InjectMocks private StoredQuantumDriveCatalogue catalogue;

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

  @ParameterizedTest
  @CsvSource({"QuantumDrive, true", "JumpDrive, false", ", false"})
  @DisplayName("only an item of the drive type is a quantum drive")
  void onlyADriveIsADrive(@Nullable String type, boolean expected) {
    GameItem item = new GameItem();
    item.setWikiType(type);
    UUID id = UUID.randomUUID();
    when(gameItems.findById(id)).thenReturn(Optional.of(item));

    assertThat(catalogue.isQuantumDrive(id)).isEqualTo(expected);
  }

  @Test
  @DisplayName("an unknown item is no quantum drive")
  void anUnknownItemIsNoDrive() {
    UUID id = UUID.randomUUID();
    when(gameItems.findById(id)).thenReturn(Optional.empty());

    assertThat(catalogue.isQuantumDrive(id)).isFalse();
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
