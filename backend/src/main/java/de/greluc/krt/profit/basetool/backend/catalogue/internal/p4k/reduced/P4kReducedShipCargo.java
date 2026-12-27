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
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kClosedSet;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kGap;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kShipCargo;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kSourced;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.Function;
import java.util.function.Supplier;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import tools.jackson.databind.JsonNode;

/**
 * Reads the {@code cargo} of {@code projections.shipBaseFacts}: the capacities by purpose and the
 * mounted grids with their place in the ship's loadout (REQ-P4K-031).
 */
final class P4kReducedShipCargo {

  /** The purpose of the normal cargo. */
  private static final String FREIGHT = "freight";

  /** The field holding the record number of the ship. */
  private static final String SHIP_INDEX = "shipRecordIndex";

  /** The cargo by ship GUID; the first row of a GUID counts. */
  private final Map<String, Facts> ships = new HashMap<>();

  private final P4kReducedRecordNumbers<Long> numbers = new P4kReducedRecordNumbers<>();

  /**
   * The cargo facts of one ship.
   *
   * @param freight the normal cargo capacity
   * @param cargo the other capacities and the mounts
   * @param freightMounts the freight grids, without a value when the catalogue does not tell them
   *     all
   */
  private record Facts(
      @NotNull P4kSourced<Double> freight,
      @NotNull P4kShipCargo cargo,
      @NotNull P4kSourced<List<FreightMount>> freightMounts) {}

  /**
   * One mount.
   *
   * @param position its place, or {@code null} when the source leaves it out
   * @param purpose what the ship uses it for
   */
  private record Mount(
      @Nullable P4kReducedPortPosition position, @NotNull P4kSourced<String> purpose) {}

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
    if (guid != null && !ships.containsKey(guid)) {
      ships.put(guid, facts(row));
      numbers.accept(P4kReducedCells.whole(row.get(SHIP_INDEX)));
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
   * @return the freight mounts; {@link P4kGap#UNREADABLE} when something of a mount cannot be read,
   *     {@link P4kGap#UNKNOWN} when the purpose of a mount is open, when the loadout is unresolved
   *     while the freight total is incomplete, and when another ship states the same record number,
   *     by which the grids at the ports name their ship
   */
  @NotNull
  P4kSourced<List<FreightMount>> freightMounts(@NotNull String shipGuid) {
    Facts facts = ships.get(shipGuid);
    return facts == null || sharesItsNumber(facts)
        ? P4kSourced.missing(P4kGap.UNKNOWN)
        : facts.freightMounts();
  }

  private boolean sharesItsNumber(@NotNull Facts facts) {
    return Objects.requireNonNullElse(facts.freightMounts().value(), List.<FreightMount>of())
        .stream()
        .map(FreightMount::position)
        .filter(Objects::nonNull)
        .anyMatch(position -> numbers.isRepeated(position.shipRecordIndex()));
  }

  /**
   * Reads the cargo of one row.
   *
   * @param row the row
   * @return the facts
   */
  @NotNull
  private static Facts facts(@NotNull JsonNode row) {
    JsonNode cargo = row.get("cargo");
    P4kSourced<List<Mount>> mounts = mounts(row);
    P4kSourced<Boolean> freightComplete =
        roleValue(cargo, FREIGHT, "complete", P4kReducedCells::sourcedBool);
    return new Facts(
        role(cargo, FREIGHT),
        new P4kShipCargo(
            freightComplete.value(),
            installed(cargo),
            role(cargo, "crafting"),
            role(cargo, "mining"),
            P4kSourced.mapEntries(
                mounts,
                mount ->
                    new P4kCargoMount(
                        mount.position() == null ? null : mount.position().port(),
                        mount.purpose()))),
        freightGrids(
            mounts,
            Boolean.TRUE.equals(freightComplete.value())
                || Boolean.FALSE.equals(
                    P4kReducedCells.bool(P4kReducedCells.child(cargo, "unresolvedLoadout")))));
  }

  /**
   * Reads the grids of a ship, which only tell together what it mounts.
   *
   * @param row the row
   * @return the mounts, without a value when the place or the purpose of one cannot be read
   */
  @NotNull
  private static P4kSourced<List<Mount>> mounts(@NotNull JsonNode row) {
    P4kSourced<Long> ship = P4kReducedCells.sourcedWhole(row.get(SHIP_INDEX));
    return P4kReducedCells.sourcedIn(
        row.get("cargo"),
        "mounts",
        list ->
            P4kReducedEntry.readList(
                list,
                mount ->
                    new Mount(
                        mount.sourced("position", cell -> position(ship, cell)).value(),
                        mount.sourced("purpose", P4kReducedCells::sourcedText))));
  }

  @NotNull
  private static P4kSourced<P4kReducedPortPosition> position(
      @NotNull P4kSourced<Long> ship, @NotNull JsonNode cell) {
    P4kReducedPortPosition position = P4kReducedPortPosition.read(ship.value(), cell);
    if (position != null) {
      return new P4kSourced<>(position, P4kReducedCells.strictest(cell));
    }
    return P4kSourced.missing(Objects.requireNonNullElse(ship.gap(), P4kReducedCells.gap(cell)));
  }

  /**
   * Picks the freight grids.
   *
   * @param mounts every grid of the ship
   * @param all whether the catalogue tells that these are all
   * @return the freight grids
   */
  @NotNull
  private static P4kSourced<List<FreightMount>> freightGrids(
      @NotNull P4kSourced<List<Mount>> mounts, boolean all) {
    if (mounts.value() == null) {
      return P4kSourced.missing(Objects.requireNonNullElse(mounts.gap(), P4kGap.UNKNOWN));
    }
    List<FreightMount> freight = new ArrayList<>();
    boolean told = all;
    for (Mount mount : mounts.value()) {
      P4kCargoPurpose purpose = P4kClosedSet.parse(P4kCargoPurpose.class, mount.purpose().value());
      told &= purpose != null;
      if (purpose == P4kCargoPurpose.FREIGHT) {
        freight.add(new FreightMount(mount.position(), mount.purpose().origin()));
      }
    }
    return told
        ? new P4kSourced<>(List.copyOf(freight), mounts.origin())
        : P4kSourced.missing(P4kGap.UNKNOWN);
  }

  /**
   * Reads the capacity of every grid together.
   *
   * @param cargo the {@code cargo} object, or {@code null}
   * @return the capacity, absent while its total is incomplete and as unreadable as the statement
   *     whether it is
   */
  @NotNull
  private static P4kSourced<Double> installed(@Nullable JsonNode cargo) {
    return whenComplete(
        P4kReducedCells.sourcedIn(cargo, "scuComplete", P4kReducedCells::sourcedBool),
        () -> P4kReducedCells.sourcedIn(cargo, "scu", P4kReducedCells::sourcedNumber));
  }

  /**
   * Reads the capacity of one purpose, plain values that share one marker.
   *
   * @param cargo the {@code cargo} object, or {@code null}
   * @param role the purpose
   * @return the capacity, absent while its total is incomplete and as unreadable as the statement
   *     whether it is
   */
  @NotNull
  private static P4kSourced<Double> role(@Nullable JsonNode cargo, @NotNull String role) {
    return whenComplete(
        roleValue(cargo, role, "complete", P4kReducedCells::sourcedBool),
        () -> roleValue(cargo, role, "scu", P4kReducedCells::sourcedNumber));
  }

  @NotNull
  private static P4kSourced<Double> whenComplete(
      @NotNull P4kSourced<Boolean> complete, @NotNull Supplier<P4kSourced<Double>> scu) {
    if (complete.value() == null) {
      return P4kSourced.missing(Objects.requireNonNullElse(complete.gap(), P4kGap.UNSTATED));
    }
    return complete.value() ? scu.get() : P4kSourced.absent();
  }

  @NotNull
  private static <T> P4kSourced<T> roleValue(
      @Nullable JsonNode cargo,
      @NotNull String role,
      @NotNull String name,
      @NotNull Function<JsonNode, P4kSourced<T>> reader) {
    return P4kReducedCells.sourcedIn(
        cargo,
        role,
        object ->
            P4kReducedCells.sourcedIn(
                object, name, value -> P4kReducedCells.withOriginOf(reader.apply(value), object)));
  }
}
