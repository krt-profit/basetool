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

package de.greluc.krt.profit.basetool.frontend.kernel.observability;

import static org.assertj.core.api.Assertions.assertThat;

import io.micrometer.common.KeyValue;
import io.micrometer.observation.Observation;
import org.junit.jupiter.api.Test;

/**
 * Unit tests for the observation scrubbing (REQ-OBS-006/-009): query strings (user search text!)
 * never reach metric tags or span attributes, entity and account ids reach neither the {@code uri}
 * tag nor the {@code http.url} attribute, and non-URL key-values pass through untouched.
 */
class ObservationPrivacyFilterTest {

  private final ObservationPrivacyFilter filter = new ObservationPrivacyFilter();

  @Test
  void shouldCutQueryStringFromUriTagAndHttpUrlAttribute() {
    Observation.Context context = new Observation.Context();
    context.addLowCardinalityKeyValue(KeyValue.of("uri", "/api/v1/users/search?username=hans"));
    context.addHighCardinalityKeyValue(
        KeyValue.of("http.url", "/api/v1/users/search?username=hans"));

    filter.map(context);

    assertThat(context.getLowCardinalityKeyValue("uri").getValue())
        .isEqualTo("/api/v1/users/search");
    assertThat(context.getHighCardinalityKeyValue("http.url").getValue())
        .isEqualTo("/api/v1/users/search");
  }

  @Test
  void shouldCollapseUuidAndNumericSegmentsInUriTagAndHttpUrlAttribute() {
    Observation.Context context = new Observation.Context();
    context.addLowCardinalityKeyValue(
        KeyValue.of("uri", "/api/v1/locations/3f2a8c1e-0d4b-4f6a-9c3e-1b2d3f4a5b6c/items/42"));
    context.addHighCardinalityKeyValue(
        KeyValue.of("http.url", "/api/v1/users/3f2a8c1e-0d4b-4f6a-9c3e-1b2d3f4a5b6c/ships/42"));

    filter.map(context);

    assertThat(context.getLowCardinalityKeyValue("uri").getValue())
        .isEqualTo("/api/v1/locations/{id}/items/{id}");
    assertThat(context.getHighCardinalityKeyValue("http.url").getValue())
        .isEqualTo("/api/v1/users/{id}/ships/{id}");
  }

  @Test
  void shouldLeaveNoShareCodeInTheSpanOfALinkRequest() {
    Observation.Context context = new Observation.Context();
    context.addLowCardinalityKeyValue(KeyValue.of("uri", "/loadouts/code/R1KQ2M9X0D"));
    context.addHighCardinalityKeyValue(KeyValue.of("http.url", "/trade-routes/code/R1KQ2M9X0D"));

    filter.map(context);

    assertThat(context.getLowCardinalityKeyValue("uri").getValue())
        .isEqualTo("/loadouts/code/{code}");
    assertThat(context.getHighCardinalityKeyValue("http.url").getValue())
        .isEqualTo("/trade-routes/code/{code}");
  }

  @Test
  void shouldLeaveTemplatedUriAndOtherKeyValuesUntouched() {
    Observation.Context context = new Observation.Context();
    context.addLowCardinalityKeyValue(KeyValue.of("uri", "/api/v1/locations/{id}"));
    context.addLowCardinalityKeyValue(KeyValue.of("outcome", "SUCCESS"));
    context.addLowCardinalityKeyValue(KeyValue.of("exception", "What?Ever"));

    filter.map(context);

    assertThat(context.getLowCardinalityKeyValue("uri").getValue())
        .isEqualTo("/api/v1/locations/{id}");
    assertThat(context.getLowCardinalityKeyValue("outcome").getValue()).isEqualTo("SUCCESS");
    assertThat(context.getLowCardinalityKeyValue("exception").getValue()).isEqualTo("What?Ever");
  }
}
