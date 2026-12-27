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

import de.greluc.krt.profit.basetool.backend.catalogue.api.LoadoutFitVerdict;
import de.greluc.krt.profit.basetool.backend.catalogue.api.LoadoutItem;
import de.greluc.krt.profit.basetool.backend.catalogue.api.LoadoutItemTags;
import de.greluc.krt.profit.basetool.backend.catalogue.api.LoadoutPort;
import de.greluc.krt.profit.basetool.backend.catalogue.api.LoadoutSlotKind;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.LoadoutFitRule.VehicleTags;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kCatalogue;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kClosedSet;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kGuids;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kItemDto;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kItemPlayability;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kItemTags;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kLoadoutDto;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kLoadoutPortDto;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kLocalisedText;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kMountFlags;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kPortEditability;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kPortVisibility;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kShipDto;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kShipPlayability;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.Unmodifiable;

/**
 * Finds the ship modules of a catalogue that an exchangeable slot of a player ship takes by the fit
 * rule, among those whose playability the catalogue leaves open (REQ-P4K-009, REQ-P4K-103). It
 * works on the catalogue's GUIDs, before the run has stored an item or a ship.
 */
final class P4kFittingModules {

  /** The modules asked about, by GUID. */
  private final Map<UUID, LoadoutItem> candidates;

  /** The player ships by GUID. */
  private final Map<UUID, P4kShipDto> ships;

  /** The ships of which the catalogue does not tell whether a player can own them. */
  private final Set<UUID> undecidedShips;

  /** The modules a slot takes so far. */
  private final Set<UUID> fitting = new HashSet<>();

  /** Whether every loadout of a ship a player may own was read as a whole so far. */
  private boolean everySlotRead = true;

  /**
   * What the loadouts told.
   *
   * @param fitting the GUIDs of the modules a player ship takes
   * @param everySlotRead whether every listed loadout of a player ship could be read as a whole;
   *     without it a module that is not among them may still fit
   */
  record Found(@NotNull @Unmodifiable Set<UUID> fitting, boolean everySlotRead) {}

  private P4kFittingModules(
      @NotNull Map<UUID, LoadoutItem> candidates, @NotNull List<P4kShipDto> listed) {
    this.candidates = candidates;
    this.ships = playerShips(listed);
    this.undecidedShips =
        listed.stream()
            .filter(ship -> !P4kSeeding.isTold(P4kShipPlayability.class, ship.playability()))
            .map(P4kShipDto::parsedGuid)
            .filter(Objects::nonNull)
            .collect(Collectors.toUnmodifiableSet());
  }

  /**
   * Finds the modules a player ship takes; the loadouts are read only when the catalogue lists a
   * module to ask about.
   *
   * @param catalogue the catalogue
   * @param loadouts streams the catalogue's loadouts
   * @return the modules and whether another one may fit as well
   */
  static @NotNull Found of(
      @NotNull P4kCatalogue catalogue, @NotNull P4kLoadoutReconciler.LoadoutStream loadouts) {
    Map<UUID, LoadoutItem> candidates = new HashMap<>();
    for (P4kItemDto item : catalogue.items()) {
      LoadoutItem candidate = isOpenModule(item) ? facts(item) : null;
      if (candidate != null) {
        candidates.putIfAbsent(candidate.id(), candidate);
      }
    }
    if (candidates.isEmpty()) {
      return new Found(Set.of(), true);
    }
    P4kFittingModules modules = new P4kFittingModules(candidates, catalogue.ships());
    loadouts.forEach(modules::accept);
    return new Found(Set.copyOf(modules.fitting), modules.everySlotRead);
  }

  /**
   * Tells whether an item is a ship module whose playability the catalogue leaves open.
   *
   * @param item the item
   * @return {@code true} for a module with the playability {@code special} or none
   */
  static boolean isOpenModule(@NotNull P4kItemDto item) {
    return LoadoutSlotKind.MODULE.getPortType().equals(item.type().value()) && isOpen(item);
  }

  /**
   * Tells whether an item may be such a module although the catalogue does not tell its type or its
   * name, which the fit rule asks for.
   *
   * @param item the item
   * @return {@code true} when its row must not be judged as one that fits nowhere
   */
  static boolean mayBeOpenModule(@NotNull P4kItemDto item) {
    return (isOpen(item) && item.type().keepsStored())
        || (isOpenModule(item) && P4kLocalisedText.isUnreadable(item.name()));
  }

  private static boolean isOpen(@NotNull P4kItemDto item) {
    String playability = item.playability().value();
    return playability == null
        ? !item.playability().keepsStored()
        : P4kClosedSet.parse(P4kItemPlayability.class, playability) == P4kItemPlayability.SPECIAL;
  }

  /**
   * Reads what the fit rule asks of an item.
   *
   * @param item the item
   * @return its facts under its GUID, or {@code null} without a GUID or a usable name
   */
  private static @Nullable LoadoutItem facts(@NotNull P4kItemDto item) {
    UUID guid = item.parsedGuid();
    String name = P4kItemValues.usableName(item.nameEn());
    if (guid == null || name == null) {
      return null;
    }
    P4kItemTags tags = item.tags().value();
    return new LoadoutItem(
        guid,
        name,
        null,
        item.type().value(),
        item.subType().value(),
        item.size().value(),
        true,
        tags == null ? null : new LoadoutItemTags(tags.tags(), tags.requiredTags()));
  }

  /**
   * Indexes the ships a player can own.
   *
   * @param listed the catalogue's ships
   * @return the ships by GUID
   */
  private static @NotNull Map<UUID, P4kShipDto> playerShips(@NotNull List<P4kShipDto> listed) {
    Map<UUID, P4kShipDto> ships = new HashMap<>();
    for (P4kShipDto ship : listed) {
      UUID guid = ship.parsedGuid();
      if (guid != null
          && P4kClosedSet.parse(P4kShipPlayability.class, ship.playability().value())
              == P4kShipPlayability.PLAYER) {
        ships.putIfAbsent(guid, ship);
      }
    }
    return ships;
  }

  /**
   * Judges the modules against the slots of one loadout when it is a player ship's; one that is not
   * whole tells nothing.
   *
   * @param loadout the loadout
   */
  private void accept(@NotNull P4kLoadoutDto loadout) {
    UUID guid = loadout.isShip() ? P4kGuids.parse(loadout.entityGuid()) : null;
    if (guid == null) {
      return;
    }
    P4kShipDto ship = ships.get(guid);
    if (undecidedShips.contains(guid) || (ship != null && !loadout.isWhole())) {
      everySlotRead = false;
      return;
    }
    if (ship == null || loadout.ports() == null) {
      return;
    }
    List<ShipTypeLoadoutPort> ports = new ArrayList<>();
    add(loadout.ports(), null, ports);
    List<String> portTags = ship.itemPortTags().value();
    List<String> requiredTags = ship.requiredItemTags().value();
    judge(
        LoadoutPortForest.ofShip(ports),
        portTags == null || requiredTags == null ? null : new VehicleTags(portTags, requiredTags));
  }

  /**
   * Reads sibling ports and the ports below them into the form the port tree is built from.
   *
   * @param siblings the catalogue's ports
   * @param parentId the port above, or {@code null}
   * @param ports takes the ports
   */
  private static void add(
      @NotNull List<P4kLoadoutPortDto> siblings,
      @Nullable UUID parentId,
      @NotNull List<ShipTypeLoadoutPort> ports) {
    int position = 0;
    for (P4kLoadoutPortDto dto : siblings) {
      ShipTypeLoadoutPort port = new ShipTypeLoadoutPort();
      port.setId(UUID.randomUUID());
      port.setParentId(parentId);
      port.setPosition(position++);
      LoadoutTrees.copyConstraints(dto, port);
      P4kMountFlags flags = dto.mountFlags();
      port.setMountEditability(
          flags == null ? null : P4kClosedSet.parse(P4kPortEditability.class, flags.editability()));
      port.setVisibility(P4kClosedSet.parse(P4kPortVisibility.class, dto.visibility().value()));
      ports.add(port);
      if (dto.ports() != null) {
        add(dto.ports(), port.getId(), ports);
      }
    }
  }

  /**
   * Judges the modules against the shown, exchangeable ports.
   *
   * @param ports the siblings
   * @param vehicle the ship's tags, or {@code null} when the catalogue does not state them
   */
  private void judge(@NotNull List<LoadoutPort> ports, @Nullable VehicleTags vehicle) {
    for (LoadoutPort port : ports) {
      if (!port.shown()) {
        continue;
      }
      if (!port.fixed()) {
        LoadoutFitRule rule = LoadoutFitRule.of(port, vehicle);
        candidates.values().stream()
            .filter(module -> rule.judge(module).verdict() != LoadoutFitVerdict.DOES_NOT_FIT)
            .map(LoadoutItem::id)
            .forEach(fitting::add);
      }
      judge(port.ports(), vehicle);
    }
  }
}
