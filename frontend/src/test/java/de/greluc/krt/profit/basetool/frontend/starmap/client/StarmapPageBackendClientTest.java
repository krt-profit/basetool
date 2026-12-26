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
import de.greluc.krt.profit.basetool.frontend.starmap.model.MeasurementRequest;
import de.greluc.krt.profit.basetool.frontend.starmap.model.MeasurementResponse;
import de.greluc.krt.profit.basetool.frontend.starmap.model.MeasuringDrivesDto;
import de.greluc.krt.profit.basetool.frontend.starmap.model.StarmapResponse;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.UUID;
import okhttp3.mockwebserver.RecordedRequest;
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
            + "\"shops\":[]}]}],\"connections\":[],\"maxMeasuringPoints\":4}");

    StarmapResponse starmap = client.starmap();

    assertThat(starmap).isNotNull();
    assertThat(starmap.maxMeasuringPoints()).isEqualTo(4);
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

  @Test
  void aMeasurementSendsItsPointsAndReadsEverySection() {
    UUID lorville = UUID.fromString("57a70000-0000-4000-8000-000000000002");
    backend.answerJson(
        "{\"sections\":[{\"status\":\"KNOWN\",\"metres\":2000,\"straightMetres\":1500,"
            + "\"seconds\":null,\"estimates\":[\"SURFACE_ARC\"],"
            + "\"path\":[{\"starmapObjectId\":\""
            + STANTON
            + "\",\"gateway\":null},{\"starmapObjectId\":null,\"gateway\":\"Pyro\"}],"
            + "\"steps\":[{\"kind\":\"TUNNEL\",\"metres\":0,\"entryGateway\":\"Pyro\","
            + "\"exitGateway\":\"Stanton\"}],\"detour\":null,\"gap\":null,\"closures\":[]}],"
            + "\"metres\":2000,\"seconds\":null,\"distanceEstimated\":true,"
            + "\"timeEstimated\":false,\"drive\":null}");

    MeasurementResponse measured =
        client.measure(new MeasurementRequest(List.of(STANTON, lorville), null, null));

    assertThat(measured).isNotNull();
    assertThat(measured.metres()).isEqualTo(2000);
    assertThat(measured.sections())
        .singleElement()
        .satisfies(section -> {
          assertThat(section.straightMetres()).isEqualTo(1500);
          assertThat(section.estimates()).containsExactly("SURFACE_ARC");
          assertThat(section.path().getFirst().starmapObjectId()).isEqualTo(STANTON);
          assertThat(section.path().getLast().gateway()).isEqualTo("Pyro");
          assertThat(section.steps().getFirst().exitGateway()).isEqualTo("Stanton");
        });
    RecordedRequest request = backend.expect("POST", "/api/v1/starmap/measurements");
    assertThat(request.getBody().readString(StandardCharsets.UTF_8))
        .contains("\"points\":[\"" + STANTON + "\",\"" + lorville + "\"]");
  }

  @Test
  void theDrivesOfAShipTypeAreReadFromItsPath() {
    backend.answerJson(
        "{\"fitKnown\":false,\"drives\":[{\"id\":\""
            + STANTON
            + "\",\"name\":\"Beacon\",\"nameDe\":null,\"size\":1,\"factory\":true}]}");

    MeasuringDrivesDto drives = client.measuringDrives(STANTON);

    assertThat(drives)
        .isEqualTo(
            new MeasuringDrivesDto(
                false,
                List.of(new MeasuringDrivesDto.OfferedDrive(STANTON, "Beacon", null, 1, true))));
    backend.expect("GET", "/api/v1/starmap/measurements/ship-types/" + STANTON + "/drives");
  }
}
