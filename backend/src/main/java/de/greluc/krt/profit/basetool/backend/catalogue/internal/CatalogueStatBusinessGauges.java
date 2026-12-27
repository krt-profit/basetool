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

import de.greluc.krt.profit.basetool.backend.catalogue.api.CatalogueMetricNames;
import de.greluc.krt.profit.basetool.backend.catalogue.api.GameItemStatRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.api.GameItemStatSource;
import de.greluc.krt.profit.basetool.backend.catalogue.api.GameItemWeaponModeRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.api.LoadoutSlotKind;
import de.greluc.krt.profit.basetool.backend.platform.api.BusinessGaugeSource;
import de.greluc.krt.profit.basetool.backend.platform.api.BusinessGauges;
import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.MeterRegistry;
import java.util.EnumMap;
import java.util.Map;
import java.util.concurrent.atomic.AtomicLong;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.springframework.stereotype.Component;

/**
 * The gauges {@code basetool_catalogue_items_with_stats{source}}, the game items with a stored
 * blueprint stat base value per {@link GameItemStatSource} (REQ-OBS-023, ADR-0342), and {@code
 * basetool_catalogue_weapons_with_fire_modes}, the game items with a stored fire mode that states a
 * projectile's or a beam's value (ADR-0449), {@code basetool_catalogue_weapons_several_fire_modes},
 * the ship guns with more than one fire mode (REQ-OBS-030), and {@code
 * basetool_catalogue_weapon_projectile_modes{flight_distance}}, the fire-mode entries stating a
 * projectile's damage by whether they state its flight distance, and {@code
 * basetool_catalogue_items_with_facts}, the game items with a stored item fact (REQ-P4K-111), and
 * {@code basetool_catalogue_items_with_ports}, the game items with a stored port (REQ-P4K-112).
 */
@Component
@RequiredArgsConstructor
public class CatalogueStatBusinessGauges implements BusinessGaugeSource {

  private final GameItemStatRepository gameItemStatRepository;

  private final GameItemWeaponModeRepository gameItemWeaponModeRepository;

  private final GameItemFactValueRepository gameItemFactValueRepository;

  private final GameItemPortRepository gameItemPortRepository;

  private final Map<GameItemStatSource, AtomicLong> itemsWithStats =
      new EnumMap<>(GameItemStatSource.class);

  private final AtomicLong weaponsWithFireModes = new AtomicLong();

  private final AtomicLong weaponsWithSeveralFireModes = new AtomicLong();

  private final AtomicLong projectileModesWithFlightDistance = new AtomicLong();

  private final AtomicLong projectileModesWithoutFlightDistance = new AtomicLong();

  private final AtomicLong itemsWithFacts = new AtomicLong();

  private final AtomicLong itemsWithPorts = new AtomicLong();

  @Override
  public void register(@NotNull MeterRegistry registry) {
    for (GameItemStatSource source : GameItemStatSource.values()) {
      AtomicLong holder = itemsWithStats.computeIfAbsent(source, _ -> new AtomicLong());
      Gauge.builder(
              CatalogueMetricNames.CATALOGUE_ITEMS_WITH_STATS, holder, AtomicLong::doubleValue)
          .tag(CatalogueMetricNames.TAG_SOURCE, source.name())
          .register(registry);
    }
    Gauge.builder(
            CatalogueMetricNames.CATALOGUE_WEAPONS_WITH_FIRE_MODES,
            weaponsWithFireModes,
            AtomicLong::doubleValue)
        .register(registry);
    BusinessGauges.countGauge(
        registry,
        CatalogueMetricNames.CATALOGUE_WEAPONS_SEVERAL_FIRE_MODES,
        weaponsWithSeveralFireModes);
    registerProjectileModes(
        registry, CatalogueMetricNames.FLIGHT_DISTANCE_STATED, projectileModesWithFlightDistance);
    registerProjectileModes(
        registry,
        CatalogueMetricNames.FLIGHT_DISTANCE_UNSTATED,
        projectileModesWithoutFlightDistance);
    Gauge.builder(
            CatalogueMetricNames.CATALOGUE_ITEMS_WITH_FACTS,
            itemsWithFacts,
            AtomicLong::doubleValue)
        .register(registry);
    Gauge.builder(
            CatalogueMetricNames.CATALOGUE_ITEMS_WITH_PORTS,
            itemsWithPorts,
            AtomicLong::doubleValue)
        .register(registry);
  }

  /**
   * Registers one series of {@code basetool_catalogue_weapon_projectile_modes}.
   *
   * @param registry the registry
   * @param flightDistance the {@code flight_distance} tag value
   * @param holder the series' value
   */
  private static void registerProjectileModes(
      @NotNull MeterRegistry registry, @NotNull String flightDistance, @NotNull AtomicLong holder) {
    Gauge.builder(
            CatalogueMetricNames.CATALOGUE_WEAPON_PROJECTILE_MODES, holder, AtomicLong::doubleValue)
        .tag(CatalogueMetricNames.TAG_FLIGHT_DISTANCE, flightDistance)
        .register(registry);
  }

  @Override
  public void sample() {
    itemsWithStats.forEach(
        (source, holder) -> holder.set(gameItemStatRepository.countItemsWithStatsBySource(source)));
    weaponsWithFireModes.set(gameItemWeaponModeRepository.countWeapons());
    weaponsWithSeveralFireModes.set(
        gameItemWeaponModeRepository.countWeaponsWithSeveralFireModes(
            LoadoutSlotKind.WEAPON_GUN.getPortType()));
    projectileModesWithFlightDistance.set(
        gameItemWeaponModeRepository.countProjectileModesWithFlightDistance());
    projectileModesWithoutFlightDistance.set(
        gameItemWeaponModeRepository.countProjectileModesWithoutFlightDistance());
    itemsWithFacts.set(gameItemFactValueRepository.countItemsWithFacts());
    itemsWithPorts.set(gameItemPortRepository.countItemsWithPorts());
  }
}
