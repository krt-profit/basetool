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

import de.greluc.krt.profit.basetool.backend.catalogue.api.LoadoutFit;
import de.greluc.krt.profit.basetool.backend.catalogue.api.LoadoutFitReason;
import de.greluc.krt.profit.basetool.backend.catalogue.api.LoadoutItem;
import de.greluc.krt.profit.basetool.backend.catalogue.api.LoadoutItemTags;
import de.greluc.krt.profit.basetool.backend.catalogue.api.LoadoutPort;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipType;
import java.util.Collection;
import java.util.EnumSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.Unmodifiable;

/**
 * Judges whether an item fits one loadout port (REQ-P4K-103, ADR-0458): the port must be one a
 * member can set and take the item's type and subtype and its size, the item must carry the tags
 * the port requires, and the port must offer the tags the item requires. At a vehicle's own
 * (top-level) port the vehicle's tags add to the port's; at a port of a mounted item their reach is
 * undecided, so they can only leave the fit unverified. Types and tags compare ignoring ASCII case,
 * tags without a leading {@code $}. The port's factory occupant always fits, since the game files
 * place some occupants outside their port's stated constraints.
 */
final class LoadoutFitRule {

  /** The subtype the game files give an item that names none. */
  private static final String UNDEFINED_SUBTYPE = "UNDEFINED";

  /** What joins a type and its subtype in a port's type entry. */
  private static final char SUBTYPE_SEPARATOR = '.';

  /** The mark some tags carry in front. */
  private static final String TAG_MARK = "$";

  /** The port's factory occupant, or {@code null} when it holds none the catalogue knows. */
  @Nullable private final UUID factoryOccupant;

  /** Whether the game keeps a player from swapping the port's item. */
  private final boolean fixed;

  /** Whether a member sees the port, a hidden one of the shown equipment included. */
  private final boolean shown;

  /** Whether another port has the same path. */
  private final boolean pathShared;

  /** The port's type entries, each {@code Type} or {@code Type.SubType}. */
  @NotNull private final List<String> types;

  /** The smallest item size the port takes, or {@code null}. */
  @Nullable private final Integer minSize;

  /** The largest item size the port takes, or {@code null}. */
  @Nullable private final Integer maxSize;

  /** The tags the port requires, normalized. */
  @NotNull private final Set<String> requiredTags;

  /**
   * The tags the vehicle requires of the items on its own ports, normalized, or {@code null} when
   * the catalogue has not stated them.
   */
  @Nullable private final Set<String> vehicleRequiredTags;

  /** The tags the port offers, with the vehicle's at a vehicle's own port, normalized. */
  @NotNull private final Set<String> offeredTags;

  /** Whether the port is the vehicle's own, a top-level port of its tree. */
  private final boolean vehiclePort;

  /** Whether {@link #offeredTags} holds every tag the port offers. */
  private final boolean offeredComplete;

  /**
   * Reads the constraints of a port.
   *
   * @param port the port
   * @param vehicle the tags of the port's vehicle, or {@code null} when the catalogue has not
   *     stated them
   */
  private LoadoutFitRule(@NotNull LoadoutPort port, @Nullable VehicleTags vehicle) {
    factoryOccupant = port.itemId();
    fixed = port.fixed();
    shown = port.shown();
    pathShared = port.pathShared();
    types = port.types();
    minSize = port.minSize();
    maxSize = port.maxSize();
    requiredTags = normalized(port.requiredTags());
    vehicleRequiredTags = vehicle == null ? null : normalized(vehicle.requiredItemTags());
    vehiclePort = port.vehiclePort();
    Set<String> own = normalized(port.portTags());
    if (vehiclePort && vehicle != null) {
      offeredComplete = true;
      offeredTags = union(own, normalized(vehicle.itemPortTags()));
    } else {
      offeredComplete = false;
      offeredTags = own;
    }
  }

  /**
   * Builds the rule of one port.
   *
   * @param port the port
   * @param vehicle the tags of the port's vehicle, or {@code null} when the catalogue has not
   *     stated them
   * @return the rule that judges items against it
   */
  @NotNull
  static LoadoutFitRule of(@NotNull LoadoutPort port, @Nullable VehicleTags vehicle) {
    return new LoadoutFitRule(port, vehicle);
  }

  /**
   * Returns the item types the port takes, without their subtypes.
   *
   * @return the types in lower case, empty when the port takes none
   */
  @NotNull
  Set<String> takenTypes() {
    return types.stream()
        .map(LoadoutFitRule::typeOf)
        .map(type -> type.toLowerCase(Locale.ROOT))
        .collect(Collectors.toUnmodifiableSet());
  }

  /**
   * Judges one item against the port.
   *
   * @param item the item's facts
   * @return the verdict with every reason that holds
   */
  @NotNull
  LoadoutFit judge(@NotNull LoadoutItem item) {
    if (item.id().equals(factoryOccupant)) {
      return LoadoutFit.FITS;
    }
    Set<LoadoutFitReason> reasons = EnumSet.noneOf(LoadoutFitReason.class);
    if (fixed) {
      reasons.add(LoadoutFitReason.FIXED_PORT);
    }
    if (!shown) {
      reasons.add(LoadoutFitReason.HIDDEN_PORT);
    }
    if (pathShared) {
      reasons.add(LoadoutFitReason.PATH_SHARED);
    }
    LoadoutFitReason type = type(item);
    if (type != null) {
      reasons.add(type);
    }
    LoadoutFitReason size = size(item.size());
    if (size != null) {
      reasons.add(size);
    }
    tags(item.tags(), reasons);
    return LoadoutFit.of(reasons);
  }

  /**
   * Checks the tags each side requires of the other.
   *
   * @param tags the item's tags, or {@code null} when the catalogue states none
   * @param reasons takes the reasons the tags give
   */
  private void tags(@Nullable LoadoutItemTags tags, @NotNull Set<LoadoutFitReason> reasons) {
    if (vehicleRequiredTags == null) {
      reasons.add(LoadoutFitReason.VEHICLE_TAGS_UNKNOWN);
    }
    if (tags == null) {
      reasons.add(LoadoutFitReason.ITEM_TAGS_UNKNOWN);
      return;
    }
    Set<String> carried = normalized(tags.tags());
    if (!carried.containsAll(requiredTags)) {
      reasons.add(LoadoutFitReason.MISSING_REQUIRED_TAG);
    }
    if (vehicleRequiredTags != null && !carried.containsAll(vehicleRequiredTags)) {
      reasons.add(
          vehiclePort ? LoadoutFitReason.MISSING_REQUIRED_TAG : LoadoutFitReason.LACKS_VEHICLE_TAG);
    }
    if (!offeredTags.containsAll(normalized(tags.requiredTags()))) {
      reasons.add(
          offeredComplete
              ? LoadoutFitReason.PORT_LACKS_TAG
              : LoadoutFitReason.PORT_TAGS_INCOMPLETE);
    }
  }

  /**
   * Checks the item's type and subtype against the port's type entries. An entry without a subtype
   * takes every subtype of its type, and an item without a subtype fits every entry of its type.
   *
   * @param item the item's facts
   * @return the reason the type gives, or {@code null} when the port takes it
   */
  @Nullable
  private LoadoutFitReason type(@NotNull LoadoutItem item) {
    if (types.isEmpty()) {
      return LoadoutFitReason.TYPE_MISMATCH;
    }
    String type = item.type();
    if (type == null || type.isBlank()) {
      return LoadoutFitReason.TYPE_UNKNOWN;
    }
    for (String entry : types) {
      int separator = entry.indexOf(SUBTYPE_SEPARATOR);
      String entrySubType = separator < 0 ? null : entry.substring(separator + 1);
      if (typeOf(entry).equalsIgnoreCase(type) && subTypeMatches(entrySubType, item.subType())) {
        return null;
      }
    }
    return LoadoutFitReason.TYPE_MISMATCH;
  }

  /**
   * Returns the type of a port's type entry.
   *
   * @param entry the entry, {@code Type} or {@code Type.SubType}
   * @return the part before the subtype
   */
  @NotNull
  private static String typeOf(@NotNull String entry) {
    int separator = entry.indexOf(SUBTYPE_SEPARATOR);
    return separator < 0 ? entry : entry.substring(0, separator);
  }

  /**
   * Tells whether a port entry's subtype takes an item's subtype.
   *
   * @param entrySubType the entry's subtype, or {@code null} when it names none
   * @param itemSubType the item's subtype, or {@code null}
   * @return {@code true} when either names none or both are equal
   */
  private static boolean subTypeMatches(
      @Nullable String entrySubType, @Nullable String itemSubType) {
    if (entrySubType == null || itemSubType == null) {
      return true;
    }
    return anySubType(entrySubType)
        || anySubType(itemSubType)
        || entrySubType.equalsIgnoreCase(itemSubType);
  }

  /**
   * Checks the item's size against the port's range; an absent bound takes every size.
   *
   * @param size the item's size, or {@code null}
   * @return the reason the size gives, or {@code null} when the port takes it
   */
  @Nullable
  private LoadoutFitReason size(@Nullable Integer size) {
    if (minSize == null && maxSize == null) {
      return null;
    }
    if (size == null) {
      return LoadoutFitReason.SIZE_UNKNOWN;
    }
    boolean below = minSize != null && size < minSize;
    boolean above = maxSize != null && size > maxSize;
    return below || above ? LoadoutFitReason.SIZE_OUT_OF_RANGE : null;
  }

  /**
   * Tells whether a subtype names none, so it matches every subtype.
   *
   * @param subType the subtype
   * @return {@code true} for a blank or {@code UNDEFINED} subtype
   */
  private static boolean anySubType(@NotNull String subType) {
    return subType.isBlank() || UNDEFINED_SUBTYPE.equalsIgnoreCase(subType);
  }

  /**
   * Normalizes tags for comparison.
   *
   * @param tags the tags as stored
   * @return the tags without a leading {@code $}, in lower case
   */
  @NotNull
  private static Set<String> normalized(@NotNull Collection<String> tags) {
    return tags.stream()
        .map(tag -> tag.startsWith(TAG_MARK) ? tag.substring(TAG_MARK.length()) : tag)
        .map(tag -> tag.toLowerCase(Locale.ROOT))
        .collect(Collectors.toUnmodifiableSet());
  }

  /**
   * Joins two normalized tag sets.
   *
   * @param first the one set
   * @param second the other set
   * @return the tags of both
   */
  @NotNull
  private static Set<String> union(@NotNull Set<String> first, @NotNull Set<String> second) {
    return Stream.concat(first.stream(), second.stream()).collect(Collectors.toUnmodifiableSet());
  }

  /**
   * The tags a vehicle declares for its own ports (REQ-P4K-102).
   *
   * @param itemPortTags the tags it gives its own ports
   * @param requiredItemTags the tags it requires of the items on its own ports
   */
  record VehicleTags(
      @NotNull @Unmodifiable List<String> itemPortTags,
      @NotNull @Unmodifiable List<String> requiredItemTags) {

    /**
     * Copies the tags.
     *
     * @param itemPortTags the tags it gives its own ports
     * @param requiredItemTags the tags it requires of the items on its own ports
     */
    VehicleTags {
      itemPortTags = List.copyOf(itemPortTags);
      requiredItemTags = List.copyOf(requiredItemTags);
    }

    /**
     * Reads a ship type's vehicle tags.
     *
     * @param ship the ship type
     * @return its tags, or {@code null} when the catalogue has not stated both lists
     */
    @Nullable
    static VehicleTags of(@NotNull ShipType ship) {
      List<String> offered = ship.getItemPortTags();
      List<String> required = ship.getRequiredItemTags();
      return offered == null || required == null ? null : new VehicleTags(offered, required);
    }
  }
}
