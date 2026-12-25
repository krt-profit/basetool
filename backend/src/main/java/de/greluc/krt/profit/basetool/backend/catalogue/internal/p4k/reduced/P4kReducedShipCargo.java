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

package de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.reduced;

import de.greluc.krt.profit.basetool.backend.catalogue.api.P4kValueOrigin;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kCargoMount;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kCargoPurpose;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kShipCargo;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kSourced;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import tools.jackson.databind.JsonNode;

/**
 * Reads the {@code cargo} of {@code projections.shipBaseFacts}: the capacities by purpose and the
 * mounted grids with their place in the ship's loadout (REQ-P4K-031).
 */
final class P4kReducedShipCargo {

  /** The cargo by ship GUID; the first row of a GUID counts. */
  private final Map<String, Facts> ships = new HashMap<>();

  /**
   * The cargo facts of one ship.
   *
   * @param freight the normal cargo capacity
   * @param cargo the other capacities and the mounts
   * @param freightMounts the freight grids, or {@code null} when the catalogue does not tell them
   *     all
   */
  private record Facts(
      @NotNull P4kSourced<Double> freight,
      @NotNull P4kShipCargo cargo,
      @Nullable List<FreightMount> freightMounts) {}

  /**
   * One freight grid a ship mounts.
   *
   * @param position the place of the mount, or {@code null} when it is not stated
   * @param origin the origin of the statement that it is freight
   */
  record FreightMount(@Nullable P4kReducedPortPosition position, @NotNull P4kValueOrigin origin) {}

  /**
   * Takes one row; the first row of a ship counts.
   *
   * @param row the {@code projections.shipBaseFacts} row
   */
  void accept(@NotNull JsonNode row) {
    String guid = P4kReducedCells.text(row.get("shipGuid"));
    if (guid != null) {
      ships.computeIfAbsent(guid, _ -> facts(row));
    }
  }

  /**
   * Returns the normal cargo capacity of a ship.
   *
   * @param shipGuid the ship's GUID, or {@code null}
   * @return the complete freight in SCU, absent while the catalogue leaves it open
   */
  @NotNull
  P4kSourced<Double> freight(@Nullable String shipGuid) {
    Facts facts = shipGuid == null ? null : ships.get(shipGuid);
    return facts == null ? P4kSourced.absent() : facts.freight();
  }

  /**
   * Returns what the grids of a ship hold besides the normal cargo.
   *
   * @param shipGuid the ship's GUID, or {@code null}
   * @return the facts, {@link P4kShipCargo#UNSTATED} for a ship without facts
   */
  @NotNull
  P4kShipCargo of(@Nullable String shipGuid) {
    Facts facts = shipGuid == null ? null : ships.get(shipGuid);
    return facts == null ? P4kShipCargo.UNSTATED : facts.cargo();
  }

  /**
   * Lists the freight grids a ship mounts, several of one definition one by one.
   *
   * @param shipGuid the ship's GUID
   * @return the freight mounts; {@code null} when the purpose of a mount is open, and when the
   *     loadout is unresolved while the freight total is incomplete
   */
  @Nullable
  List<FreightMount> freightMounts(@NotNull String shipGuid) {
    Facts facts = ships.get(shipGuid);
    return facts == null ? null : facts.freightMounts();
  }

  /**
   * Reads the cargo of one row.
   *
   * @param row the row
   * @return the facts
   */
  @NotNull
  private static Facts facts(@NotNull JsonNode row) {
    JsonNode cargo = P4kReducedCells.field(row, "cargo");
    boolean installedComplete = Boolean.TRUE.equals(P4kReducedCells.bool(cargo.get("scuComplete")));
    P4kSourced<Double> installed = P4kReducedCells.sourcedNumber(cargo.get("scu"));
    Long ship = P4kReducedCells.whole(row.get("shipRecordIndex"));
    List<JsonNode> rows = P4kReducedCells.list(cargo.get("mounts"));
    List<P4kCargoMount> mounts = new ArrayList<>(rows.size());
    List<FreightMount> freight = new ArrayList<>();
    Boolean freightComplete =
        P4kReducedCells.bool(P4kReducedCells.field(cargo, "freight").get("complete"));
    boolean told =
        Boolean.TRUE.equals(freightComplete)
            || Boolean.FALSE.equals(P4kReducedCells.bool(cargo.get("unresolvedLoadout")));
    for (JsonNode cell : rows) {
      P4kReducedPortPosition position = P4kReducedPortPosition.read(ship, cell.get("position"));
      P4kCargoMount mount =
          new P4kCargoMount(
              position == null ? null : position.port(),
              P4kReducedCells.sourcedText(cell.get("purpose")));
      mounts.add(mount);
      P4kCargoPurpose purpose = mount.knownPurpose();
      told &= purpose != null;
      if (purpose == P4kCargoPurpose.FREIGHT) {
        freight.add(new FreightMount(position, mount.purpose().origin()));
      }
    }
    return new Facts(
        role(P4kReducedCells.field(cargo, "freight")),
        new P4kShipCargo(
            freightComplete,
            installedComplete || installed.value() == null ? installed : P4kSourced.absent(),
            role(P4kReducedCells.field(cargo, "crafting")),
            role(P4kReducedCells.field(cargo, "mining")),
            mounts),
        told ? List.copyOf(freight) : null);
  }

  /**
   * Reads the capacity of one purpose, plain values that share one marker.
   *
   * @param role the role's object, a missing node when the ship states no cargo
   * @return the capacity, absent while its total is incomplete
   */
  @NotNull
  private static P4kSourced<Double> role(@NotNull JsonNode role) {
    return Boolean.TRUE.equals(P4kReducedCells.bool(role.get("complete")))
        ? P4kSourced.of(P4kReducedCells.number(role.get("scu")), P4kReducedCells.markedOrigin(role))
        : P4kSourced.absent();
  }
}
