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
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kItemDto;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kItemPort;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kItemPorts;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kKind;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kLocalisedText;
import de.greluc.krt.profit.basetool.backend.kernel.StringNormalization;
import jakarta.persistence.EntityManager;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import lombok.With;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.springframework.stereotype.Component;

/**
 * Keeps {@code game_item_port} in step with the catalogue's {@code configurations.itemPorts}
 * (REQ-P4K-112). An item without a container loses its ports, one whose reading is unknown keeps
 * them. Every run reports the fields of an unknown reading.
 */
@Component
class P4kItemPortReconciler extends P4kItemListReconciler<P4kItemPort, P4kItemPortReconciler.Port> {

  /** The ports of an item. */
  private static final Table<P4kItemPort> TABLE =
      new Table<>(
          P4kCatalogue.ITEM_PORTS,
          P4kCatalogue.ITEM_PORTS,
          "ports.ports",
          P4kItemPort.class,
          false);

  /** Orders stored ports by container, then ordinal, the order a reading lists them in. */
  private static final Comparator<Port> ORDER =
      Comparator.comparingInt(Port::container).thenComparingInt(Port::ordinal);

  private final GameItemPortRepository portRepository;
  private final EntityManager entityManager;

  /**
   * Wires the reconciler to its table.
   *
   * @param portRepository the stored ports
   * @param entityManager the run's entity manager
   */
  P4kItemPortReconciler(
      @NotNull GameItemPortRepository portRepository, @NotNull EntityManager entityManager) {
    super(entityManager, TABLE);
    this.portRepository = portRepository;
    this.entityManager = entityManager;
  }

  @Override
  void report(@NotNull P4kItemDto item, @NotNull P4kImportContext context) {
    P4kItemPorts reading = item.ports();
    if (reading == null) {
      return;
    }
    reading.unreadable().stream()
        .sorted()
        .forEach(field ->
            context.getReport().unknownValue(P4kKind.ITEM, item, P4kItemPorts.FIELD, field));
  }

  @Override
  @Nullable
  List<Port> rows(@NotNull P4kItemDto item) {
    P4kItemPorts reading = item.ports();
    if (reading == null) {
      return List.of();
    }
    return reading.isKnown() ? reading.ports().stream().map(Port::of).toList() : null;
  }

  @Override
  @NotNull
  P4kItemPort entry(@NotNull Port row) {
    return row.stated();
  }

  @Override
  @NotNull
  List<Port> unattestedRows(@NotNull List<P4kItemPort> entries) {
    return entries.stream().map(Port::of).map(this::unattested).toList();
  }

  /**
   * Counts the ports at the place of another one, since the table holds one port per container and
   * ordinal.
   *
   * @param entries the ports
   * @return the ports beyond the first of each place
   */
  @Override
  int conflicts(@NotNull List<P4kItemPort> entries) {
    return entries.size() - (int) entries.stream().map(this::key).distinct().count();
  }

  @Override
  @NotNull
  Object key(@NotNull P4kItemPort entry) {
    return List.of(entry.container(), entry.ordinal());
  }

  @Override
  @NotNull
  Map<UUID, List<Port>> storedRows() {
    Map<UUID, List<Port>> stored = new HashMap<>();
    for (GameItemPort row : portRepository.findAll()) {
      stored.computeIfAbsent(row.getGameItemId(), _ -> new ArrayList<>()).add(read(row));
    }
    stored.replaceAll((_, ports) -> ordered(ports));
    return stored;
  }

  @Override
  @NotNull
  List<Port> storedRows(@NotNull UUID itemId) {
    return ordered(portRepository.findByGameItemId(itemId).stream().map(this::read).toList());
  }

  @NotNull
  private Port read(@NotNull GameItemPort row) {
    entityManager.detach(row);
    return Port.of(row);
  }

  @Override
  @NotNull
  List<Port> ordered(@NotNull List<Port> rows) {
    return rows.stream().sorted(ORDER).toList();
  }

  @Override
  @NotNull
  Port unattested(@NotNull Port row) {
    return row.withOrigin(null);
  }

  @Override
  @NotNull
  Object entity(@NotNull UUID itemId, int position, @NotNull Port row) {
    return row.row(itemId);
  }

  @Override
  void deleteByItems(@NotNull List<UUID> itemIds) {
    portRepository.deleteByItems(itemIds);
  }

  /**
   * The stored values of one port; a changed value or origin rewrites the item's ports
   * (REQ-P4K-085).
   *
   * @param container the container's ordinal
   * @param ordinal the port's ordinal in its container
   * @param name the port name
   * @param displayNameKey the display name's localisation key, or {@code null}
   * @param displayNameEn the English display name, or {@code null}
   * @param displayNameDe the German display name, or {@code null}
   * @param minSize the smallest size, or {@code null}
   * @param maxSize the largest size, or {@code null}
   * @param types the item types, each {@code Type} or {@code Type.SubType}
   * @param flags the flags
   * @param portTags the tags the port offers
   * @param requiredTags the tags an item must carry
   * @param origin the origin, {@code null} for an unattested row
   */
  record Port(
      int container,
      int ordinal,
      @NotNull String name,
      @Nullable String displayNameKey,
      @Nullable String displayNameEn,
      @Nullable String displayNameDe,
      @Nullable Integer minSize,
      @Nullable Integer maxSize,
      @NotNull List<String> types,
      @NotNull List<String> flags,
      @NotNull List<String> portTags,
      @NotNull List<String> requiredTags,
      @With @Nullable P4kValueOrigin origin) {

    /** Copies the lists, so a stored list compares equal to a read one. */
    Port {
      types = List.copyOf(types);
      flags = List.copyOf(flags);
      portTags = List.copyOf(portTags);
      requiredTags = List.copyOf(requiredTags);
    }

    /**
     * Reads the values of a catalogue port, its types flattened as the loadout ports store them.
     *
     * @param port the catalogue port
     * @return the values
     */
    @NotNull
    static Port of(@NotNull P4kItemPort port) {
      P4kLocalisedText displayName = port.displayName();
      return new Port(
          port.container(),
          port.ordinal(),
          port.name(),
          StringNormalization.blankToNull(P4kLocalisedText.keyOf(displayName)),
          P4kLocalisedText.enOf(displayName),
          P4kLocalisedText.deOf(displayName),
          port.minSize(),
          port.maxSize(),
          LoadoutTrees.types(port.types()),
          port.flags(),
          port.portTags(),
          port.requiredTags(),
          port.origin());
    }

    /**
     * Reads the values of a stored row.
     *
     * @param row the row
     * @return the values
     */
    @NotNull
    static Port of(@NotNull GameItemPort row) {
      return new Port(
          row.getContainer(),
          row.getOrdinal(),
          row.getName(),
          row.getDisplayNameKey(),
          row.getDisplayNameEn(),
          row.getDisplayNameDe(),
          row.getMinSize(),
          row.getMaxSize(),
          row.getTypes(),
          row.getFlags(),
          row.getPortTags(),
          row.getRequiredTags(),
          row.getP4kValueOrigin());
    }

    /**
     * Returns the values of the port as the catalogue states them, whatever their origin.
     *
     * @return the catalogue port, of the strictest origin
     */
    @NotNull
    private P4kItemPort stated() {
      P4kValueOrigin stated = P4kValueOrigin.ENCRYPTED;
      boolean named = displayNameKey != null || displayNameEn != null || displayNameDe != null;
      return new P4kItemPort(
          container,
          ordinal,
          name,
          named ? new P4kLocalisedText(displayNameKey, displayNameEn, displayNameDe, stated) : null,
          minSize,
          maxSize,
          LoadoutTrees.portTypes(types),
          flags,
          portTags,
          requiredTags,
          stated);
    }

    /**
     * Builds the row of the port.
     *
     * @param itemId the item
     * @return the unsaved row
     */
    @NotNull
    GameItemPort row(@NotNull UUID itemId) {
      return new GameItemPort(
          itemId,
          container,
          ordinal,
          name,
          displayNameKey,
          displayNameEn,
          displayNameDe,
          minSize,
          maxSize,
          types,
          flags,
          portTags,
          requiredTags,
          origin);
    }
  }
}
