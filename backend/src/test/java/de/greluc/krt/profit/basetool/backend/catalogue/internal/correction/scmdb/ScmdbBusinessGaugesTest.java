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

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import de.greluc.krt.profit.basetool.backend.catalogue.api.CatalogueMetricNames;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import java.time.Instant;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * The scmdb gauges carry the state row's last success, mismatch start and entries per section and
 * the number of disabled addresses, 0 without a state row (REQ-OBS-022, REQ-P4K-097).
 */
class ScmdbBusinessGaugesTest {

  private static final Instant LAST_SUCCESS = Instant.parse("2026-12-03T10:00:00Z");
  private static final Instant MISMATCH_SINCE = Instant.parse("2026-12-02T08:30:00Z");

  private final ScmdbStateRepository stateRepository = mock(ScmdbStateRepository.class);
  private final ScmdbDisableRepository disableRepository = mock(ScmdbDisableRepository.class);
  private final SimpleMeterRegistry registry = new SimpleMeterRegistry();
  private final ScmdbBusinessGauges gauges =
      new ScmdbBusinessGauges(stateRepository, disableRepository);

  @BeforeEach
  void setUp() {
    gauges.register(registry);
  }

  @Test
  void everyGauge_isRegisteredAtZero_withOneEntryGaugePerSectionInLowerCase() {
    assertThat(value(CatalogueMetricNames.P4K_SCMDB_LAST_SUCCESS)).isZero();
    assertThat(value(CatalogueMetricNames.P4K_SCMDB_MISMATCH_SINCE)).isZero();
    assertThat(value(CatalogueMetricNames.P4K_SCMDB_DISABLED)).isZero();
    assertThat(registry.find(CatalogueMetricNames.P4K_SCMDB_ENTRIES).gauges())
        .extracting(gauge -> gauge.getId().getTag(CatalogueMetricNames.TAG_SECTION))
        .containsExactlyInAnyOrder("blueprint_record", "blueprint_pool", "entity", "contract");
  }

  @Test
  void aSample_carriesTheStateRowsValues() {
    when(stateRepository.findByChannel(ScmdbState.LIVE)).thenReturn(Optional.of(appliedState()));
    when(disableRepository.count()).thenReturn(4L);

    gauges.sample();

    assertThat(value(CatalogueMetricNames.P4K_SCMDB_LAST_SUCCESS))
        .isEqualTo((double) LAST_SUCCESS.getEpochSecond());
    assertThat(value(CatalogueMetricNames.P4K_SCMDB_MISMATCH_SINCE))
        .isEqualTo((double) MISMATCH_SINCE.getEpochSecond());
    assertThat(value(CatalogueMetricNames.P4K_SCMDB_DISABLED)).isEqualTo(4.0);
    assertThat(entries("blueprint_record")).isEqualTo(2.0);
    assertThat(entries("blueprint_pool")).isEqualTo(1.0);
    assertThat(entries("entity")).isEqualTo(3.0);
    assertThat(entries("contract")).isEqualTo(1.0);
  }

  @Test
  void aSampleWithoutAStateRow_carriesZero_butStillCountsTheDisabledAddresses() {
    when(stateRepository.findByChannel(ScmdbState.LIVE))
        .thenReturn(Optional.of(appliedState()))
        .thenReturn(Optional.empty());
    when(disableRepository.count()).thenReturn(4L, 1L);
    gauges.sample();

    gauges.sample();

    assertThat(value(CatalogueMetricNames.P4K_SCMDB_LAST_SUCCESS)).isZero();
    assertThat(value(CatalogueMetricNames.P4K_SCMDB_MISMATCH_SINCE)).isZero();
    assertThat(value(CatalogueMetricNames.P4K_SCMDB_DISABLED)).isEqualTo(1.0);
    for (ScmdbSection section : ScmdbSection.values()) {
      assertThat(entries(section.tag())).as(section.name()).isZero();
    }
  }

  @Test
  void aStateRowWithoutSuccessOrMismatch_carriesZeroForBoth() {
    when(stateRepository.findByChannel(ScmdbState.LIVE)).thenReturn(Optional.of(new ScmdbState()));

    gauges.sample();

    assertThat(value(CatalogueMetricNames.P4K_SCMDB_LAST_SUCCESS)).isZero();
    assertThat(value(CatalogueMetricNames.P4K_SCMDB_MISMATCH_SINCE)).isZero();
  }

  /**
   * Builds a state row with the fixture set applied, a last success and a mismatch start.
   *
   * @return the state row
   */
  private static ScmdbState appliedState() {
    ScmdbState state = new ScmdbState();
    state.apply(
        ScmdbTestSets.set(ScmdbTestSets.LIVE_TEXT, ScmdbTestSets.ISSUES_JSON), MISMATCH_SINCE);
    state.setLastSuccessAt(LAST_SUCCESS);
    state.setMismatchSince(MISMATCH_SINCE);
    return state;
  }

  /**
   * Reads an untagged gauge.
   *
   * @param name the gauge's name
   * @return its value
   */
  private double value(String name) {
    return registry.get(name).gauge().value();
  }

  /**
   * Reads the entry gauge of a section.
   *
   * @param section the section tag
   * @return its value
   */
  private double entries(String section) {
    return registry
        .get(CatalogueMetricNames.P4K_SCMDB_ENTRIES)
        .tag(CatalogueMetricNames.TAG_SECTION, section)
        .gauge()
        .value();
  }
}
