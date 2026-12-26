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

import de.greluc.krt.profit.basetool.backend.catalogue.api.MapEquipment;
import de.greluc.krt.profit.basetool.backend.catalogue.api.MapObjectFacts;
import de.greluc.krt.profit.basetool.backend.catalogue.api.MapPlaceDetails;
import de.greluc.krt.profit.basetool.backend.catalogue.api.MapPlaceReader;
import de.greluc.krt.profit.basetool.backend.catalogue.api.MapRefineryYield;
import de.greluc.krt.profit.basetool.backend.catalogue.api.MapTerminalFacts;
import de.greluc.krt.profit.basetool.backend.catalogue.api.Material;
import de.greluc.krt.profit.basetool.backend.catalogue.api.RefineryYield;
import de.greluc.krt.profit.basetool.backend.catalogue.api.RefineryYieldRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.MapPlaceRepository.PlaceStatementRow;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Function;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Reads the details of one starmap object from the stored catalogue. */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
class StoredMapPlaces implements MapPlaceReader {

  /** The best bonus first, then by name. */
  private static final Comparator<MapRefineryYield> BEST_FIRST =
      Comparator.comparingInt(MapRefineryYield::percent)
          .reversed()
          .thenComparing(MapRefineryYield::name);

  private final StoredMapCatalogue catalogue;
  private final StarmapObjectRepository objects;
  private final MapPlaceRepository places;
  private final RefineryYieldRepository yields;

  @NotNull
  @Override
  public Optional<MapObjectFacts> facts(@NotNull UUID objectId) {
    return catalogue.find(objectId);
  }

  @NotNull
  @Override
  public Optional<MapPlaceDetails> details(@NotNull UUID objectId) {
    return catalogue
        .find(objectId)
        .flatMap(facts -> objects.findById(objectId).map(object -> detailsOf(facts, object)));
  }

  @NotNull
  private MapPlaceDetails detailsOf(@NotNull MapObjectFacts facts, @NotNull StarmapObject object) {
    List<PlaceStatementRow> stated = places.findStatements(facts.id());
    String jurisdiction = object.getJurisdictionName();
    return new MapPlaceDetails(
        facts,
        firstOf(stated, PlaceStatementRow::getArmistice),
        firstOf(stated, PlaceStatementRow::getMonitored),
        firstOf(stated, PlaceStatementRow::getFaction),
        jurisdiction == null ? firstOf(stated, PlaceStatementRow::getJurisdiction) : jurisdiction,
        jurisdiction == null ? null : object.getJurisdictionNameDe(),
        object.getDescription(),
        object.getDescriptionDe(),
        MapPlaceEquipment.withoutEquipment(StoredMapCatalogue.amenitiesOf(object)),
        yieldsAt(facts));
  }

  /**
   * Finds the first statement that is made.
   *
   * @param stated what UEX states about each linked place
   * @param fact the fact
   * @return the first place's statement that has one, or {@code null}
   */
  @Nullable
  private static <T> T firstOf(
      @NotNull List<PlaceStatementRow> stated, @NotNull Function<PlaceStatementRow, T> fact) {
    return stated.stream().map(fact).filter(Objects::nonNull).findFirst().orElse(null);
  }

  @NotNull
  private List<MapRefineryYield> yieldsAt(@NotNull MapObjectFacts facts) {
    if (facts.equipment().stream().noneMatch(part -> part.equipment() == MapEquipment.REFINERY)) {
      return List.of();
    }
    List<UUID> terminals = facts.terminals().stream().map(MapTerminalFacts::id).toList();
    Map<UUID, MapRefineryYield> byMaterial = new LinkedHashMap<>();
    if (!terminals.isEmpty()) {
      yields
          .findAllAtTerminals(terminals)
          .forEach(row -> byMaterial.putIfAbsent(row.getMaterial().getId(), yieldOf(row)));
    }
    return byMaterial.values().stream().sorted(BEST_FIRST).toList();
  }

  @NotNull
  private static MapRefineryYield yieldOf(@NotNull RefineryYield row) {
    Material material = row.getMaterial();
    return new MapRefineryYield(
        material.getId(),
        material.getName(),
        material.getNameDe(),
        row.getYieldBonus(),
        row.getYieldBonusWeek(),
        row.getYieldBonusMonth());
  }
}
