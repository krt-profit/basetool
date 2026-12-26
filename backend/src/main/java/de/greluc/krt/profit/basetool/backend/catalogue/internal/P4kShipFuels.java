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

import de.greluc.krt.profit.basetool.backend.catalogue.api.P4kValueOrigin;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kCatalogue;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kCatalogueHead;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kGap;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kGuids;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kItemDto;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kKind;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kLoadoutDto;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kLoadoutPortDto;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kPortTypeDto;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kShipDto;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kShipFuel;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kSourced;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Derives each ship's fuel capacity from the fuel tanks of its default loadout (REQ-P4K-031,
 * REQ-P4K-100): the hydrogen capacity from the items of type {@value #HYDROGEN_TANK}, the quantum
 * fuel capacity from those of type {@value #QUANTUM_TANK}. External tanks carry fuel for other
 * ships and do not count. A ship's capacity is derived only while the items, the loadouts and the
 * fuel tanks are complete; it stays unstated when a port that admits a fuel tank holds an occupant
 * the catalogue cannot name or a tank whose capacity is unreadable, and a fuel with no tank in the
 * loadout stays unstated as well.
 */
final class P4kShipFuels {

  /** The item type of a hydrogen fuel tank. */
  static final String HYDROGEN_TANK = "FuelTank";

  /** The item type of a quantum fuel tank. */
  static final String QUANTUM_TANK = "QuantumFuelTank";

  /** The port types that admit a tank the sums count. */
  private static final Set<String> TANK_TYPES = Set.of(HYDROGEN_TANK, QUANTUM_TANK);

  /** The scale the sums are rounded to, that of {@code ship_type.scu}. */
  private static final int SCALE = 3;

  /** Non-instantiable holder of static helpers. */
  private P4kShipFuels() {}

  /**
   * Returns the catalogue with each ship's derived fuel capacity; a catalogue whose items, loadouts
   * or fuel tanks are not complete is returned as it is.
   *
   * @param catalogue the catalogue
   * @param loadouts its loadouts, read in one pass
   * @return the catalogue whose ships carry their fuel capacity
   */
  @NotNull
  static P4kCatalogue attach(
      @NotNull P4kCatalogue catalogue, @NotNull P4kLoadoutReconciler.LoadoutStream loadouts) {
    P4kCatalogueHead head = catalogue.head();
    if (!head.isComplete(P4kKind.ITEM)
        || !head.isComplete(P4kCatalogue.LOADOUTS)
        || !head.isComplete(P4kCatalogue.FUEL_TANKS)) {
      return catalogue;
    }
    Map<UUID, P4kItemDto> items = new HashMap<>();
    for (P4kItemDto item : catalogue.items()) {
      UUID guid = item.parsedGuid();
      if (guid != null) {
        items.putIfAbsent(guid, item);
      }
    }
    Map<UUID, P4kShipFuel> byShip = new HashMap<>();
    loadouts.forEach(loadout -> derive(loadout, items, byShip));
    if (byShip.isEmpty()) {
      return catalogue;
    }
    return catalogue.mapRecords(P4kKind.SHIP, record -> withFuel((P4kShipDto) record, byShip));
  }

  /**
   * Derives the fuel capacity of a ship's loadout; the first loadout of a ship counts.
   *
   * @param loadout the loadout
   * @param items the catalogue's items by GUID
   * @param byShip receives the capacity by ship GUID
   */
  private static void derive(
      @NotNull P4kLoadoutDto loadout,
      @NotNull Map<UUID, P4kItemDto> items,
      @NotNull Map<UUID, P4kShipFuel> byShip) {
    UUID ship = loadout.isShip() ? P4kGuids.parse(loadout.entityGuid()) : null;
    if (ship == null || byShip.containsKey(ship)) {
      return;
    }
    Sum sum = new Sum(items, !loadout.isWhole());
    sum.add(listOf(loadout.ports()));
    byShip.put(ship, sum.fuel());
  }

  /**
   * Returns a ship with its derived fuel capacity.
   *
   * @param ship the ship
   * @param byShip the capacity by ship GUID
   * @return the ship with its capacity, or the ship itself when its loadout is not listed
   */
  @NotNull
  private static P4kShipDto withFuel(
      @NotNull P4kShipDto ship, @NotNull Map<UUID, P4kShipFuel> byShip) {
    UUID guid = ship.parsedGuid();
    P4kShipFuel fuel = guid == null ? null : byShip.get(guid);
    return fuel == null ? ship : ship.withFuel(fuel);
  }

  /**
   * Returns the list a catalogue array binds to.
   *
   * @param ports the array, or {@code null}
   * @return the array, empty for {@code null}
   */
  @NotNull
  private static List<P4kLoadoutPortDto> listOf(@Nullable List<P4kLoadoutPortDto> ports) {
    return ports == null ? List.of() : ports;
  }

  /** The running sums of one loadout. */
  private static final class Sum {

    /** The catalogue's items by GUID. */
    private final Map<UUID, P4kItemDto> items;

    /** The hydrogen capacity. */
    private final Fuel hydrogen = new Fuel();

    /** The quantum fuel capacity. */
    private final Fuel quantum = new Fuel();

    /** Whether a port leaves the sums unknown. */
    private boolean unknown;

    /**
     * Starts the sums of one loadout.
     *
     * @param items the catalogue's items by GUID
     * @param unknown whether the loadout is not whole
     */
    private Sum(@NotNull Map<UUID, P4kItemDto> items, boolean unknown) {
      this.items = items;
      this.unknown = unknown;
    }

    /**
     * Adds sibling ports with their nested ports.
     *
     * @param ports the ports
     */
    private void add(@NotNull List<P4kLoadoutPortDto> ports) {
      for (P4kLoadoutPortDto port : ports) {
        add(port);
        add(listOf(port.ports()));
      }
    }

    /**
     * Adds the tank one port holds.
     *
     * @param port the port
     */
    private void add(@NotNull P4kLoadoutPortDto port) {
      UUID guid = P4kGuids.parse(port.itemGuid().value());
      P4kItemDto item = guid == null ? null : items.get(guid);
      if (item == null) {
        boolean holdsUnknown =
            guid != null || port.itemGuid().gap() == P4kGap.UNREADABLE || port.unresolved() != null;
        unknown |= holdsUnknown && admitsTank(port);
        return;
      }
      String type = item.type().value();
      unknown |= item.type().keepsStored() && admitsTank(port);
      if (HYDROGEN_TANK.equals(type)) {
        take(hydrogen, item, port);
      } else if (QUANTUM_TANK.equals(type)) {
        take(quantum, item, port);
      }
    }

    /**
     * Adds a tank's capacity to the sum of its fuel; a tank without containers holds none.
     *
     * @param fuel the sum
     * @param tank the tank
     * @param port the port holding it
     */
    private void take(
        @NotNull Fuel fuel, @NotNull P4kItemDto tank, @NotNull P4kLoadoutPortDto port) {
      P4kSourced<Double> capacity = tank.fuelCapacityScu();
      if (capacity == null) {
        return;
      }
      Double scu = capacity.value();
      if (scu == null) {
        unknown = true;
        return;
      }
      fuel.add(scu, capacity.origin().and(port.origin()));
    }

    /**
     * Returns the loadout's capacity.
     *
     * @return the sums, or {@link P4kShipFuel#UNSTATED} when a port left them unknown
     */
    @NotNull
    private P4kShipFuel fuel() {
      return unknown || !hydrogen.isFinite() || !quantum.isFinite()
          ? P4kShipFuel.UNSTATED
          : new P4kShipFuel(hydrogen.sum(), quantum.sum());
    }

    /**
     * Whether a port admits a tank the sums count.
     *
     * @param port the port
     * @return {@code true} when one of its types is a counted tank type
     */
    private static boolean admitsTank(@NotNull P4kLoadoutPortDto port) {
      List<P4kPortTypeDto> types = port.types();
      return types != null
          && types.stream()
              .filter(Objects::nonNull)
              .map(P4kPortTypeDto::type)
              .filter(Objects::nonNull)
              .anyMatch(TANK_TYPES::contains);
    }
  }

  /** The running sum of one fuel. */
  private static final class Fuel {

    /** The capacity so far in SCU. */
    private BigDecimal scu = BigDecimal.ZERO;

    /** The strictest origin of the capacities so far. */
    private P4kValueOrigin origin = P4kValueOrigin.UNENCRYPTED;

    /** Whether a tank added to the sum. */
    private boolean mounted;

    /**
     * Adds one tank.
     *
     * @param capacity its capacity in SCU
     * @param tankOrigin the origin of its capacity and of the port holding it
     */
    private void add(double capacity, @NotNull P4kValueOrigin tankOrigin) {
      scu = scu.add(BigDecimal.valueOf(capacity));
      origin = origin.and(tankOrigin);
      mounted = true;
    }

    private boolean isFinite() {
      return Double.isFinite(rounded());
    }

    private double rounded() {
      return scu.setScale(SCALE, RoundingMode.HALF_UP).doubleValue();
    }

    /**
     * Returns the sum.
     *
     * @return the capacity rounded to {@code ship_type.scu}'s scale with its origin, absent when no
     *     tank added to it
     */
    @NotNull
    private P4kSourced<Double> sum() {
      return mounted ? new P4kSourced<>(rounded(), origin) : P4kSourced.absent();
    }
  }
}
