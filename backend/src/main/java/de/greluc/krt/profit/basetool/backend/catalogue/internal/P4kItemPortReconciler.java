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
import de.greluc.krt.profit.basetool.backend.catalogue.internal.correction.P4kRecordCorrections;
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
import java.util.Objects;
import java.util.UUID;
import lombok.With;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.springframework.stereotype.Component;

/**
 * Keeps {@code game_item_port} in step with the catalogue's {@code configurations.itemPorts}
 * (REQ-P4K-112). An item without a container loses its ports, one whose reading is unknown keeps
 * them but for those a correction changes. Every run reports the fields of an unknown reading.
 */
@Component
class P4kItemPortReconciler extends P4kItemListReconciler<P4kItemPortReconciler.Port> {

  /** The place a correction of an item's ports reaches. */
  static final String PORTS = "ports.ports";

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
    super(entityManager, P4kCatalogue.ITEM_PORTS);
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
  @NotNull
  Listing<Port> listing(
      @NotNull P4kItemDto item,
      @NotNull List<Port> stored,
      @NotNull P4kRecordCorrections corrections) {
    P4kItemPorts reading = item.ports();
    boolean corrected = corrections.reach(PORTS);
    if (reading == null) {
      return new Listing<>(List.of(), true, corrected);
    }
    if (reading.isKnown()) {
      return new Listing<>(reading.ports().stream().map(Port::of).toList(), true, corrected);
    }
    List<P4kItemPort> ports =
        corrections.settle(
            PORTS,
            reading.ports(),
            stored.stream().map(Port::stated).toList(),
            P4kItemPort.class,
            port -> key(Port.of(port)));
    return new Listing<>(ordered(ports.stream().map(Port::of).toList()), false, corrected);
  }

  @Override
  @NotNull
  Map<UUID, List<Port>> storedRows() {
    Map<UUID, List<Port>> stored = new HashMap<>();
    for (GameItemPort row : portRepository.findAll()) {
      entityManager.detach(row);
      stored.computeIfAbsent(row.getGameItemId(), _ -> new ArrayList<>()).add(Port.of(row));
    }
    stored.replaceAll((_, ports) -> ordered(ports));
    return stored;
  }

  @Override
  @NotNull
  List<Port> ordered(@NotNull List<Port> rows) {
    return rows.stream().sorted(ORDER).toList();
  }

  @Override
  @NotNull
  Object key(@NotNull Port row) {
    return List.of(row.container(), row.ordinal());
  }

  @Override
  @NotNull
  Port unattested(@NotNull Port row) {
    return row.withOrigin(null);
  }

  @Override
  @NotNull
  Object entity(@NotNull UUID itemId, @NotNull Port row) {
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
     * Returns the port as the catalogue states it, so a correction can change one of its values.
     *
     * @return the catalogue port, of the strictest origin when the row is unattested
     */
    @NotNull
    private P4kItemPort stated() {
      P4kValueOrigin stated = Objects.requireNonNullElse(origin, P4kValueOrigin.ENCRYPTED);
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
