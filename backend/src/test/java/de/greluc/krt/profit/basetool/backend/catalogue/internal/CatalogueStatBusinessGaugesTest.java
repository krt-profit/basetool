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

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import de.greluc.krt.profit.basetool.backend.catalogue.api.CatalogueMetricNames;
import de.greluc.krt.profit.basetool.backend.catalogue.api.GameItemStatRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.api.GameItemStatSource;
import de.greluc.krt.profit.basetool.backend.catalogue.api.GameItemWeaponModeRepository;
import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import java.util.Map;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Test;

/**
 * {@code basetool_catalogue_items_with_stats} carries {@code source} with exactly {@code P4K} and
 * {@code SCWIKI}, and {@code basetool_catalogue_weapons_with_fire_modes} counts the weapons with
 * stored fire modes, {@code basetool_catalogue_items_with_facts} the items with stored item facts
 * and {@code basetool_catalogue_items_with_ports} the items with stored ports (REQ-OBS-023); {@code
 * basetool_catalogue_weapons_several_fire_modes} counts the guns with more than one fire mode
 * (REQ-OBS-030).
 */
class CatalogueStatBusinessGaugesTest {

  @Test
  void eachSourceHasItsSeries_atZeroBeforeAndAtItsCountAfterASample() {
    GameItemStatRepository repository = mock(GameItemStatRepository.class);
    when(repository.countItemsWithStatsBySource(GameItemStatSource.P4K)).thenReturn(1537L);
    when(repository.countItemsWithStatsBySource(GameItemStatSource.SCWIKI)).thenReturn(80L);
    SimpleMeterRegistry registry = new SimpleMeterRegistry();
    CatalogueStatBusinessGauges gauges =
        new CatalogueStatBusinessGauges(
            repository,
            mock(GameItemWeaponModeRepository.class),
            mock(GameItemFactValueRepository.class),
            mock(GameItemPortRepository.class));

    gauges.register(registry);
    assertThat(values(registry)).isEqualTo(Map.of("P4K", 0.0, "SCWIKI", 0.0));

    gauges.sample();
    assertThat(values(registry)).isEqualTo(Map.of("P4K", 1537.0, "SCWIKI", 80.0));
  }

  @Test
  void weaponsWithFireModes_isZeroBeforeAndTheCountAfterASample() {
    GameItemWeaponModeRepository modes = mock(GameItemWeaponModeRepository.class);
    when(modes.countWeapons()).thenReturn(612L);
    SimpleMeterRegistry registry = new SimpleMeterRegistry();
    CatalogueStatBusinessGauges gauges =
        new CatalogueStatBusinessGauges(
            mock(GameItemStatRepository.class),
            modes,
            mock(GameItemFactValueRepository.class),
            mock(GameItemPortRepository.class));

    gauges.register(registry);
    assertThat(weapons(registry)).isZero();

    gauges.sample();
    assertThat(weapons(registry)).isEqualTo(612.0);
  }

  @Test
  void weaponsWithSeveralFireModes_isZeroBeforeAndTheCountOfGunsAfterASample() {
    GameItemWeaponModeRepository modes = mock(GameItemWeaponModeRepository.class);
    when(modes.countWeaponsWithSeveralFireModes("WeaponGun")).thenReturn(3L);
    SimpleMeterRegistry registry = new SimpleMeterRegistry();
    CatalogueStatBusinessGauges gauges =
        new CatalogueStatBusinessGauges(
            mock(GameItemStatRepository.class),
            modes,
            mock(GameItemFactValueRepository.class),
            mock(GameItemPortRepository.class));

    gauges.register(registry);
    assertThat(weaponsWithSeveralFireModes(registry)).isZero();

    gauges.sample();
    assertThat(weaponsWithSeveralFireModes(registry)).isEqualTo(3.0);
  }

  @Test
  void projectileModes_carryOneSeriesPerFlightDistanceState() {
    GameItemWeaponModeRepository modes = mock(GameItemWeaponModeRepository.class);
    when(modes.countProjectileModesWithFlightDistance()).thenReturn(940L);
    when(modes.countProjectileModesWithoutFlightDistance()).thenReturn(12L);
    SimpleMeterRegistry registry = new SimpleMeterRegistry();
    CatalogueStatBusinessGauges gauges =
        new CatalogueStatBusinessGauges(
            mock(GameItemStatRepository.class),
            modes,
            mock(GameItemFactValueRepository.class),
            mock(GameItemPortRepository.class));

    gauges.register(registry);
    assertThat(projectileModes(registry)).isEqualTo(Map.of("stated", 0.0, "unstated", 0.0));

    gauges.sample();
    assertThat(projectileModes(registry)).isEqualTo(Map.of("stated", 940.0, "unstated", 12.0));
  }

  @Test
  void itemsWithFacts_isZeroBeforeAndTheCountAfterASample() {
    GameItemFactValueRepository facts = mock(GameItemFactValueRepository.class);
    when(facts.countItemsWithFacts()).thenReturn(321L);
    SimpleMeterRegistry registry = new SimpleMeterRegistry();
    CatalogueStatBusinessGauges gauges =
        new CatalogueStatBusinessGauges(
            mock(GameItemStatRepository.class),
            mock(GameItemWeaponModeRepository.class),
            facts,
            mock(GameItemPortRepository.class));

    gauges.register(registry);
    assertThat(itemsWithFacts(registry)).isZero();

    gauges.sample();
    assertThat(itemsWithFacts(registry)).isEqualTo(321.0);
  }

  @Test
  void itemsWithPorts_isZeroBeforeAndTheCountAfterASample() {
    GameItemPortRepository ports = mock(GameItemPortRepository.class);
    when(ports.countItemsWithPorts()).thenReturn(1204L);
    SimpleMeterRegistry registry = new SimpleMeterRegistry();
    CatalogueStatBusinessGauges gauges =
        new CatalogueStatBusinessGauges(
            mock(GameItemStatRepository.class),
            mock(GameItemWeaponModeRepository.class),
            mock(GameItemFactValueRepository.class),
            ports);

    gauges.register(registry);
    assertThat(itemsWithPorts(registry)).isZero();

    gauges.sample();
    assertThat(itemsWithPorts(registry)).isEqualTo(1204.0);
  }

  private static double itemsWithPorts(SimpleMeterRegistry registry) {
    return registry.get(CatalogueMetricNames.CATALOGUE_ITEMS_WITH_PORTS).gauge().value();
  }

  private static double itemsWithFacts(SimpleMeterRegistry registry) {
    return registry.get(CatalogueMetricNames.CATALOGUE_ITEMS_WITH_FACTS).gauge().value();
  }

  private static Map<String, Double> projectileModes(SimpleMeterRegistry registry) {
    return registry.find(CatalogueMetricNames.CATALOGUE_WEAPON_PROJECTILE_MODES).gauges().stream()
        .collect(
            Collectors.toMap(
                gauge -> gauge.getId().getTag(CatalogueMetricNames.TAG_FLIGHT_DISTANCE),
                Gauge::value));
  }

  private static double weaponsWithSeveralFireModes(SimpleMeterRegistry registry) {
    return registry.get(CatalogueMetricNames.CATALOGUE_WEAPONS_SEVERAL_FIRE_MODES).gauge().value();
  }

  private static double weapons(SimpleMeterRegistry registry) {
    return registry.get(CatalogueMetricNames.CATALOGUE_WEAPONS_WITH_FIRE_MODES).gauge().value();
  }

  private static Map<String, Double> values(SimpleMeterRegistry registry) {
    return registry.find(CatalogueMetricNames.CATALOGUE_ITEMS_WITH_STATS).gauges().stream()
        .collect(
            Collectors.toMap(
                gauge -> gauge.getId().getTag(CatalogueMetricNames.TAG_SOURCE), Gauge::value));
  }
}
