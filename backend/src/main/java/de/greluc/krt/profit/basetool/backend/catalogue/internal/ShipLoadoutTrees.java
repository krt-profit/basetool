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

import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kGameTexts;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kKind;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kShipDto;
import jakarta.persistence.EntityManager;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;

/** One run's pass over the ship loadouts (REQ-P4K-040), stored per ship type. */
final class ShipLoadoutTrees extends LoadoutTrees<ShipTypeLoadoutPort> {

  /** The ship types' ports. */
  private final ShipTypeLoadoutPortRepository portRepository;

  /** The ship types' tree digests. */
  private final ShipTypeLoadoutDigestRepository digestRepository;

  /**
   * Starts the pass.
   *
   * @param ships the ship types by P4K GUID
   * @param items the items by P4K GUID
   * @param records the catalogue's ships, for the report rows
   * @param texts the catalogue's texts by key
   * @param context the run
   * @param entityManager the persistence context the trees are written through
   * @param portRepository the ship types' ports
   * @param digestRepository the ship types' tree digests
   */
  ShipLoadoutTrees(
      @NotNull P4kRowIds ships,
      @NotNull P4kRowIds items,
      @NotNull List<P4kShipDto> records,
      @NotNull P4kGameTexts texts,
      @NotNull P4kImportContext context,
      @NotNull EntityManager entityManager,
      @NotNull ShipTypeLoadoutPortRepository portRepository,
      @NotNull ShipTypeLoadoutDigestRepository digestRepository) {
    super(
        P4kKind.SHIP,
        ships,
        items,
        records,
        context,
        storedDigests(digestRepository),
        entityManager,
        texts);
    this.portRepository = portRepository;
    this.digestRepository = digestRepository;
  }

  /**
   * Reads the stored digest of every ship type's tree.
   *
   * @param digestRepository the ship types' tree digests
   * @return the digests by ship type
   */
  @NotNull
  private static Map<UUID, byte[]> storedDigests(
      @NotNull ShipTypeLoadoutDigestRepository digestRepository) {
    Map<UUID, byte[]> byShipType = new HashMap<>();
    for (ShipTypeLoadoutDigestRepository.StoredDigest stored : digestRepository.findAllDigests()) {
      byShipType.put(stored.getShipTypeId(), stored.getDigest());
    }
    return byShipType;
  }

  @NotNull
  @Override
  ShipTypeLoadoutPort newPort(@NotNull UUID ownerId) {
    ShipTypeLoadoutPort port = new ShipTypeLoadoutPort();
    port.setShipTypeId(ownerId);
    return port;
  }

  @NotNull
  @Override
  Object newDigest(@NotNull UUID ownerId, byte @NotNull [] digest) {
    return new ShipTypeLoadoutDigest(ownerId, digest);
  }

  @Override
  void deleteTrees(@NotNull List<UUID> ownerIds) {
    portRepository.deleteTrees(ownerIds);
    deleteDigests(ownerIds);
  }

  @Override
  void deleteDigests(@NotNull List<UUID> ownerIds) {
    digestRepository.deleteDigests(ownerIds);
  }

  @NotNull
  @Override
  List<UUID> portOwners() {
    return portRepository.findShipTypeIds();
  }

  @NotNull
  @Override
  P4kRowAttestations attestations(@NotNull EntityManager entityManager) {
    return new P4kRowAttestations(
        entityManager, ShipTypeLoadoutPort.class, "shipTypeId", PORT_ORIGINS);
  }

  @Override
  void counted(int ports) {
    context().getReport().loadoutWritten(ports);
  }
}
