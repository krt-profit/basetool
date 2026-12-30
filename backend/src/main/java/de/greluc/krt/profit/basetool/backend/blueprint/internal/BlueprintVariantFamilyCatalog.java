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

package de.greluc.krt.profit.basetool.backend.blueprint.internal;

import de.greluc.krt.profit.basetool.backend.blueprint.api.ProductKeys;
import de.greluc.krt.profit.basetool.backend.catalogue.api.BlueprintIdNameRow;
import de.greluc.krt.profit.basetool.backend.catalogue.api.BlueprintRepository;
import de.greluc.krt.profit.basetool.backend.platform.api.CacheConfig;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Unmodifiable;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * Resolves variant families and exact recipe names from the same cached catalogue (REQ-INV-012).
 */
@Component
@RequiredArgsConstructor
public class BlueprintVariantFamilyCatalog {

  private final BlueprintRepository blueprintRepository;
  private final ProductKeys productKeys;
  private final BlueprintVariantFamilyResolver familyResolver;

  /**
   * Uses the first recipe in catalogue order per GUID and keeps every spelling for name keys.
   *
   * @return the snapshot shared by the owner and correction reads
   */
  @NotNull
  @Cacheable(cacheNames = CacheConfig.BLUEPRINT_FAMILY_INDEX_CACHE)
  @Transactional(readOnly = true)
  public Index familyIndex() {
    Map<String, Set<String>> families = new HashMap<>();
    Map<String, Set<String>> names = new HashMap<>();
    Set<UUID> indexed = new HashSet<>();
    for (BlueprintIdNameRow row : blueprintRepository.findActiveIdNameRows()) {
      String outputName = row.outputName();
      UUID guid = row.producedItemGuid();
      if (outputName == null || (guid != null && !indexed.add(guid))) {
        continue;
      }
      String productKey = productKeys.of(guid, outputName);
      if (productKey.isEmpty()) {
        continue;
      }
      if (guid == null) {
        names.computeIfAbsent(productKey, _ -> new HashSet<>()).add(outputName);
      }
      String familyKey = familyResolver.familyKey(outputName);
      if (familyKey.isEmpty()) {
        continue;
      }
      families.computeIfAbsent(familyKey, _ -> new HashSet<>()).add(productKey);
    }
    return new Index(families, names);
  }

  /**
   * An immutable snapshot of the active recipes grouped for owner and correction lookups.
   *
   * @param productsByFamily the product keys in each variant family
   * @param outputNamesByProduct exact stored spellings for products without a produced-item GUID
   */
  public record Index(
      @NotNull @Unmodifiable Map<String, Set<String>> productsByFamily,
      @NotNull @Unmodifiable Map<String, Set<String>> outputNamesByProduct) {

    /**
     * Freezes both lookups and their sets.
     *
     * @param productsByFamily the product keys in each family
     * @param outputNamesByProduct the stored spellings behind each fallback key
     */
    public Index {
      productsByFamily = freeze(productsByFamily);
      outputNamesByProduct = freeze(outputNamesByProduct);
    }

    private static @NotNull @Unmodifiable Map<String, Set<String>> freeze(
        @NotNull Map<String, Set<String>> lookup) {
      Map<String, Set<String>> frozen = new HashMap<>(lookup.size());
      lookup.forEach((key, entries) -> frozen.put(key, Set.copyOf(entries)));
      return Map.copyOf(frozen);
    }
  }
}
