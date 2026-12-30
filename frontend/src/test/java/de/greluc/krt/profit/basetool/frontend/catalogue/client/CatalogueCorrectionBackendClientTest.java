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

package de.greluc.krt.profit.basetool.frontend.catalogue.client;

import static org.assertj.core.api.Assertions.assertThat;

import de.greluc.krt.profit.basetool.frontend.catalogue.client.CatalogueCorrectionBackendClient.Kind;
import de.greluc.krt.profit.basetool.frontend.catalogue.model.CatalogueCorrectionMarkerDto;
import de.greluc.krt.profit.basetool.frontend.catalogue.web.CatalogueCorrectionMarkers;
import de.greluc.krt.profit.basetool.frontend.kernel.backend.BackendClientHarness;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import java.util.stream.IntStream;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

/** Exercises the bounded lookups and their section fallback through the backend client. */
class CatalogueCorrectionBackendClientTest {

  private BackendClientHarness backend;
  private CatalogueCorrectionMarkers markers;

  @BeforeEach
  void setUp() {
    backend = BackendClientHarness.start();
    markers =
        new CatalogueCorrectionMarkers(
            new CatalogueCorrectionBackendClient(backend.backendApiClient()));
  }

  @AfterEach
  void tearDown() {
    backend.close();
  }

  @ParameterizedTest
  @EnumSource(Kind.class)
  void aPageReadsEachIdOnceAndKeepsTheListPosition(Kind kind) {
    UUID first = UUID.randomUUID();
    UUID second = UUID.randomUUID();
    backend.answerJson(
        """
        {"byRecord":{"%s":[{"exportPath":"entries","index":0,"raw":"42",
          "reasonEn":"Export discrepancy","source":"SCMDB"}]}}
        """
            .formatted(second));
    var page = markers.records(kind, List.of(first, second, first));
    assertThat(page.available()).isTrue();
    assertThat(page.byRecord()).containsOnlyKeys(second.toString());
    var marker = page.byRecord().get(second.toString()).getFirst();
    assertThat(marker.source()).isEqualTo(CatalogueCorrectionMarkerDto.Source.SCMDB);
    assertThat(marker.reason(Locale.GERMAN)).isEqualTo("Export discrepancy");
    assertThat(marker.field()).isEqualTo("entries[0]");
    assertThat(marker.raw()).isEqualTo("42");
    backend.expect(
        "GET", "/api/v1/catalogue/correction-markers/" + kind + "?ids=" + first + "%2C" + second);
  }

  @Test
  void theOwnedBlueprintLookupUsesTheEntryIdAndReportsReadFailures() {
    UUID id = UUID.randomUUID();
    String path = "/api/v1/personal-blueprints/" + id + "/correction-markers";
    backend.answerJson(
        """
        {"byRecord":{"%s":[{"exportPath":"craftTimeSeconds","raw":"42","source":"SCMDB"}]}}
        """
            .formatted(id));
    var page = markers.ownedBlueprint(id);
    assertThat(page.available()).isTrue();
    assertThat(page.byRecord().get(id.toString()).getFirst().raw()).isEqualTo("42");
    backend.expect("GET", path);

    backend.answerProblem(503, "SERVICE_UNAVAILABLE");
    assertThat(markers.ownedBlueprint(id).available()).isFalse();
    backend.expect("GET", path);
  }

  @Test
  void productNamesStayIntactAndSeparateFromTheAddress() {
    backend.answerJson(
        """
        {"byRecord":{"part, 1":[{"exportPath":"time","raw":"0","reasonDe":"Andere Dauer",
          "reasonEn":"Different time","source":"CURATOR"}]}}
        """);
    var page = markers.products(List.of("part, 1", "part, 1"));
    var marker = page.byRecord().get("part, 1").getFirst();
    assertThat(marker.reason(Locale.GERMANY)).isEqualTo("Andere Dauer");
    assertThat(marker.reason(Locale.UK)).isEqualTo("Different time");
    assertThat(marker.field()).isEqualTo("time");
    backend.expect(
        "POST",
        "/api/v1/blueprints/products/correction-markers",
        "{\"productKeys\":[\"part, 1\"]}");
  }

  @Test
  void aFailedSecondBatchDoesNotLookLikeACompleteResult() {
    backend.answerJson(
        """
        {"byRecord":{"part0":[{"exportPath":"time","raw":"42","source":"SCMDB"}]}}
        """);
    backend.answerProblem(503, "SERVICE_UNAVAILABLE");
    var page = markers.products(IntStream.rangeClosed(0, 100).mapToObj(i -> "part" + i).toList());
    assertThat(page.available()).isFalse();
    assertThat(page.byRecord()).isEmpty();
    backend.expect("POST", "/api/v1/blueprints/products/correction-markers");
    backend.expect(
        "POST",
        "/api/v1/blueprints/products/correction-markers",
        "{\"productKeys\":[\"part100\"]}");
  }

  @Test
  void anEmptyPageHasNoCorrections() {
    var page = markers.records(Kind.SHIP, List.of());
    assertThat(page.available()).isTrue();
    assertThat(page.byRecord()).isEmpty();
  }
}
