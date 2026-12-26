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

package de.greluc.krt.profit.basetool.frontend.starmap.client;

import static org.assertj.core.api.Assertions.assertThat;

import de.greluc.krt.profit.basetool.frontend.kernel.backend.BackendClientHarness;
import de.greluc.krt.profit.basetool.frontend.starmap.model.StarmapResponse;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** Pins the request {@link StarmapPageBackendClient} sends and what it reads from the answer. */
class StarmapPageBackendClientTest {

  private static final UUID STANTON = UUID.fromString("57a70000-0000-4000-8000-000000000001");

  private BackendClientHarness backend;
  private StarmapPageBackendClient client;

  @BeforeEach
  void setUp() {
    backend = BackendClientHarness.start();
    client = new StarmapPageBackendClient(backend.backendApiClient());
  }

  @AfterEach
  void tearDown() {
    backend.close();
  }

  @Test
  void theStarmapIsOneReadOfEverySystem() {
    backend.answerJson(
        "{\"systems\":[{\"id\":\""
            + STANTON
            + "\",\"name\":\"Stanton\",\"checksum\":\"decade\","
            + "\"counts\":[{\"kind\":\"STATION\",\"count\":1}],\"objects\":[{\"id\":\""
            + STANTON
            + "\",\"name\":\"Port\",\"uexNames\":[],\"kind\":\"STATION\","
            + "\"position\":{\"x\":-12850457093,\"y\":0,\"z\":1},\"drawn\":true,"
            + "\"shownAtFirst\":true,\"equipment\":[\"REFINERY\"],\"terminals\":[],"
            + "\"shops\":[]}]}],\"connections\":[]}");

    StarmapResponse starmap = client.starmap();

    assertThat(starmap).isNotNull();
    assertThat(starmap.systems())
        .singleElement()
        .satisfies(system -> {
          assertThat(system.checksum()).isEqualTo("decade");
          assertThat(system.objects())
              .singleElement()
              .satisfies(object -> {
                assertThat(object.position().x()).isEqualTo(-12850457093L);
                assertThat(object.equipment()).containsExactly("REFINERY");
              });
        });
    backend.expect("GET", "/api/v1/starmap");
  }
}
