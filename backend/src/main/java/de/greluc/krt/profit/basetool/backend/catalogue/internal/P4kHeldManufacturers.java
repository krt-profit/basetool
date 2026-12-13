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

import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kGuids;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kManufacturerDto;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.Unmodifiable;

/**
 * The unmatched manufacturer records one run holds until its items and ships decide which a seeded
 * row references (REQ-P4K-021): each record of its own brand, with the unmatched siblings the
 * brand's row covers once it exists (REQ-P4K-058). A reference to the brand or to any held sibling
 * takes the whole brand.
 */
final class P4kHeldManufacturers {

  /** The held records of their own brand by GUID, in the order the run held them. */
  private final Map<UUID, P4kManufacturerDto> brands = new LinkedHashMap<>();

  /** The unmatched siblings by their brand's GUID, in the order the run found them. */
  private final Map<UUID, List<Held>> siblings = new LinkedHashMap<>();

  /** The brand's GUID of every unmatched sibling. */
  private final Map<UUID, UUID> brandOfSibling = new HashMap<>();

  /**
   * One held catalogue record.
   *
   * @param guid the record's GUID
   * @param record the record
   */
  record Held(@NotNull UUID guid, @NotNull P4kManufacturerDto record) {}

  /**
   * A held brand taken for a seeded row.
   *
   * @param primary the brand's own record
   * @param siblings the brand's unmatched siblings, which resolve to the row created from it
   */
  record Brand(@NotNull Held primary, @NotNull @Unmodifiable List<Held> siblings) {}

  /**
   * Holds an unmatched record of its own brand.
   *
   * @param guid the record's GUID
   * @param record the record
   */
  void hold(@NotNull UUID guid, @NotNull P4kManufacturerDto record) {
    brands.put(guid, record);
  }

  /**
   * Holds an unmatched sibling with its brand; {@link #releaseSiblingsOfUnheldBrands} later gives
   * back the siblings whose brand the run did not hold.
   *
   * @param guid the sibling's GUID
   * @param brand the GUID of its brand's primary
   * @param record the sibling's record
   */
  void holdSibling(@NotNull UUID guid, @NotNull UUID brand, @NotNull P4kManufacturerDto record) {
    siblings.computeIfAbsent(brand, _ -> new ArrayList<>()).add(new Held(guid, record));
    brandOfSibling.put(guid, brand);
  }

  /**
   * Releases the unmatched siblings whose brand the run holds no record of, since no seeded row can
   * create their brand; call it once every manufacturer record is matched.
   *
   * @return the released sibling records, in the order the run found them
   */
  @NotNull
  @Unmodifiable
  List<P4kManufacturerDto> releaseSiblingsOfUnheldBrands() {
    List<P4kManufacturerDto> released = new ArrayList<>();
    Iterator<Map.Entry<UUID, List<Held>>> entries = siblings.entrySet().iterator();
    while (entries.hasNext()) {
      Map.Entry<UUID, List<Held>> entry = entries.next();
      if (!brands.containsKey(entry.getKey())) {
        entry.getValue().forEach(sibling -> released.add(sibling.record()));
        entries.remove();
      }
    }
    return List.copyOf(released);
  }

  /**
   * Takes the held brand a seeded row references by the brand's own GUID or a sibling's.
   *
   * @param guid the referenced manufacturer GUID text, or {@code null}
   * @return the brand with its siblings, or {@code null} when the run holds none for the GUID
   */
  @Nullable
  Brand take(@Nullable String guid) {
    UUID parsed = P4kGuids.parse(guid);
    if (parsed == null) {
      return null;
    }
    UUID brandGuid = brandOfSibling.getOrDefault(parsed, parsed);
    P4kManufacturerDto brand = brands.remove(brandGuid);
    if (brand == null) {
      return null;
    }
    List<Held> covered = siblings.remove(brandGuid);
    return new Brand(
        new Held(brandGuid, brand), covered == null ? List.of() : List.copyOf(covered));
  }

  /**
   * Lists the held records no seeded row took: each brand's record followed by its siblings.
   *
   * @return the records in the order the run held them
   */
  @NotNull
  @Unmodifiable
  List<P4kManufacturerDto> remaining() {
    List<P4kManufacturerDto> left = new ArrayList<>();
    brands.forEach((guid, brand) -> {
      left.add(brand);
      siblings.getOrDefault(guid, List.of()).forEach(sibling -> left.add(sibling.record()));
    });
    return List.copyOf(left);
  }
}
