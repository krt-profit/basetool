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

import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kCatalogueHead;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kGuids;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kKind;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kShipDto;
import de.greluc.krt.profit.basetool.backend.kernel.StringNormalization;
import jakarta.persistence.EntityManager;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.springframework.stereotype.Component;

/**
 * Keeps {@code ship_type_p4k_variant} in step with the catalogue's variant groups (REQ-P4K-032): an
 * APPLY writes every variant with a GUID, a class name the catalogue does not repeat and a {@code
 * variantOf}, and a complete ships kind deletes the variants it no longer lists; one that lists no
 * variant at all deletes nothing, as the sweep skips an empty kind. Deleting more of them than the
 * mass guard allows needs the admin's override (REQ-P4K-012). A variant whose {@code variantOf}
 * cannot be read stays, as does one the catalogue gives no class name of its own. A variant keeps
 * the stricter origin of its identity and its {@code variantOf}, and none while the catalogue does
 * not confirm it (REQ-P4K-085).
 */
@Component
@RequiredArgsConstructor
class P4kShipVariants {

  /** The name of the variants in the report. */
  private static final String TABLE = "shipVariants";

  /** The place of the base's GUID in a ship record. */
  private static final String VARIANT_OF = "variantOf";

  private final ShipTypeP4kVariantRepository variantRepository;
  private final EntityManager entityManager;

  /**
   * Reports the bases nobody can read and writes the variant groups of an APPLY; a preview writes
   * nothing and reports what an APPLY would delete.
   *
   * @param ships the catalogue's ships
   * @param head the catalogue's head, for the completeness of the ships kind
   * @param context the run
   */
  void write(
      @NotNull List<P4kShipDto> ships,
      @NotNull P4kCatalogueHead head,
      @NotNull P4kImportContext context) {
    ships.forEach(
        ship -> context.getReport().ifUnreadable(P4kKind.SHIP, ship, VARIANT_OF, ship.variantOf()));
    Map<UUID, ShipTypeP4kVariant> wanted = wanted(ships, context);
    Set<UUID> unread = unread(ships, context);
    P4kTableSweep sweep = new P4kTableSweep(P4kKind.SHIP, head, context);
    P4kSweepOutcome unlistedKept =
        sweep.keepsUnlisted(P4kKind.SHIP.getCatalogueField(), !wanted.isEmpty());
    Map<String, UUID> claimedBy = new HashMap<>();
    wanted.values().forEach(v -> claimedBy.put(folded(v.getClassName()), v.getVariantUuid()));
    List<ShipTypeP4kVariant> rows = variantRepository.findAll();
    Map<UUID, ShipTypeP4kVariant> stored = new HashMap<>();
    List<ShipTypeP4kVariant> replaced = new ArrayList<>();
    List<ShipTypeP4kVariant> unlisted = new ArrayList<>();
    List<ShipTypeP4kVariant> kept = new ArrayList<>();
    for (ShipTypeP4kVariant row : rows) {
      UUID guid = row.getVariantUuid();
      UUID claimant = claimedBy.get(folded(row.getClassName()));
      if ((claimant != null && !claimant.equals(guid)) || isCorrectedAway(guid, wanted, context)) {
        replaced.add(row);
      } else if (wanted.containsKey(guid)) {
        stored.put(guid, row);
      } else {
        (unlistedKept == null && !unread.contains(guid) ? unlisted : kept).add(row);
      }
    }
    boolean removes =
        sweep.removesListed(
            TABLE, unlistedKept, new P4kTableSweep.Rows(rows.size(), unlisted.size(), kept.size()));
    if (!context.isApply()) {
      return;
    }
    (removes ? replaced : kept).addAll(unlisted);
    kept.forEach(row -> row.setP4kValueOrigin(null));
    delete(replaced);
    wanted.forEach((guid, variant) -> {
      ShipTypeP4kVariant row = stored.get(guid);
      if (row == null) {
        entityManager.persist(variant);
      } else {
        row.setClassName(variant.getClassName());
        row.setBaseUuid(variant.getBaseUuid());
        row.setP4kValueOrigin(variant.getP4kValueOrigin());
      }
    });
  }

  /**
   * Deletes rows in one statement and drops them from the persistence context, so a row of the same
   * GUID can follow.
   *
   * @param rows the rows
   */
  private void delete(@NotNull List<ShipTypeP4kVariant> rows) {
    if (rows.isEmpty()) {
      return;
    }
    rows.forEach(entityManager::detach);
    variantRepository.deleteAllByIdInBatch(
        rows.stream().map(ShipTypeP4kVariant::getVariantUuid).toList());
  }

  /**
   * Tells whether a correction states that a ship is no variant; its row neither counts for the
   * mass guard nor stays behind it (REQ-P4K-092).
   *
   * @param guid the ship's GUID
   * @param wanted the variants the corrected catalogue lists
   * @param context the run
   * @return {@code true} when one does
   */
  private static boolean isCorrectedAway(
      @NotNull UUID guid,
      @NotNull Map<UUID, ShipTypeP4kVariant> wanted,
      @NotNull P4kImportContext context) {
    return !wanted.containsKey(guid)
        && context.corrections(P4kKind.SHIP, guid.toString()).clear(VARIANT_OF);
  }

  /**
   * Finds the ships about whose variant row the catalogue does not tell: their {@code variantOf}
   * cannot be read or is not told about, or they name a base but no class name of their own.
   *
   * @param ships the catalogue's ships
   * @param context the run
   * @return their GUIDs
   */
  @NotNull
  private static Set<UUID> unread(
      @NotNull List<P4kShipDto> ships, @NotNull P4kImportContext context) {
    return ships.stream()
        .filter(ship ->
            ship.variantOf().keepsStored()
                || (baseOf(ship) != null && classNameOf(ship, context) == null))
        .map(P4kShipDto::parsedGuid)
        .filter(Objects::nonNull)
        .collect(Collectors.toUnmodifiableSet());
  }

  /**
   * Reads the variants the catalogue lists: a GUID, a class name it does not repeat and a {@code
   * variantOf} other than itself.
   *
   * @param ships the catalogue's ships
   * @param context the run
   * @return the variants by GUID, unsaved
   */
  @NotNull
  private static Map<UUID, ShipTypeP4kVariant> wanted(
      @NotNull List<P4kShipDto> ships, @NotNull P4kImportContext context) {
    Map<UUID, ShipTypeP4kVariant> wanted = new LinkedHashMap<>();
    for (P4kShipDto ship : ships) {
      UUID guid = ship.parsedGuid();
      UUID base = baseOf(ship);
      String className = classNameOf(ship, context);
      if (guid != null && base != null && className != null) {
        wanted.put(
            guid,
            new ShipTypeP4kVariant(
                guid, className, base, ship.identityOrigin().and(ship.variantOf().origin())));
      }
    }
    return wanted;
  }

  /**
   * Reads the base a ship names.
   *
   * @param ship the ship
   * @return the base's GUID, or {@code null} for none and for the ship itself
   */
  @Nullable
  private static UUID baseOf(@NotNull P4kShipDto ship) {
    UUID base = P4kGuids.parse(ship.variantOf().value());
    return base == null || base.equals(ship.parsedGuid()) ? null : base;
  }

  /**
   * Reads the class name a ship has for itself.
   *
   * @param ship the ship
   * @param context the run
   * @return the class name, or {@code null} for none, for one the catalogue repeats and for one the
   *     column does not hold
   */
  @Nullable
  private static String classNameOf(@NotNull P4kShipDto ship, @NotNull P4kImportContext context) {
    String className = StringNormalization.blankToNull(ship.className());
    return className == null
            || context.isRepeatedClassName(P4kKind.SHIP, className)
            || !P4kColumnLimits.of(ShipTypeP4kVariant.class)
                .holds(P4kReportColumns.CLASS_NAME, className.strip())
        ? null
        : className.strip();
  }

  /**
   * Folds a class name for a comparison ignoring case, as the table's unique index does.
   *
   * @param className the class name
   * @return the lower-cased class name
   */
  @NotNull
  private static String folded(@NotNull String className) {
    return className.toLowerCase(Locale.ROOT);
  }
}
