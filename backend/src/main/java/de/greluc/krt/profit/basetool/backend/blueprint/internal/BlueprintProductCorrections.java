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
import de.greluc.krt.profit.basetool.backend.blueprint.internal.BlueprintVariantFamilyCatalog.Index;
import de.greluc.krt.profit.basetool.backend.catalogue.api.BlueprintCorrectionReader;
import de.greluc.krt.profit.basetool.backend.catalogue.api.CatalogueCorrectionMarkerDto;
import de.greluc.krt.profit.basetool.backend.catalogue.api.CatalogueCorrectionMarkersDto;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Groups corrected recipes by overview family or by exact product without reading ownership. */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class BlueprintProductCorrections {

  private static final Index NO_NAMES = new Index(Map.of(), Map.of());

  private final ProductKeys productKeys;
  private final BlueprintCorrectionReader corrections;
  private final BlueprintVariantFamilyCatalog familyCatalog;

  /**
   * Reads the recipes of each overview family, keeping the requested row keys (REQ-INV-012).
   *
   * @param keys the overview's variant family keys or individual product GUIDs
   * @return the markers grouped by row key
   */
  @NotNull
  public CatalogueCorrectionMarkersDto overviewMarkers(@NotNull List<String> keys) {
    Index index = indexFor(keys);
    return read(keys, index.productsByFamily(), index.outputNamesByProduct());
  }

  /**
   * Reads the recipes of the exact products selected in the personal editor.
   *
   * @param keys the product keys of one page
   * @return the markers grouped by product key
   */
  @NotNull
  public CatalogueCorrectionMarkersDto markers(@NotNull List<String> keys) {
    return read(keys, Map.of(), indexFor(keys).outputNamesByProduct());
  }

  private @NotNull Index indexFor(@NotNull List<String> keys) {
    return keys.stream().allMatch(key -> ProductKeys.guidOf(key) != null)
        ? NO_NAMES
        : familyCatalog.familyIndex();
  }

  @NotNull
  private CatalogueCorrectionMarkersDto read(
      @NotNull List<String> keys,
      @NotNull Map<String, Set<String>> families,
      @NotNull Map<String, Set<String>> outputNamesByProduct) {
    Map<String, List<String>> rowsByProduct = new HashMap<>();
    for (String row : Set.copyOf(keys)) {
      for (String product : families.getOrDefault(row, Set.of(row))) {
        rowsByProduct.computeIfAbsent(product, _ -> new ArrayList<>()).add(row);
      }
    }
    Set<UUID> outputs = new HashSet<>();
    Set<String> names = new HashSet<>();
    for (String product : rowsByProduct.keySet()) {
      UUID guid = ProductKeys.guidOf(product);
      if (guid == null) {
        names.addAll(outputNamesByProduct.getOrDefault(product, Set.of()));
      } else {
        outputs.add(guid);
      }
    }
    if (outputs.isEmpty() && names.isEmpty()) {
      return new CatalogueCorrectionMarkersDto(Map.of());
    }
    Map<String, List<CatalogueCorrectionMarkerDto>> grouped = new HashMap<>();
    for (var recipe : corrections.correctedRecipes(outputs, names)) {
      String key = productKeys.of(recipe.producedItemGuid(), recipe.outputName());
      for (String row : rowsByProduct.getOrDefault(key, List.of())) {
        grouped.computeIfAbsent(row, _ -> new ArrayList<>()).addAll(recipe.markers());
      }
    }
    grouped.replaceAll((_, markers) -> List.copyOf(markers));
    return new CatalogueCorrectionMarkersDto(Map.copyOf(grouped));
  }
}
