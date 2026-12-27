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

import de.greluc.krt.profit.basetool.backend.catalogue.api.CargoPurpose;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kCargoMount;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kCargoPurpose;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kGameTexts;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kKind;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kPortPath;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kRecord;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kShipCargo;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kShipDto;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kSourced;
import jakarta.persistence.EntityManager;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.stream.Collectors;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/** One run's pass over the ship loadouts (REQ-P4K-040), stored per ship type. */
final class ShipLoadoutTrees extends LoadoutTrees<ShipTypeLoadoutPort> {

  /** The ship types' ports. */
  private final ShipTypeLoadoutPortRepository portRepository;

  /** The ship types' tree digests. */
  private final ShipTypeLoadoutDigestRepository digestRepository;

  /** The stored purposes, read once when the catalogue leaves one open. */
  @Nullable private Map<PurposeKey, CargoPurpose> storedPurposes;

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
        portRepository.findShipTypeIds(),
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

  /**
   * Sets the purposes of the ship's cargo grids. A purpose the catalogue does not state, and every
   * other one of a ship whose mounts it does not tell in full or whose record it lacks, stays when
   * the port still holds the same item, without its origin.
   */
  @Override
  void complete(
      @NotNull UUID ownerId, @NotNull P4kRecord owner, @NotNull List<ShipTypeLoadoutPort> ports) {
    P4kShipCargo cargo = owner instanceof P4kShipDto ship ? ship.cargo() : P4kShipCargo.UNSTATED;
    P4kSourced<List<P4kCargoMount>> mounts = cargo.mounts();
    List<P4kCargoMount> read = Objects.requireNonNullElse(mounts.readable(), List.of());
    if (read.isEmpty() && !mounts.keepsStored()) {
      return;
    }
    Map<P4kPortPath, ShipTypeLoadoutPort> byPath = byPath(ports);
    if (mounts.keepsStored()) {
      byPath.forEach((place, port) -> keepPurpose(ownerId, place, port));
    }
    for (P4kCargoMount mount : read) {
      P4kPortPath place = mount.port();
      ShipTypeLoadoutPort port = place == null ? null : byPath.get(place);
      if (place == null || port == null) {
        continue;
      }
      P4kCargoPurpose purpose = mount.knownPurpose();
      if (purpose != null) {
        port.setCargoPurpose(purpose.toCargoPurpose());
        port.setCargoPurposeValueOrigin(mount.purpose().origin());
      } else {
        keepPurpose(ownerId, place, port);
      }
    }
  }

  /** Gives a port the stored purpose in an APPLY; a preview compares no tree. */
  private void keepPurpose(
      @NotNull UUID shipTypeId, @NotNull P4kPortPath place, @NotNull ShipTypeLoadoutPort port) {
    if (context().isApply()) {
      port.setCargoPurpose(storedPurpose(shipTypeId, place, port.getItemGuid()));
    }
  }

  /**
   * Names each port of a tree by its place.
   *
   * @param ports the ports, every parent before its children
   * @return the ports by place
   */
  @NotNull
  private static Map<P4kPortPath, ShipTypeLoadoutPort> byPath(
      @NotNull List<ShipTypeLoadoutPort> ports) {
    Map<UUID, List<Integer>> ordinals = HashMap.newHashMap(ports.size());
    Map<P4kPortPath, ShipTypeLoadoutPort> byPath = HashMap.newHashMap(ports.size());
    for (ShipTypeLoadoutPort port : ports) {
      List<Integer> path = new ArrayList<>();
      if (port.getParentId() != null) {
        path.addAll(ordinals.getOrDefault(port.getParentId(), List.of()));
      }
      path.add(port.getPosition());
      ordinals.put(port.getId(), path);
      byPath.put(new P4kPortPath(path), port);
    }
    return byPath;
  }

  @Nullable
  private CargoPurpose storedPurpose(
      @NotNull UUID shipTypeId, @NotNull P4kPortPath path, @Nullable UUID itemGuid) {
    if (storedPurposes == null) {
      storedPurposes = new HashMap<>();
      for (ShipTypeLoadoutPortRepository.StoredPurpose stored : portRepository.findPurposes()) {
        storedPurposes.put(
            new PurposeKey(stored.getShipTypeId(), stored.getPath(), stored.getItemGuid()),
            CargoPurpose.valueOf(stored.getPurpose()));
      }
    }
    String dotted = path.ordinals().stream().map(String::valueOf).collect(Collectors.joining("."));
    return storedPurposes.get(new PurposeKey(shipTypeId, dotted, itemGuid));
  }

  /**
   * A port of a stored tree with its item.
   *
   * @param shipTypeId the ship type
   * @param path the port's place, joined by dots
   * @param itemGuid the item it holds, or {@code null}
   */
  private record PurposeKey(
      @NotNull UUID shipTypeId, @NotNull String path, @Nullable UUID itemGuid) {}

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
  P4kRowAttestations attestations(@NotNull EntityManager entityManager) {
    return new P4kRowAttestations(
        entityManager, ShipTypeLoadoutPort.class, "shipTypeId", PORT_ORIGINS);
  }

  @Override
  void counted(int ports) {
    context().getReport().loadoutWritten(ports);
  }
}
