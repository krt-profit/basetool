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

package de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.reduced;

import de.greluc.krt.profit.basetool.backend.catalogue.api.P4kValueOrigin;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kGap;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kSourced;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kStorageRegistration;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import tools.jackson.databind.JsonNode;

/**
 * Reads the player storage registrations of {@code placements.locationInventories} (REQ-P4K-083):
 * every slot of every inventory row names a starmap object and its flags, and every redirect names
 * the object whose storage another one uses. The slots of one object are folded into one
 * registration; of several redirects of one object, the first counts. A registration takes the
 * strictest origin of every slot folded into it, a redirect the strictest of its own cells
 * (REQ-P4K-085). A slot or redirect with a cell the catalogue cannot read leaves its object's
 * registration or redirect unreadable; one that does not even name its object leaves that of every
 * object no other row names unknown.
 */
final class P4kReducedStorage {

  /** The storage registrations. */
  static final String INVENTORIES = "placements.locationInventories";

  /** The slots of an inventory row. */
  static final String LOCATIONS = "locations";

  /** The redirects of an inventory row. */
  static final String REDIRECTS = "locationRedirects";

  /** The field of a slot and of a redirect naming its object. */
  private static final String LOCATION = "location";

  private final Map<String, Folded> registrations = new HashMap<>();
  private final Map<String, P4kSourced<String>> redirects = new HashMap<>();
  private final Set<String> unreadableRegistrations = new HashSet<>();
  private P4kGap withoutRegistration = P4kGap.UNSTATED;
  private P4kGap withoutRedirect = P4kGap.UNSTATED;

  /**
   * Takes one inventory row.
   *
   * @param row the row
   */
  void accept(@NotNull JsonNode row) {
    if (isListUnknown(row.get(LOCATIONS))) {
      withoutRegistration = P4kGap.UNKNOWN;
    }
    if (isListUnknown(row.get(REDIRECTS))) {
      withoutRedirect = P4kGap.UNKNOWN;
    }
    for (JsonNode cell : P4kReducedCells.elements(row.get(LOCATIONS))) {
      P4kReducedEntry slot = P4kReducedEntry.of(cell);
      String guid = slot.link(LOCATION);
      P4kStorageRegistration registration =
          P4kStorageRegistration.slot(
              slot.bool("visibleToPlayer"), slot.bool("lawful"), slot.bool("impoundLocation"));
      boolean unreadable = isUnreadable(slot);
      if (unreadable && guid == null) {
        withoutRegistration = P4kGap.UNKNOWN;
      } else if (unreadable) {
        unreadableRegistrations.add(guid);
      } else if (guid != null) {
        registrations.merge(guid, new Folded(registration, slot.strictest()), Folded::plus);
      }
    }
    for (JsonNode cell : P4kReducedCells.elements(row.get(REDIRECTS))) {
      P4kReducedEntry redirect = P4kReducedEntry.of(cell);
      String location = redirect.link(LOCATION);
      String inventory = redirect.link("inventoryLocation");
      boolean unreadable = isUnreadable(redirect);
      if (unreadable && location == null) {
        withoutRedirect = P4kGap.UNKNOWN;
      } else if (unreadable) {
        redirects.putIfAbsent(location, P4kSourced.missing(P4kGap.UNREADABLE));
      } else if (location != null && inventory != null) {
        redirects.putIfAbsent(location, new P4kSourced<>(inventory, redirect.strictest()));
      }
    }
  }

  private static boolean isUnreadable(@NotNull P4kReducedEntry entry) {
    return entry.gap() == P4kGap.UNREADABLE
        || !P4kReducedCells.unreadable(entry.cell(), LOCATION).isEmpty();
  }

  /**
   * Whether every entry of a list of an inventory row tells which object it belongs to.
   *
   * @param row the row
   * @param list {@link #LOCATIONS} or {@link #REDIRECTS}
   * @return {@code false} for a value that is no list and for an entry whose object cannot be read;
   *     {@code true} for a list the row leaves out or lacks
   */
  static boolean namesEveryObject(@NotNull JsonNode row, @NotNull String list) {
    return !P4kReducedCells.isNoList(row.get(list))
        && P4kReducedCells.elements(row.get(list)).stream()
            .allMatch(entry ->
                P4kReducedCells.value(entry).isObject()
                    && P4kReducedCells.sourcedLink(P4kReducedCells.child(entry, LOCATION)).gap()
                        != P4kGap.UNREADABLE);
  }

  /**
   * Returns the registration of one object.
   *
   * @param guid the object's GUID, or {@code null}
   * @return its registration with its origin; the absent value when no slot names it
   */
  @NotNull
  P4kSourced<P4kStorageRegistration> registration(@Nullable String guid) {
    if (guid != null && unreadableRegistrations.contains(guid)) {
      return P4kSourced.missing(P4kGap.UNREADABLE);
    }
    Folded folded = guid == null ? null : registrations.get(guid);
    return folded == null
        ? P4kSourced.missing(withoutRegistration)
        : new P4kSourced<>(folded.registration(), folded.origin());
  }

  private static boolean isListUnknown(@Nullable JsonNode list) {
    return !P4kReducedCells.value(list).isArray() && P4kReducedCells.gap(list) != P4kGap.UNSTATED;
  }

  /**
   * Returns the object whose storage one object uses.
   *
   * @param guid the object's GUID, or {@code null}
   * @return the GUID of the object its storage is redirected to with its origin, the absent value
   *     for none
   */
  @NotNull
  P4kSourced<String> inventoryOf(@Nullable String guid) {
    P4kSourced<String> none = P4kSourced.missing(withoutRedirect);
    return guid == null ? none : redirects.getOrDefault(guid, none);
  }

  /**
   * The registration folded from the slots read so far, with the strictest origin among them.
   *
   * @param registration the folded registration
   * @param origin the strictest origin of its slots
   */
  private record Folded(
      @NotNull P4kStorageRegistration registration, @NotNull P4kValueOrigin origin) {

    /**
     * Folds another slot of the same object into this registration.
     *
     * @param other the other slot
     * @return both folded, with the stricter origin
     */
    @NotNull
    Folded plus(@NotNull Folded other) {
      return new Folded(registration.plus(other.registration), origin.and(other.origin));
    }
  }
}
