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
import de.greluc.krt.profit.basetool.backend.catalogue.api.ItemName;
import de.greluc.krt.profit.basetool.backend.hangar.api.LeftOutPart;
import de.greluc.krt.profit.basetool.backend.hangar.api.RestoredLoadout;
import de.greluc.krt.profit.basetool.backend.hangar.api.RestoredLoadouts;
import de.greluc.krt.profit.basetool.backend.hangar.api.Ship;
import de.greluc.krt.profit.basetool.backend.hangar.api.ShipRepository;
import de.greluc.krt.profit.basetool.backend.kernel.Entities;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutCounters;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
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
  private final LoadoutItemNames itemNames;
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
    Map<UUID, LoadoutEquipment> sets =
        stored.stream().collect(Collectors.toMap(Loadout::getId, equipment::of));
    Map<UUID, ItemName> names = itemNames.of(sets.values());
    return objectMapper.valueToTree(
        new LoadoutMemento(
            stored.stream()
                .map(loadout ->
                    kept(loadout, Objects.requireNonNull(sets.get(loadout.getId())), mark, names))
                .toList()));
  }

  /**
   * Stores captured loadouts on a ship without any. An item the catalogue no longer holds is left
   * out, and a concept ship gets no active mark.
   *
   * @param shipId the ship
   * @param captured the captured loadouts
   * @return the complete mapping when every loadout is identified, and any omitted parts
   */
  @Transactional(propagation = Propagation.MANDATORY)
  public @NotNull RestoredLoadouts restore(@NotNull UUID shipId, @NotNull JsonNode captured) {
    LoadoutMemento memento = objectMapper.treeToValue(captured, LoadoutMemento.class);
    Ship ship = Entities.require(ships.findById(shipId), "Ship not found");
    Set<UUID> held = itemHold.hold(itemIds(memento.loadouts()));
    List<RestoredLoadout> identified = new ArrayList<>();
    List<LeftOutPart> leftOut = new ArrayList<>();
    int place = 1;
    for (LoadoutMemento.Kept kept : memento.loadouts()) {
      KeptParts parts = new KeptParts(kept, held);
      UUID id = add(ship, place, parts);
      leftOut.addAll(parts.leftOut(id));
      LoadoutCounters counters = kept.counters();
      if (kept.id() != null && counters != null) {
        identified.add(
            new RestoredLoadout(
                kept.id(), id, counters.label(), counters.equipment(), counters.activeMark()));
      }
      place++;
    }
    // The active mark can refer to any loadout, so its former id needs a complete mapping.
    return new RestoredLoadouts(
        identified.size() == memento.loadouts().size() ? identified : List.of(), leftOut);
  }

  /**
   * Stores one captured loadout on a ship. It becomes active again when it was and no other one of
   * the ship is.
   *
   * @param ship the locked ship
   * @param place a free place of the ship
   * @param parts the captured loadout, whose name is free on the ship, beside its held items
   * @return the id of the stored loadout
   */
  @Transactional(propagation = Propagation.MANDATORY)
  public @NotNull UUID add(@NotNull Ship ship, int place, @NotNull KeptParts parts) {
    LoadoutMemento.Kept kept = parts.kept();
    LoadoutEquipment wanted = parts.sets();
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
   * Looks up which items of a captured loadout still exist and holds them against a merge.
   *
   * @param kept the captured loadout
   * @return the loadout beside them
   */
  @Transactional(propagation = Propagation.MANDATORY)
  public @NotNull KeptParts partsOf(@NotNull LoadoutMemento.Kept kept) {
    return new KeptParts(kept, itemHold.hold(itemIds(List.of(kept))));
  }

  /**
   * Holds every item of several loadouts, and some more, against a merge in one pass.
   *
   * @param loadouts the loadouts
   * @param captured the loadouts captured with their ships
   * @param others the other items
   */
  @Transactional(propagation = Propagation.MANDATORY)
  public void holdItems(
      @NotNull Collection<LoadoutMemento.Kept> loadouts,
      @NotNull Collection<JsonNode> captured,
      @NotNull Collection<UUID> others) {
    List<LoadoutMemento.Kept> all = new ArrayList<>(loadouts);
    captured.forEach(
        ship -> all.addAll(objectMapper.treeToValue(ship, LoadoutMemento.class).loadouts()));
    Set<UUID> items = itemIds(all);
    items.addAll(others);
    itemHold.hold(items);
  }

  private static @NotNull LoadoutMemento.Kept kept(
      @NotNull Loadout loadout,
      @NotNull LoadoutEquipment sets,
      @NotNull ActiveLoadout mark,
      @NotNull Map<UUID, ItemName> names) {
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
        sets.assignments().values().stream().map(LoadoutDtos::assignment).toList(),
        LoadoutItemNames.named(sets, names));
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
