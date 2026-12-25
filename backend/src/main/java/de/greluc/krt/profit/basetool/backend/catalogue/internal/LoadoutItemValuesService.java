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

import de.greluc.krt.profit.basetool.backend.catalogue.api.BlueprintStatProperty;
import de.greluc.krt.profit.basetool.backend.catalogue.api.CargoGridValues;
import de.greluc.krt.profit.basetool.backend.catalogue.api.FlightValues;
import de.greluc.krt.profit.basetool.backend.catalogue.api.GameItem;
import de.greluc.krt.profit.basetool.backend.catalogue.api.GameItemCargoGridRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.api.GameItemFact;
import de.greluc.krt.profit.basetool.backend.catalogue.api.GameItemFlightControllerRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.api.GameItemMissileRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.api.GameItemPilotControlRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.api.GameItemResourceOutputRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.api.GameItemSignatureRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.api.GameItemStat;
import de.greluc.krt.profit.basetool.backend.catalogue.api.GameItemStatRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.api.GameItemUnstatedDrawRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.api.GameItemValueRow;
import de.greluc.krt.profit.basetool.backend.catalogue.api.GameItemWeaponMode;
import de.greluc.krt.profit.basetool.backend.catalogue.api.GameItemWeaponModeRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.api.LoadoutItemValues;
import de.greluc.krt.profit.basetool.backend.catalogue.api.LoadoutItemValuesReader;
import de.greluc.krt.profit.basetool.backend.catalogue.api.MissileValues;
import de.greluc.krt.profit.basetool.backend.catalogue.api.PilotControlValues;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ResourceOutputValues;
import de.greluc.krt.profit.basetool.backend.catalogue.api.SignatureValues;
import de.greluc.krt.profit.basetool.backend.catalogue.api.UnstatedDrawValues;
import de.greluc.krt.profit.basetool.backend.catalogue.api.WeaponFireMode;
import java.util.Collection;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collector;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Reads the values of a loadout's parts with one query per kind of value (REQ-LCALC-003). */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
class LoadoutItemValuesService implements LoadoutItemValuesReader {

  private final GameItemStatRepository stats;
  private final GameItemFactValueRepository facts;
  private final GameItemWeaponModeRepository weaponModes;
  private final GameItemCargoGridRepository cargoGrids;
  private final GameItemMissileRepository missiles;
  private final GameItemResourceOutputRepository outputs;
  private final GameItemSignatureRepository signatures;
  private final GameItemFlightControllerRepository flightControllers;
  private final GameItemUnstatedDrawRepository unstatedDraws;
  private final GameItemPilotControlRepository pilotControls;
  private final LoadoutFactoryPartRepository factoryParts;

  @Override
  public @NotNull Map<UUID, LoadoutItemValues> read(@NotNull Collection<UUID> itemIds) {
    Set<UUID> asked = Set.copyOf(itemIds);
    if (asked.isEmpty()) {
      return Map.of();
    }
    Map<UUID, Map<BlueprintStatProperty, Double>> statsOf =
        perItem(
            stats.findByGameItemIdIn(asked),
            GameItemStat::getGameItem,
            Collectors.toMap(GameItemStat::getProperty, GameItemStat::getBaseValue));
    Map<UUID, Map<GameItemFact, Double>> factsOf =
        perItem(
            facts.findByGameItemIdIn(asked),
            GameItemFactValue::getGameItem,
            Collectors.toMap(GameItemFactValue::getFact, GameItemFactValue::getFactValue));
    Map<UUID, List<WeaponFireMode>> modesOf =
        perItem(
            weaponModes.findByGameItemIdIn(asked).stream()
                .sorted(Comparator.comparingInt(GameItemWeaponMode::getPosition))
                .toList(),
            GameItemWeaponMode::getGameItem,
            Collectors.mapping(WeaponFireMode::of, Collectors.toList()));
    Map<UUID, CargoGridValues> gridOf = values(cargoGrids, asked);
    Map<UUID, MissileValues> missileOf = values(missiles, asked);
    Map<UUID, ResourceOutputValues> outputOf = values(outputs, asked);
    Map<UUID, SignatureValues> signatureOf = values(signatures, asked);
    Map<UUID, FlightValues> flightOf = values(flightControllers, asked);
    Map<UUID, UnstatedDrawValues> unstatedOf = values(unstatedDraws, asked);
    Map<UUID, PilotControlValues> pilotOf = values(pilotControls, asked);
    return asked.stream()
        .collect(
            Collectors.toUnmodifiableMap(
                Function.identity(),
                item ->
                    new LoadoutItemValues(
                        statsOf.getOrDefault(item, Map.of()),
                        factsOf.getOrDefault(item, Map.of()),
                        modesOf.getOrDefault(item, List.of()),
                        gridOf.get(item),
                        missileOf.get(item),
                        outputOf.get(item),
                        signatureOf.get(item),
                        flightOf.get(item),
                        unstatedOf.get(item),
                        pilotOf.get(item))));
  }

  @Override
  public @NotNull Map<UUID, LoadoutItemValues> readFactoryParts(
      @NotNull Collection<UUID> itemGuids) {
    return factoryParts.findAllById(Set.copyOf(itemGuids)).stream()
        .collect(
            Collectors.toUnmodifiableMap(
                LoadoutFactoryPartRow::getItemGuid, LoadoutFactoryPartRow::getPartValues));
  }

  /**
   * Groups rows by their item.
   *
   * @param rows the rows
   * @param item returns a row's item
   * @param values collects the rows of one item
   * @param <R> the row type
   * @param <V> what the rows of one item become
   * @return the collected rows by item
   */
  @NotNull
  private static <R, V> Map<UUID, V> perItem(
      @NotNull Collection<R> rows,
      @NotNull Function<R, GameItem> item,
      @NotNull Collector<R, ?, V> values) {
    return rows.stream().collect(Collectors.groupingBy(row -> item.apply(row).getId(), values));
  }

  /**
   * Reads the rows of a table that holds one row per item.
   *
   * @param table the table
   * @param items the items
   * @param <V> the values a row holds
   * @return the values by item
   */
  @NotNull
  private static <V> Map<UUID, V> values(
      @NotNull JpaRepository<? extends GameItemValueRow<V>, UUID> table, @NotNull Set<UUID> items) {
    return table.findAllById(items).stream()
        .collect(Collectors.toMap(GameItemValueRow::getGameItemId, GameItemValueRow::getValues));
  }
}
