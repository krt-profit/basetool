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
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kSourced;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kStorageRegistration;
import java.util.HashMap;
import java.util.Map;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import tools.jackson.databind.JsonNode;

/**
 * Reads the player storage registrations of {@code placements.locationInventories} (REQ-P4K-083):
 * every slot of every inventory row names a starmap object and its flags, and every redirect names
 * the object whose storage another one uses. The slots of one object are folded into one
 * registration; of several redirects of one object, the first counts. A registration takes the
 * strictest origin of every slot folded into it, a redirect the strictest of its own cells
 * (REQ-P4K-085).
 */
final class P4kReducedStorage {

  /** The storage registrations. */
  static final String INVENTORIES = "placements.locationInventories";

  private final Map<String, Folded> registrations = new HashMap<>();
  private final Map<String, P4kSourced<String>> redirects = new HashMap<>();

  /**
   * Takes one inventory row.
   *
   * @param row the row
   */
  void accept(@NotNull JsonNode row) {
    for (JsonNode cell : P4kReducedCells.elements(row.get("locations"))) {
      JsonNode slot = P4kReducedCells.value(cell);
      String guid = P4kReducedCells.link(slot.get("location"));
      if (guid != null) {
        registrations.merge(
            guid,
            new Folded(
                P4kStorageRegistration.slot(
                    P4kReducedCells.bool(slot.get("visibleToPlayer")),
                    P4kReducedCells.bool(slot.get("lawful")),
                    P4kReducedCells.bool(slot.get("impoundLocation"))),
                P4kReducedCells.strictest(cell)),
            Folded::plus);
      }
    }
    for (JsonNode cell : P4kReducedCells.elements(row.get("locationRedirects"))) {
      JsonNode redirect = P4kReducedCells.value(cell);
      String location = P4kReducedCells.link(redirect.get("location"));
      String inventory = P4kReducedCells.link(redirect.get("inventoryLocation"));
      if (location != null && inventory != null) {
        redirects.putIfAbsent(
            location, new P4kSourced<>(inventory, P4kReducedCells.strictest(cell)));
      }
    }
  }

  /**
   * Returns the registration of one object.
   *
   * @param guid the object's GUID, or {@code null}
   * @return its registration with its origin, the absent value when no slot names it
   */
  @NotNull
  P4kSourced<P4kStorageRegistration> registration(@Nullable String guid) {
    Folded folded = guid == null ? null : registrations.get(guid);
    return folded == null
        ? P4kSourced.absent()
        : new P4kSourced<>(folded.registration(), folded.origin());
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
    return guid == null ? P4kSourced.absent() : redirects.getOrDefault(guid, P4kSourced.absent());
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
