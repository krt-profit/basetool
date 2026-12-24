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
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kCatalogueHead;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kKind;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kPaintDto;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kSourced;
import jakarta.persistence.EntityManager;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.springframework.stereotype.Component;

/**
 * Keeps {@code ship_type_paint} in step with the catalogue's {@code paints} (REQ-P4K-041): the
 * paint itself is an item the item reconciler matched, and an APPLY sets the ship links of every
 * listed paint to the ship types its {@code shipGuids} resolve to, each link with the stricter
 * origin of the paint's and the ship's GUID (REQ-P4K-085). A complete paints kind also removes the
 * links of paints it no longer lists; an empty one removes nothing. Removing more links than the
 * mass guard allows needs the admin's override (REQ-P4K-012), and a link kept without the
 * catalogue's confirmation loses its origin.
 */
@Component
@RequiredArgsConstructor
class P4kPaintReconciler {

  private final ShipTypePaintRepository paintRepository;
  private final EntityManager entityManager;

  /**
   * Links the paints of a run; items and ships must be reconciled first. A preview counts the links
   * and writes nothing.
   *
   * @param paints the catalogue's paints
   * @param head the catalogue's head, for the completeness of the paints kind
   * @param context the run
   */
  void reconcile(
      @NotNull List<P4kPaintDto> paints,
      @NotNull P4kCatalogueHead head,
      @NotNull P4kImportContext context) {
    P4kRowIds items = P4kRowIds.load(entityManager, P4kKind.ITEM, context);
    P4kRowIds ships = P4kRowIds.load(entityManager, P4kKind.SHIP, context);
    Map<UUID, Map<UUID, ShipTypePaint>> stored = storedLinks();
    Set<UUID> listed = new HashSet<>();
    List<ShipTypePaint> gone = new ArrayList<>();
    List<ShipTypePaint> kept = new ArrayList<>();
    for (P4kPaintDto paint : paints) {
      UUID itemId = items.id(paint.itemGuid());
      if (itemId == null || !listed.add(itemId)) {
        continue;
      }
      Map<UUID, P4kValueOrigin> fits = new HashMap<>();
      List<P4kSourced<String>> shipGuids =
          paint.shipGuids() == null ? List.of() : paint.shipGuids();
      for (P4kSourced<String> shipGuid : shipGuids) {
        UUID shipId = ships.id(shipGuid.value());
        if (shipId != null) {
          fits.merge(shipId, paint.itemOrigin().and(shipGuid.origin()), P4kValueOrigin::and);
        }
      }
      context.getReport().paintLinked(fits.size());
      Map<UUID, ShipTypePaint> current = stored.getOrDefault(itemId, Map.of());
      P4kLinkDiff<UUID> diff = P4kLinkDiff.of(fits.keySet(), current.keySet());
      diff.removed().forEach(shipId -> gone.add(current.get(shipId)));
      if (context.isApply()) {
        diff.added()
            .forEach(shipId ->
                entityManager.persist(new ShipTypePaint(shipId, itemId, fits.get(shipId))));
        current.forEach((shipId, link) -> {
          P4kValueOrigin origin = fits.get(shipId);
          if (origin != null && origin != link.getP4kValueOrigin()) {
            link.setP4kValueOrigin(origin);
          }
        });
      }
    }
    P4kTableSweep sweep = new P4kTableSweep(P4kKind.ITEM, head, context);
    P4kSweepOutcome unlistedKept = sweep.keepsUnlisted(P4kCatalogue.PAINTS, !paints.isEmpty());
    stored.forEach((itemId, links) -> {
      if (!listed.contains(itemId)) {
        (unlistedKept == null ? gone : kept).addAll(links.values());
      }
    });
    int known = stored.values().stream().mapToInt(Map::size).sum();
    boolean removes = sweep.removesListed(P4kCatalogue.PAINTS, unlistedKept, known, gone.size());
    if (!context.isApply()) {
      return;
    }
    if (removes) {
      P4kLinkDiff.inChunks(gone, paintRepository::deleteAllInBatch);
    } else {
      kept.addAll(gone);
    }
    kept.forEach(link -> link.setP4kValueOrigin(null));
  }

  /**
   * Reads the stored links, grouped by paint and ship type.
   *
   * @return the links per paint item and ship type
   */
  @NotNull
  private Map<UUID, Map<UUID, ShipTypePaint>> storedLinks() {
    Map<UUID, Map<UUID, ShipTypePaint>> stored = new HashMap<>();
    for (ShipTypePaint link : paintRepository.findAll()) {
      stored
          .computeIfAbsent(link.getGameItemId(), _ -> new HashMap<>())
          .put(link.getShipTypeId(), link);
    }
    return stored;
  }
}
