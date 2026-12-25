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

package de.greluc.krt.profit.basetool.backend.loadout.internal;

import de.greluc.krt.profit.basetool.backend.audit.api.AuditRecorder;
import de.greluc.krt.profit.basetool.backend.audit.api.LoadoutAuditEventType;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ConceptShips;
import de.greluc.krt.profit.basetool.backend.hangar.api.RestoredLoadout;
import de.greluc.krt.profit.basetool.backend.hangar.api.Ship;
import de.greluc.krt.profit.basetool.backend.hangar.api.ShipRepository;
import de.greluc.krt.profit.basetool.backend.kernel.Entities;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutCounters;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.Unmodifiable;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

/** Captures the loadouts of a ship and gives them to the ship an undo adds (REQ-LOADOUT-019). */
@Component
@RequiredArgsConstructor
class LoadoutMementos {

  private final LoadoutRepository loadouts;
  private final ActiveLoadoutRepository marks;
  private final LoadoutEquipmentStore equipment;
  private final LoadoutItemHold itemHold;
  private final ShipRepository ships;
  private final AuditRecorder auditRecorder;
  private final ObjectMapper objectMapper;

  /**
   * Captures the loadouts of a ship.
   *
   * @param shipId the ship
   * @return its loadouts, or {@code null} without any
   */
  @Transactional(propagation = Propagation.MANDATORY)
  public @Nullable JsonNode capture(@NotNull UUID shipId) {
    List<Loadout> stored = loadouts.findByShipIdOrderByCreatedAtAscIdAsc(shipId);
    if (stored.isEmpty()) {
      return null;
    }
    ActiveLoadout mark = marks.findById(shipId).orElseGet(() -> new ActiveLoadout(shipId));
    return objectMapper.valueToTree(
        new LoadoutMemento(stored.stream().map(loadout -> kept(loadout, mark)).toList()));
  }

  /**
   * Stores captured loadouts on a ship without any. An item the catalogue no longer holds is left
   * out, and a concept ship gets no active mark.
   *
   * @param shipId the ship
   * @param captured the captured loadouts
   * @return the stored loadouts whose former id and counters the capture kept
   */
  @Transactional(propagation = Propagation.MANDATORY)
  public @NotNull @Unmodifiable List<RestoredLoadout> restore(
      @NotNull UUID shipId, @NotNull JsonNode captured) {
    LoadoutMemento memento = objectMapper.treeToValue(captured, LoadoutMemento.class);
    Ship ship = Entities.require(ships.findById(shipId), "Ship not found");
    Set<UUID> held = itemHold.hold(itemIds(memento.loadouts()));
    List<RestoredLoadout> restored = new ArrayList<>();
    int place = 1;
    for (LoadoutMemento.Kept kept : memento.loadouts()) {
      UUID id = add(ship, place, kept, held);
      LoadoutCounters counters = kept.counters();
      if (kept.id() != null && counters != null) {
        restored.add(
            new RestoredLoadout(
                kept.id(), id, counters.label(), counters.equipment(), counters.activeMark()));
      }
      place++;
    }
    return List.copyOf(restored);
  }

  /**
   * Stores one captured loadout on a ship. It becomes active again when it was and no other one of
   * the ship is.
   *
   * @param ship the locked ship
   * @param place a free place of the ship
   * @param kept the captured loadout, whose name is free on the ship
   * @return the id of the stored loadout
   */
  @Transactional(propagation = Propagation.MANDATORY)
  public @NotNull UUID add(@NotNull Ship ship, int place, @NotNull LoadoutMemento.Kept kept) {
    return add(ship, place, kept, itemHold.hold(itemIds(List.of(kept))));
  }

  private @NotNull UUID add(
      @NotNull Ship ship, int place, @NotNull LoadoutMemento.Kept kept, @NotNull Set<UUID> held) {
    LoadoutEquipment wanted = equipmentOf(kept, held);
    Loadout loadout = new Loadout();
    loadout.setShipId(ship.getId());
    loadout.setPlace(place);
    loadout.setName(kept.name());
    loadout.setErkulUrl(kept.erkulUrl());
    loadout.setPaintItemId(wanted.paintItemId());
    loadout.setBuildVersion(kept.buildVersion());
    UUID id = loadouts.saveAndFlush(loadout).getId();
    equipment.write(id, LoadoutEquipmentChange.between(LoadoutEquipment.NONE, wanted));
    if (kept.activeSince() != null && !ConceptShips.isConceptShip(ship.getShipType())) {
      ActiveLoadout mark =
          marks.lockOf(ship.getId()).orElseGet(() -> new ActiveLoadout(ship.getId()));
      if (mark.getLoadoutId() == null) {
        mark.mark(id, kept.activeSince());
        marks.saveAndFlush(mark);
      }
    }
    auditRecorder.record(
        LoadoutAuditEventType.LOADOUT_CREATED,
        id,
        ship.getShipType().getName(),
        ship.getOwner().getId(),
        LoadoutOrigin.RESTORED.details(wanted.entries().size()));
    return id;
  }

  /**
   * Reads what a captured loadout sets, without the items the catalogue no longer holds, and holds
   * the others against a merge.
   *
   * @param kept the captured loadout
   * @return its entries, its weapon assignments and its paint
   */
  @Transactional(propagation = Propagation.MANDATORY)
  public @NotNull LoadoutEquipment stillHeld(@NotNull LoadoutMemento.Kept kept) {
    return equipmentOf(kept, itemHold.hold(itemIds(List.of(kept))));
  }

  private static @NotNull LoadoutEquipment equipmentOf(
      @NotNull LoadoutMemento.Kept kept, @NotNull Set<UUID> held) {
    UUID paint = kept.paintItemId();
    return LoadoutEquipment.of(
        LoadoutRequests.entries(
            kept.entries().stream()
                .filter(entry -> entry.itemId() == null || held.contains(entry.itemId()))
                .toList()),
        kept.assignments().stream().map(LoadoutRequests::assignment).toList(),
        paint != null && held.contains(paint) ? paint : null);
  }

  private @NotNull LoadoutMemento.Kept kept(@NotNull Loadout loadout, @NotNull ActiveLoadout mark) {
    LoadoutEquipment sets = equipment.of(loadout);
    return new LoadoutMemento.Kept(
        loadout.getId(),
        new LoadoutCounters(
            loadout.getLabelVersion(), loadout.getEquipmentVersion(), mark.getMarkVersion()),
        loadout.getName(),
        loadout.getErkulUrl(),
        loadout.getPaintItemId(),
        loadout.getBuildVersion(),
        loadout.getId().equals(mark.getLoadoutId()) ? mark.getMarkedAt() : null,
        sets.entries().values().stream().map(LoadoutDtos::request).toList(),
        sets.assignments().values().stream().map(LoadoutDtos::assignment).toList());
  }

  private static @NotNull Set<UUID> itemIds(@NotNull List<LoadoutMemento.Kept> loadouts) {
    Set<UUID> ids = new HashSet<>();
    for (LoadoutMemento.Kept kept : loadouts) {
      List<UUID> named = new ArrayList<>();
      named.add(kept.paintItemId());
      kept.entries().forEach(entry -> named.add(entry.itemId()));
      named.stream().filter(Objects::nonNull).forEach(ids::add);
    }
    return ids;
  }
}
