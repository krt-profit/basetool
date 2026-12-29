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

package de.greluc.krt.profit.basetool.backend.catalogue.internal.correction;

import de.greluc.krt.profit.basetool.backend.catalogue.api.BlueprintCorrectionReader;
import de.greluc.krt.profit.basetool.backend.catalogue.api.CatalogueCorrection;
import de.greluc.krt.profit.basetool.backend.catalogue.api.CatalogueCorrectionMarkerDto;
import de.greluc.krt.profit.basetool.backend.catalogue.api.CatalogueCorrectionMarkersDto;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.correction.CorrectionMarkerRepository.Row;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kKind;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.function.BiConsumer;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.Unmodifiable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Projects the applied corrections of a catalogue page without loading import runs. */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class CatalogueCorrectionMarkerService implements BlueprintCorrectionReader {

  /** The local record a page identifies. */
  public enum RecordKind {

    /** A catalogue item. */
    ITEM,

    /** A commodity. */
    MATERIAL,

    /** A ship type. */
    SHIP
  }

  private final CorrectionMarkerRepository repository;
  private final CatalogueCorrectionReaderService reader;

  /**
   * Reads the current markers for a page of records.
   *
   * @param kind the page's record kind
   * @param ids local ids of the page's records
   * @return the markers keyed by local id
   */
  @NotNull
  public CatalogueCorrectionMarkersDto markers(@NotNull RecordKind kind, @NotNull List<UUID> ids) {
    List<Row> rows =
        switch (kind) {
          case ITEM -> repository.items(ids);
          case MATERIAL -> repository.materials(ids);
          case SHIP -> repository.ships(ids);
        };
    Map<String, List<CatalogueCorrectionMarkerDto>> result = new HashMap<>();
    forEachMarked(rows, (row, markers) -> result.put(row.id().toString(), markers));
    return new CatalogueCorrectionMarkersDto(Map.copyOf(result));
  }

  @Override
  @NotNull
  @Unmodifiable
  public List<CorrectedRecipe> correctedRecipes(
      @NotNull Set<UUID> outputs, @NotNull Set<String> names) {
    List<CorrectedRecipe> recipes = new ArrayList<>();
    forEachMarked(
        repository.recipes(outputs, names),
        (row, markers) ->
            recipes.add(
                new CorrectedRecipe(
                    row.producedItemGuid(), Objects.requireNonNull(row.outputName()), markers)));
    return List.copyOf(recipes);
  }

  private void forEachMarked(
      @NotNull List<Row> rows,
      @NotNull BiConsumer<Row, List<CatalogueCorrectionMarkerDto>> consumer) {
    Map<UUID, List<CatalogueCorrection>> applied =
        reader.pageCorrections(rows.stream().map(Row::correction).toList());
    Set<UUID> seen = new HashSet<>();
    for (Row row : rows) {
      if (!seen.add(row.id())) {
        continue;
      }
      List<CatalogueCorrection> corrections = applied.get(row.correction().getRecordGuid());
      if (corrections != null) {
        UUID recipeId = row.correction().getKind() == P4kKind.BLUEPRINT ? row.id() : null;
        consumer.accept(
            row, corrections.stream().map(correction -> marker(correction, recipeId)).toList());
      }
    }
  }

  @NotNull
  private static CatalogueCorrectionMarkerDto marker(
      @NotNull CatalogueCorrection correction, @Nullable UUID blueprintId) {
    var raw = correction.raw();
    return new CatalogueCorrectionMarkerDto(
        correction.exportPath(),
        correction.index(),
        raw.isNull() ? "null" : raw.asString(),
        correction.reasonDe(),
        correction.reasonEn(),
        correction.source(),
        blueprintId);
  }
}
