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

import de.greluc.krt.profit.basetool.backend.catalogue.api.GameItemRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.api.QuantumDriveCatalogue;
import de.greluc.krt.profit.basetool.backend.catalogue.api.QuantumDriveFacts;
import de.greluc.krt.profit.basetool.backend.catalogue.api.QuantumDriveSupport;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipComponentType;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipType;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Reads quantum drives from the imported port trees and the item catalogue. */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
class StoredQuantumDriveCatalogue implements QuantumDriveCatalogue {

  /** The type of a quantum drive the way {@link LoadoutFitRule#takenTypes()} spells it. */
  private static final String DRIVE_TYPE =
      ShipComponentType.QUANTUM_DRIVE.getWikiType().toLowerCase(Locale.ROOT);

  private final ShipTypeLoadoutPortRepository ports;
  private final GameItemRepository gameItems;
  private final QuantumDriveRepository drives;

  @NotNull
  @Override
  public QuantumDriveSupport supportOf(@NotNull ShipType shipType) {
    List<ShipTypeLoadoutPort> tree = ports.findByShipTypeId(shipType.getId());
    if (tree.isEmpty()) {
      return Boolean.TRUE.equals(shipType.getIsQuantumCapable())
          ? QuantumDriveSupport.UNKNOWN_DRIVE
          : QuantumDriveSupport.NONE;
    }
    return tree.stream().anyMatch(StoredQuantumDriveCatalogue::takesDrive)
        ? QuantumDriveSupport.KNOWN_PORT
        : QuantumDriveSupport.NONE;
  }

  @Override
  public boolean isQuantumDrive(@NotNull UUID gameItemId) {
    return gameItems
        .findById(gameItemId)
        .filter(item ->
            ShipComponentType.fromWikiType(item.getWikiType()) == ShipComponentType.QUANTUM_DRIVE)
        .isPresent();
  }

  @NotNull
  @Override
  public List<QuantumDriveFacts> drives() {
    return drives.findAllOfType(ShipComponentType.QUANTUM_DRIVE.getWikiType());
  }

  private static boolean takesDrive(@NotNull ShipTypeLoadoutPort port) {
    return LoadoutFitRule.of(port, null).takenTypes().contains(DRIVE_TYPE);
  }
}
