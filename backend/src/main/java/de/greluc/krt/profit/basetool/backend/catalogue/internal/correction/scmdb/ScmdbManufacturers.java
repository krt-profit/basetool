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

package de.greluc.krt.profit.basetool.backend.catalogue.internal.correction.scmdb;

import de.greluc.krt.profit.basetool.backend.catalogue.internal.P4kManufacturerFamilies;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.P4kManufacturerRecordPath;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kManufacturerDto;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import lombok.AccessLevel;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Finds the brand an scmdb manufacturer text names (REQ-P4K-098), the way the import groups the
 * export's manufacturers into brands (REQ-P4K-058).
 *
 * <p>Only the canonical records name a brand, never a paint-logo or shop record. A record names its
 * brand by its code and by its English name, unless that name is borrowed from another brand; the
 * Basetool's manufacturer row holding a record's GUID names that record's brand by its name. A
 * brand's sibling stands for its primary. Texts compare stripped and without case.
 */
@RequiredArgsConstructor(access = AccessLevel.PRIVATE)
final class ScmdbManufacturers {

  /** The brands of the export. */
  @NotNull private final P4kManufacturerFamilies families;

  /** The brand GUIDs by folded name or code. */
  @NotNull private final Map<String, Set<UUID>> brandsByText;

  /**
   * Indexes the export's brands.
   *
   * @param manufacturers the export's manufacturers
   * @param rowNames the names of the Basetool's manufacturer rows by the P4K GUID each row holds
   * @return the index
   */
  @NotNull
  static ScmdbManufacturers of(
      @NotNull List<P4kManufacturerDto> manufacturers, @NotNull Map<UUID, String> rowNames) {
    List<P4kManufacturerDto> canonical =
        manufacturers.stream()
            .filter(record -> !P4kManufacturerRecordPath.isAuxiliary(record.recordPath()))
            .toList();
    P4kManufacturerFamilies families = P4kManufacturerFamilies.of(canonical);
    Map<String, Set<UUID>> brandsByText = new HashMap<>();
    for (P4kManufacturerDto record : canonical) {
      UUID guid = record.parsedGuid();
      if (guid == null) {
        continue;
      }
      UUID brand = brandOf(families, guid);
      add(brandsByText, record.code().value(), brand);
      if (families.lenderOf(guid) == null) {
        add(brandsByText, record.nameEn(), brand);
      }
      add(brandsByText, rowNames.get(guid), brand);
    }
    return new ScmdbManufacturers(families, brandsByText);
  }

  /**
   * Finds the manufacturer GUID an item takes for a text.
   *
   * @param text the manufacturer scmdb names
   * @param current the item's manufacturer GUID, or {@code null}
   * @return the current GUID when it belongs to the brand the text names, else that brand's
   *     primary; {@code null} when the text names no brand or several
   */
  @Nullable
  UUID guidFor(@NotNull String text, @Nullable UUID current) {
    Set<UUID> brands = brandsByText.getOrDefault(P4kManufacturerFamilies.fold(text), Set.of());
    if (brands.size() != 1) {
      return null;
    }
    UUID brand = brands.iterator().next();
    return current != null && brand.equals(brandOf(families, current)) ? current : brand;
  }

  /**
   * Returns the brand a record belongs to.
   *
   * @param families the export's brands
   * @param guid the record's GUID
   * @return the primary of the record's brand, the GUID itself outside a family
   */
  @NotNull
  private static UUID brandOf(@NotNull P4kManufacturerFamilies families, @NotNull UUID guid) {
    UUID primary = families.primaryOf(guid);
    return primary == null ? guid : primary;
  }

  /**
   * Indexes a brand under a text.
   *
   * @param brandsByText the index
   * @param text the name or code, or {@code null}
   * @param brand the brand's GUID
   */
  private static void add(
      @NotNull Map<String, Set<UUID>> brandsByText, @Nullable String text, @NotNull UUID brand) {
    String folded = P4kManufacturerFamilies.fold(text);
    if (!folded.isEmpty()) {
      brandsByText.computeIfAbsent(folded, _ -> new HashSet<>()).add(brand);
    }
  }
}
