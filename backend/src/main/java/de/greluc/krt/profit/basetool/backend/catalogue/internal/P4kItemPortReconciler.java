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
import de.greluc.krt.profit.basetool.backend.catalogue.internal.correction.P4kEntryCorrection;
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
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.springframework.stereotype.Component;

/**
 * Keeps {@code game_item_port} in step with the catalogue's {@code configurations.itemPorts}
 * (REQ-P4K-112). An APPLY writes only while the catalogue lists the port containers of every item
 * ({@link P4kCatalogue#ITEM_PORTS}): it replaces the ports of each listed item whose ports changed,
 * an item without a container losing its ports, keeps the ports of an item whose reading is unknown
 * but for those a correction changes, and a complete item kind also removes the ports of items it
 * no longer lists. Every run reports the fields of an unknown reading; a preview writes nothing.
 */
@Slf4j
@Component
@RequiredArgsConstructor
class P4kItemPortReconciler {

  /** The place a correction of an item's ports reaches. */
  static final String PORTS = "ports.ports";

  /** Orders stored ports by container, then ordinal, the order a reading lists them in. */
  private static final Comparator<Port> ORDER =
      Comparator.comparingInt(Port::container).thenComparingInt(Port::ordinal);

  private final GameItemPortRepository portRepository;
  private final EntityManager entityManager;

  /**
   * Reconciles the port definitions of a run; items must be reconciled first.
   *
   * @param catalogue the catalogue, for its items and their completeness
   * @param context the run
   */
  void reconcile(@NotNull P4kCatalogue catalogue, @NotNull P4kImportContext context) {
    catalogue.items().forEach(item -> reportUnknown(item, context));
    if (!context.isApply() || !catalogue.head().isComplete(P4kCatalogue.ITEM_PORTS)) {
      return;
    }
    P4kRowIds items = P4kRowIds.load(entityManager, P4kKind.ITEM, context);
    Map<UUID, List<Port>> stored = storedPorts();
    Set<UUID> listed = new HashSet<>();
    List<UUID> outdated = new ArrayList<>();
    List<GameItemPort> fresh = new ArrayList<>();
    for (P4kItemDto item : catalogue.items()) {
      UUID itemId = items.id(item.guid());
      P4kItemPorts reading = item.ports();
      if (itemId == null || !listed.add(itemId)) {
        continue;
      }
      List<Port> current = stored.getOrDefault(itemId, List.of());
      List<Port> declared =
          declared(reading, current, context.corrections(P4kKind.ITEM, item.guid()));
      if (declared.equals(current)) {
        continue;
      }
      if (!current.isEmpty()) {
        outdated.add(itemId);
      }
      declared.forEach(port -> fresh.add(port.row(itemId)));
    }
    if (catalogue.head().isComplete(P4kKind.ITEM) && !catalogue.items().isEmpty()) {
      stored.keySet().stream().filter(itemId -> !listed.contains(itemId)).forEach(outdated::add);
    }
    P4kLinkDiff.inChunks(outdated, portRepository::deleteByItems);
    P4kRowBatches.persist(entityManager, fresh);
    log.info(
        "P4K item ports stored: ports of {} items deleted, {} ports written",
        outdated.size(),
        fresh.size());
  }

  /**
   * Returns the ports an item should hold: those of its reading, or the stored ones of an unknown
   * reading, corrected where a correction reaches them.
   *
   * @param reading the item's corrected reading, or {@code null} without a port container
   * @param current the stored ports
   * @param corrections the corrections the run laid over the item
   * @return the ports in the order of container and ordinal
   */
  @NotNull
  private static List<Port> declared(
      @Nullable P4kItemPorts reading,
      @NotNull List<Port> current,
      @NotNull P4kRecordCorrections corrections) {
    if (reading == null) {
      return List.of();
    }
    if (reading.isKnown() || corrections.replace(PORTS)) {
      return reading.ports().stream().map(Port::of).toList();
    }
    List<P4kEntryCorrection<Port>> corrected =
        corrections.entries(PORTS, P4kItemPort.class).stream()
            .map(correction -> correction.as(Port::of))
            .toList();
    return P4kEntryCorrection.over(
            current, corrected, port -> List.of(port.container(), port.ordinal()))
        .stream()
        .sorted(ORDER)
        .toList();
  }

  /**
   * Reports each field of an item's unknown reading, once per field.
   *
   * @param item the catalogue item
   * @param context the run
   */
  private static void reportUnknown(@NotNull P4kItemDto item, @NotNull P4kImportContext context) {
    P4kItemPorts reading = item.ports();
    if (reading == null) {
      return;
    }
    reading.unreadable().stream()
        .sorted()
        .forEach(field ->
            context.getReport().unknownValue(P4kKind.ITEM, item, P4kItemPorts.FIELD, field));
  }

  /**
   * Reads the stored ports, detached so a replacement can reuse their keys, grouped by item.
   *
   * @return the ports in the order of container and ordinal, by item id
   */
  @NotNull
  private Map<UUID, List<Port>> storedPorts() {
    Map<UUID, List<Port>> stored = new HashMap<>();
    for (GameItemPort row : portRepository.findAll()) {
      entityManager.detach(row);
      stored.computeIfAbsent(row.getGameItemId(), _ -> new ArrayList<>()).add(Port.of(row));
    }
    stored.replaceAll((_, ports) -> ports.stream().sorted(ORDER).toList());
    return stored;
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
   * @param origin the origin, {@code null} for a row no APPLY attested
   */
  private record Port(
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
      @Nullable P4kValueOrigin origin) {

    /** Copies the lists, so a stored list compares equal to a read one. */
    private Port {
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
