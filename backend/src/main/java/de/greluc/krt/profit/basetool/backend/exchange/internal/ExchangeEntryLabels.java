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

package de.greluc.krt.profit.basetool.backend.exchange.internal;

import de.greluc.krt.profit.basetool.backend.catalogue.api.GameItemRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.api.MaterialRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipType;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipTypeRepository;
import de.greluc.krt.profit.basetool.backend.hangar.api.Ship;
import de.greluc.krt.profit.basetool.backend.hangar.api.ShipRepository;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.springframework.stereotype.Component;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

/**
 * Names journaled exchange entries for the member — a blueprint, a material or item, a ship's or a
 * loaner's type, a refinery order's location, a loadout's name — with one lookup per catalogue
 * however many entries there are (REQ-XCH-022, REQ-XCH-032).
 */
@Component
@RequiredArgsConstructor
public class ExchangeEntryLabels {

  /** The length of a lot key's catalogue prefix and id, {@code m:<uuid>} or {@code i:<uuid>}. */
  private static final int LOT_HEAD = 38;

  private final MaterialRepository materialRepository;
  private final GameItemRepository gameItemRepository;
  private final ShipTypeRepository shipTypeRepository;
  private final ShipRepository shipRepository;
  private final ObjectMapper objectMapper;

  /**
   * Names each entry by the state after the write, or before it when the write removed the entry.
   *
   * @param entries the journal entries
   * @return the name by entry id; an entry whose name is no longer known is left out
   */
  public @NotNull Map<UUID, String> label(@NotNull Collection<ExchangeJournalEntry> entries) {
    Map<UUID, UUID> materialOf = new HashMap<>();
    Map<UUID, UUID> itemOf = new HashMap<>();
    Map<UUID, UUID> shipTypeOf = new HashMap<>();
    Map<UUID, UUID> shipOf = new HashMap<>();
    Map<UUID, String> labels = new HashMap<>();
    for (ExchangeJournalEntry entry : entries) {
      JsonNode after = parse(entry.getAfterState());
      JsonNode state = after != null ? after : parse(entry.getBeforeState());
      switch (entry.getResource()) {
        case BLUEPRINT -> {
          String name =
              state == null ? null : ExchangeBlueprintJournal.State.read(state).productName();
          if (name != null) {
            labels.put(entry.getId(), name);
          }
        }
        case STOCK -> {
          UUID id = lotCatalogueId(entry.getEntityKey());
          if (id != null) {
            (entry.getEntityKey().startsWith("m:") ? materialOf : itemOf).put(entry.getId(), id);
          }
        }
        case ORG_STOCK -> {
          String lotKey = text(state, "lotKey");
          if (lotKey != null) {
            UUID id = lotCatalogueId(lotKey);
            if (id != null) {
              (lotKey.startsWith("m:") ? materialOf : itemOf).put(entry.getId(), id);
            }
          }
        }
        case SHIP -> {
          UUID type = state == null ? null : ExchangeShipJournal.State.read(state).shipType();
          if (type != null) {
            shipTypeOf.put(entry.getId(), type);
          } else {
            UUID ship = uuid(entry.getEntityKey());
            if (ship != null) {
              shipOf.put(entry.getId(), ship);
            }
          }
        }
        case REFINERY_ORDER -> {
          String location = state == null ? null : ExchangeRefineryOrderState.locationName(state);
          if (location != null) {
            labels.put(entry.getId(), location);
          }
        }
        case LOANER -> {
          UUID type = state == null ? null : ExchangeLoanerJournal.State.read(state).shipType();
          if (type != null) {
            shipTypeOf.put(entry.getId(), type);
          }
        }
        case LOADOUT -> {
          UUID marked = ExchangeLoadoutJournal.shipOfMark(entry.getEntityKey());
          String name = text(state, ExchangeLoadoutJournal.NAME);
          if (marked != null) {
            shipOf.put(entry.getId(), marked);
          } else if (name != null) {
            labels.put(entry.getId(), name);
          }
        }
        case LOADOUT_NOTE -> {
          String name = text(state, ExchangeLoadoutJournal.NAME);
          if (name != null) {
            labels.put(entry.getId(), name);
          }
        }
        case null -> throw new NullPointerException("resource");
      }
    }
    Map<UUID, String> materials = new HashMap<>();
    Set<UUID> materialIds = new HashSet<>(materialOf.values());
    materialRepository
        .findAllById(materialIds)
        .forEach(m -> materials.put(m.getId(), m.getName()));
    nameMerged(materials, materialRepository.findLocalIdRedirects(materialIds));
    Map<UUID, String> items = new HashMap<>();
    Set<UUID> itemIds = new HashSet<>(itemOf.values());
    gameItemRepository
        .findAllById(itemIds)
        .forEach(i -> items.put(i.getId(), i.getName()));
    nameMerged(items, gameItemRepository.findLocalIdRedirects(itemIds));
    Map<UUID, UUID> typeOfShip = new HashMap<>();
    for (Ship ship : shipRepository.findAllById(new HashSet<>(shipOf.values()))) {
      typeOfShip.put(ship.getId(), ship.getShipType().getId());
    }
    Set<UUID> typeIds = new HashSet<>(shipTypeOf.values());
    typeIds.addAll(typeOfShip.values());
    Map<UUID, String> types = new HashMap<>();
    for (ShipType type : shipTypeRepository.findAllById(typeIds)) {
      types.put(type.getId(), type.getName());
    }
    nameMerged(types, shipTypeRepository.findLocalIdRedirects(typeIds));
    put(labels, materialOf, materials);
    put(labels, itemOf, items);
    put(labels, shipTypeOf, types);
    shipOf.forEach((entry, ship) -> {
      String name = types.get(typeOfShip.get(ship));
      if (name != null) {
        labels.put(entry, name);
      }
    });
    return labels;
  }

  /**
   * Names loadouts by the state before a write, as an undo of that write leaves them.
   *
   * @param firstWrites the client's first write to each loadout
   * @return the names by entry id
   */
  public @NotNull Map<UUID, String> restoredLoadouts(
      @NotNull Collection<ExchangeJournalEntry> firstWrites) {
    Map<UUID, String> names = new HashMap<>();
    for (ExchangeJournalEntry entry : firstWrites) {
      String name = text(parse(entry.getBeforeState()), ExchangeLoadoutJournal.NAME);
      if (name != null) {
        names.put(entry.getId(), name);
      }
    }
    return names;
  }

  /**
   * Gives ids merged into another catalogue entry the name of the one that stayed.
   *
   * @param names the names by catalogue id
   * @param survivors the entry that stayed by merged id
   */
  private static void nameMerged(
      @NotNull Map<UUID, String> names, @NotNull Map<UUID, UUID> survivors) {
    survivors.forEach((merged, survivor) -> {
      String name = names.get(survivor);
      if (name != null) {
        names.put(merged, name);
      }
    });
  }

  /**
   * Adds the names found for the entries that point at a catalogue entry.
   *
   * @param labels the labels by entry id
   * @param target the catalogue id by entry id
   * @param names the names by catalogue id
   */
  private static void put(
      @NotNull Map<UUID, String> labels,
      @NotNull Map<UUID, UUID> target,
      @NotNull Map<UUID, String> names) {
    target.forEach((entry, id) -> {
      String name = names.get(id);
      if (name != null) {
        labels.put(entry, name);
      }
    });
  }

  /**
   * Reads the material's or item's id from a lot key.
   *
   * @param lotKey the lot key
   * @return the id, or {@code null} when the key is not a lot key
   */
  private static @Nullable UUID lotCatalogueId(@NotNull String lotKey) {
    if (lotKey.length() < LOT_HEAD || !(lotKey.startsWith("m:") || lotKey.startsWith("i:"))) {
      return null;
    }
    return uuid(lotKey.substring(2, LOT_HEAD));
  }

  /**
   * Reads a UUID.
   *
   * @param raw the text, or {@code null}
   * @return the UUID, or {@code null} when the text is none
   */
  private static @Nullable UUID uuid(@Nullable String raw) {
    if (raw == null) {
      return null;
    }
    try {
      return UUID.fromString(raw);
    } catch (IllegalArgumentException _) {
      return null;
    }
  }

  /**
   * Reads a journaled state.
   *
   * @param json the state, or {@code null}
   * @return the state, or {@code null} for none
   */
  private @Nullable JsonNode parse(@Nullable String json) {
    return json == null ? null : objectMapper.readTree(json);
  }

  /**
   * Reads a text field of a state.
   *
   * @param state the state, or {@code null}
   * @param field the field
   * @return its text, or {@code null} when absent or null
   */
  private static @Nullable String text(@Nullable JsonNode state, @NotNull String field) {
    if (state == null) {
      return null;
    }
    JsonNode value = state.get(field);
    return value == null || value.isNull() ? null : value.asString();
  }
}
