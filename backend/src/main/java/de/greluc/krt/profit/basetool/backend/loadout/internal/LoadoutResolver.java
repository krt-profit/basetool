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

import de.greluc.krt.profit.basetool.backend.catalogue.api.LoadoutCatalogue;
import de.greluc.krt.profit.basetool.backend.catalogue.api.LoadoutFactoryPart;
import de.greluc.krt.profit.basetool.backend.catalogue.api.LoadoutFit;
import de.greluc.krt.profit.basetool.backend.catalogue.api.LoadoutFitReason;
import de.greluc.krt.profit.basetool.backend.catalogue.api.LoadoutItem;
import de.greluc.krt.profit.basetool.backend.catalogue.api.LoadoutPort;
import de.greluc.krt.profit.basetool.backend.catalogue.api.LoadoutSlotKind;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeMap;
import java.util.UUID;
import org.jetbrains.annotations.Contract;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * The one resolution of a loadout (REQ-LOADOUT-024): walks the ship's port tree from the top down
 * and decides the part of every port from the member's entry, the default loadout and the fit rule.
 *
 * <p>Below a part that is not its port's factory occupant, that part's own port tree counts. A slot
 * whose path several ports share takes no entry, and neither does a port no surface lists
 * (REQ-LOADOUT-004, REQ-LOADOUT-029).
 */
final class LoadoutResolver {

  private final UUID shipTypeId;
  private final LoadoutCatalogue catalogue;

  /** The entries no port took so far, by slot key. */
  private final Map<String, SlotEntry> open;

  private LoadoutResolver(
      @NotNull UUID shipTypeId,
      @NotNull LoadoutCatalogue catalogue,
      @NotNull Map<String, SlotEntry> entries) {
    this.shipTypeId = shipTypeId;
    this.catalogue = catalogue;
    this.open = new TreeMap<>(entries);
  }

  /**
   * Resolves the equipment of a loadout.
   *
   * @param shipTypeId the ship's type
   * @param equipment what the member set
   * @param catalogue a snapshot that holds the ship type and every item the equipment names
   * @return every port with the part that counts, the entries without a slot and the paint
   */
  static @NotNull ResolvedLoadout resolve(
      @NotNull UUID shipTypeId,
      @NotNull LoadoutEquipment equipment,
      @NotNull LoadoutCatalogue catalogue) {
    LoadoutResolver resolver = new LoadoutResolver(shipTypeId, catalogue, equipment.entries());
    List<ResolvedSlot> slots = resolver.level(catalogue.shipPorts(shipTypeId), null, true);
    return new ResolvedLoadout(
        slots, List.copyOf(resolver.open.values()), resolver.paint(equipment.paintItemId()));
  }

  /**
   * Resolves the paint.
   *
   * @param paintItemId the paint the loadout names, or {@code null}
   * @return the paint, or {@code null} for the factory one
   */
  private @Nullable ResolvedPaint paint(@Nullable UUID paintItemId) {
    return paintItemId == null
        ? null
        : new ResolvedPaint(named(paintItemId), catalogue.paints(shipTypeId).contains(paintItemId));
  }

  /**
   * Returns the facts of an item the loadout names.
   *
   * @param itemId the item
   * @return its facts
   */
  private @NotNull LoadoutItem named(@NotNull UUID itemId) {
    return Objects.requireNonNull(catalogue.item(itemId), "the snapshot holds every named item");
  }

  /**
   * Resolves some siblings.
   *
   * @param ports the siblings in game order
   * @param parentPath the path of the port above, or {@code null} for the top level
   * @param parentShown whether every port above is shown
   * @return the resolved siblings
   */
  private @NotNull List<ResolvedSlot> level(
      @NotNull List<LoadoutPort> ports, @Nullable String parentPath, boolean parentShown) {
    if (ports.isEmpty()) {
      return List.of();
    }
    List<ResolvedSlot> resolved = new ArrayList<>(ports.size());
    for (LoadoutPort port : ports) {
      resolved.add(slot(port, port.path(parentPath), parentShown && port.shown()));
    }
    return List.copyOf(resolved);
  }

  /**
   * Resolves one port with the ports below it.
   *
   * @param port the port
   * @param path its path from the ship
   * @param shown whether it and every port above are shown
   * @return the resolved port
   */
  private @NotNull ResolvedSlot slot(
      @NotNull LoadoutPort port, @NotNull String path, boolean shown) {
    LoadoutSlotKind kind = LoadoutSlotKind.ofPort(port.types(), factoryPartType(port));
    boolean listed = shown && kind != null;
    SlotEntry set = listed && !port.pathShared() ? open.remove(SlotEntry.key(path)) : null;
    JudgedEntry entry = set == null ? null : judged(port, set);
    PartOrigin origin = origin(entry);
    UUID itemId =
        entry == null || origin == PartOrigin.STAND_IN ? port.itemId() : entry.entry().itemId();
    LoadoutItem item = itemId == null ? null : catalogue.item(itemId);
    return new ResolvedSlot(
        path,
        port,
        kind,
        listed,
        origin,
        itemId,
        item,
        item == null && origin != PartOrigin.ENTRY ? factoryPart(port) : null,
        entry,
        level(portsBelow(port, origin, itemId), path, shown),
        !bringsOwnPorts(port, origin, itemId) || catalogue.statesItemPorts(itemId));
  }

  /**
   * Returns what the catalogue states about a port's factory part that is no item.
   *
   * @param port the port
   * @return the part, or {@code null} when the port holds none or nothing is stored about it
   */
  private @Nullable LoadoutFactoryPart factoryPart(@NotNull LoadoutPort port) {
    return port.itemGuid() == null ? null : catalogue.factoryPart(port.itemGuid());
  }

  /**
   * Tells whether the ports below a port are those of the part's own tree.
   *
   * @param port the port
   * @param origin where its part comes from
   * @param itemId the part, or {@code null}
   * @return {@code true} for a part of the member that is not the factory occupant
   */
  @Contract("_, _, null -> false")
  private static boolean bringsOwnPorts(
      @NotNull LoadoutPort port, @NotNull PartOrigin origin, @Nullable UUID itemId) {
    return origin == PartOrigin.ENTRY && itemId != null && !itemId.equals(port.itemId());
  }

  /**
   * Returns the ports the part of a port brings.
   *
   * @param port the port
   * @param origin where its part comes from
   * @param itemId the part, or {@code null}
   * @return the port's own nested ports below the factory occupant, else the part's
   */
  private @NotNull List<LoadoutPort> portsBelow(
      @NotNull LoadoutPort port, @NotNull PartOrigin origin, @Nullable UUID itemId) {
    if (bringsOwnPorts(port, origin, itemId)) {
      return catalogue.itemPorts(itemId);
    }
    return origin == PartOrigin.ENTRY && itemId == null ? List.of() : port.ports();
  }

  /**
   * Judges an entry against its port.
   *
   * @param port the port
   * @param entry the entry
   * @return the entry with its verdict
   */
  private @NotNull JudgedEntry judged(@NotNull LoadoutPort port, @NotNull SlotEntry entry) {
    UUID itemId = entry.itemId();
    if (itemId == null) {
      return new JudgedEntry(
          entry,
          false,
          port.fixed() ? LoadoutFit.of(Set.of(LoadoutFitReason.FIXED_PORT)) : LoadoutFit.FITS);
    }
    LoadoutItem item = named(itemId);
    return new JudgedEntry(
        entry,
        !item.selectable() && !itemId.equals(port.itemId()),
        catalogue.judge(shipTypeId, port, item));
  }

  /**
   * Returns where the part of a port comes from.
   *
   * @param entry the member's entry on it, or {@code null}
   * @return the origin
   */
  private static @NotNull PartOrigin origin(@Nullable JudgedEntry entry) {
    if (entry == null) {
      return PartOrigin.DEFAULT;
    }
    return entry.stale() ? PartOrigin.STAND_IN : PartOrigin.ENTRY;
  }

  /**
   * Returns the type of a port's factory part, which decides the kind of a port without types.
   *
   * @param port the port
   * @return the type, or {@code null} when the port holds none the catalogue knows
   */
  private @Nullable String factoryPartType(@NotNull LoadoutPort port) {
    LoadoutItem part = port.itemId() == null ? null : catalogue.item(port.itemId());
    return part == null ? null : part.type();
  }
}
