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

import de.greluc.krt.profit.basetool.backend.catalogue.api.LoadoutFitReason;
import de.greluc.krt.profit.basetool.backend.catalogue.api.LoadoutFitVerdict;
import java.util.Collection;
import java.util.EnumSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.Unmodifiable;

/**
 * Judges whether an item fits one loadout port (REQ-P4K-103, ADR-0458): the port must take the
 * item's type and subtype and its size, the item must carry the tags the port requires, and the
 * port must offer the tags the item requires. Types and tags compare ignoring ASCII case, tags
 * without a leading {@code $}. The port's factory occupant always fits, since the game files place
 * some occupants outside their port's stated constraints.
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

  /** Whether the game marks the port {@code uneditable}. */
  private final boolean fixed;

  /** The port's type entries, each {@code Type} or {@code Type.SubType}. */
  @NotNull private final List<String> types;

  /** The smallest item size the port takes, or {@code null}. */
  @Nullable private final Integer minSize;

  /** The largest item size the port takes, or {@code null}. */
  @Nullable private final Integer maxSize;

  /** The tags the port requires, normalized. */
  @NotNull private final Set<String> requiredTags;

  /** The tags the port offers, normalized. */
  @NotNull private final Set<String> portTags;

  /**
   * Reads the constraints of a port.
   *
   * @param port the stored port
   */
  private LoadoutFitRule(@NotNull LoadoutPortColumns port) {
    factoryOccupant = port.getGameItemId();
    fixed = port.getFlags().contains(LoadoutPortForest.UNEDITABLE);
    types = List.copyOf(port.getTypes());
    minSize = port.getMinSize();
    maxSize = port.getMaxSize();
    requiredTags = normalized(port.getRequiredTags());
    portTags = normalized(port.getPortTags());
  }

  /**
   * Builds the rule of one port.
   *
   * @param port the stored port
   * @return the rule that judges items against it
   */
  @NotNull
  static LoadoutFitRule of(@NotNull LoadoutPortColumns port) {
    return new LoadoutFitRule(port);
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
   * @param tags the item's stored tags, or {@code null} when the catalogue states none
   * @return the verdict with every reason that holds
   */
  @NotNull
  Fit judge(@NotNull LoadoutCandidate item, @Nullable GameItemTags tags) {
    if (item.id().equals(factoryOccupant)) {
      return Fit.FACTORY;
    }
    Set<LoadoutFitReason> reasons = EnumSet.noneOf(LoadoutFitReason.class);
    if (fixed) {
      reasons.add(LoadoutFitReason.FIXED_PORT);
    }
    LoadoutFitReason type = type(item);
    if (type != null) {
      reasons.add(type);
    }
    LoadoutFitReason size = size(item.size());
    if (size != null) {
      reasons.add(size);
    }
    if (tags == null) {
      reasons.add(LoadoutFitReason.ITEM_TAGS_UNKNOWN);
    } else {
      if (!normalized(tags.getTags()).containsAll(requiredTags)) {
        reasons.add(LoadoutFitReason.MISSING_REQUIRED_TAG);
      }
      if (!portTags.containsAll(normalized(tags.getRequiredTags()))) {
        reasons.add(LoadoutFitReason.PORT_TAGS_INCOMPLETE);
      }
    }
    return Fit.of(reasons);
  }

  /**
   * Checks the item's type and subtype against the port's type entries. An entry without a subtype
   * takes every subtype of its type, and an item without a subtype fits every entry of its type.
   *
   * @param item the item's facts
   * @return the reason the type gives, or {@code null} when the port takes it
   */
  @Nullable
  private LoadoutFitReason type(@NotNull LoadoutCandidate item) {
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
   * The verdict of one item against one port.
   *
   * @param verdict the worst verdict among the reasons, {@code FITS} without any
   * @param reasons every reason that holds, in declaration order
   */
  record Fit(
      @NotNull LoadoutFitVerdict verdict, @NotNull @Unmodifiable List<LoadoutFitReason> reasons) {

    /** The verdict of the port's factory occupant. */
    static final Fit FACTORY = new Fit(LoadoutFitVerdict.FITS, List.of());

    /**
     * Copies the reasons.
     *
     * @param verdict the verdict
     * @param reasons the reasons
     */
    Fit {
      reasons = List.copyOf(reasons);
    }

    /**
     * Builds the verdict of some reasons.
     *
     * @param reasons the reasons that hold
     * @return the worst verdict among them with the reasons in declaration order
     */
    @NotNull
    static Fit of(@NotNull Set<LoadoutFitReason> reasons) {
      LoadoutFitVerdict verdict =
          reasons.stream()
              .map(LoadoutFitReason::getVerdict)
              .max(Enum::compareTo)
              .orElse(LoadoutFitVerdict.FITS);
      return new Fit(verdict, reasons.stream().sorted().toList());
    }
  }
}
