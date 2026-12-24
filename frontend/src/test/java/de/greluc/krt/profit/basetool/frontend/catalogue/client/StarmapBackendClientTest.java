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

import de.greluc.krt.profit.basetool.frontend.catalogue.model.StarmapLinkRequest;
import de.greluc.krt.profit.basetool.frontend.catalogue.model.StarmapProposalDismissalRequest;
import de.greluc.krt.profit.basetool.frontend.catalogue.model.StarmapSurfaceTypeRequest;
import de.greluc.krt.profit.basetool.frontend.catalogue.model.StarmapVisibilityRequest;
import de.greluc.krt.profit.basetool.frontend.catalogue.model.StoragePlaceCreateRequest;
import de.greluc.krt.profit.basetool.frontend.kernel.backend.BackendClientHarness;
import java.nio.charset.StandardCharsets;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * Pins the requests {@link StarmapBackendClient} sends: the object list with only the filters
 * given, the place list with its link filter, the two compare-and-set writes, the storage place
 * create, and the storage-place proposals with their dismissal (REQ-P4K-034…038, REQ-P4K-086).
 */
class StarmapBackendClientTest {

  private static final String BASE = "/api/v1/catalog/admin/starmap";

  private static final String EMPTY_PAGE =
      "{\"content\":[],\"page\":0,\"size\":25,\"totalElements\":0,\"totalPages\":0}";

  private static final UUID OBJECT = UUID.fromString("00000000-0000-4000-8000-0000000000b1");

  private static final UUID ROW = UUID.fromString("00000000-0000-4000-8000-0000000000b2");

  private static final UUID GUID = UUID.fromString("00000000-0000-4000-8000-0000000000b3");

  private static final UUID PLACE_GUID = UUID.fromString("00000000-0000-4000-8000-0000000000b4");

  private BackendClientHarness backend;
  private StarmapBackendClient client;

  @BeforeEach
  void setUp() {
    backend = BackendClientHarness.start();
    client = new StarmapBackendClient(backend.backendApiClient());
  }

  @AfterEach
  void tearDown() {
    backend.close();
  }

  @Test
  void theObjectList_sendsOnlyTheFiltersGiven() {
    backend.answerJson(EMPTY_PAGE);
    backend.answerJson(EMPTY_PAGE);

    client.objects(null, null, null, 0, 25);
    client.objects("Stanton", "Moon", "Daymar & co", 2, 25);

    backend.expect("GET", BASE + "/objects?page=0&size=25");
    backend.expect(
        "GET",
        BASE + "/objects?page=2&size=25&starSystem=Stanton&type=Moon&query=Daymar%20%26%20co");
  }

  @Test
  void thePlaceList_carriesTheKindTheLinkFilterAndTheOptionalSearch() {
    backend.answerJson(EMPTY_PAGE);
    backend.answerJson(EMPTY_PAGE);

    client.places("CITY", null, false, 0, 25);
    client.places("SPACE_STATION", "Port", true, 1, 25);

    backend.expect("GET", BASE + "/places/CITY?page=0&size=25&unlinkedOnly=false");
    backend.expect(
        "GET", BASE + "/places/SPACE_STATION?page=1&size=25&unlinkedOnly=true&query=Port");
  }

  @Test
  void theVisibilityOverride_putsTheOverrideAndTheVersion() {
    backend.answerJson("{}");

    client.overrideVisibility(OBJECT, new StarmapVisibilityRequest("HIDDEN", 3L));

    String body =
        backend
            .expect("PUT", BASE + "/objects/" + OBJECT + "/visibility")
            .getBody()
            .readString(StandardCharsets.UTF_8);
    assertThat(body).contains("\"override\":\"HIDDEN\"").contains("\"version\":3");
  }

  @Test
  void theSurfaceType_putsTheTypeAndTheVersion() {
    backend.answerJson("{}");

    client.changeSurfaceType(OBJECT, new StarmapSurfaceTypeRequest("ICE", 3L));

    String body =
        backend
            .expect("PUT", BASE + "/objects/" + OBJECT + "/surface-type")
            .getBody()
            .readString(StandardCharsets.UTF_8);
    assertThat(body).contains("\"surfaceType\":\"ICE\"").contains("\"version\":3");
  }

  @Test
  void aLinkChange_putsTheActionAndTheLinkTheAdminSaw() {
    backend.answerJson("{}");

    client.changeLink(
        "CITY",
        ROW,
        new StarmapLinkRequest("SET", OBJECT, GUID, null, false, ROW, PLACE_GUID, "MOVE", null));

    String body =
        backend
            .expect("PUT", BASE + "/places/CITY/" + ROW + "/link")
            .getBody()
            .readString(StandardCharsets.UTF_8);
    assertThat(body)
        .contains("\"action\":\"SET\"")
        .contains("\"starmapObjectId\":\"" + OBJECT + "\"")
        .contains("\"expectedManual\":false")
        .contains("\"starmapObjectGuid\":\"" + GUID + "\"")
        .contains("\"expectedStoragePlaceId\":\"" + ROW + "\"")
        .contains("\"expectedStoragePlaceGuid\":\"" + PLACE_GUID + "\"")
        .contains("\"storagePlaceChange\":\"MOVE\"");
  }

  @Test
  void theProposalList_readsItsPage() {
    backend.answerJson(EMPTY_PAGE);

    client.storageProposals(1, 25);

    backend.expect("GET", BASE + "/storage-proposals?page=1&size=25");
  }

  @Test
  void theWaitingList_readsItsPage() {
    backend.answerJson(EMPTY_PAGE);

    client.waitingPlaces(1, 25);

    backend.expect("GET", BASE + "/waiting-places?page=1&size=25");
  }

  @Test
  void aDismissal_isPostedOnItsObject_withTheGuidTheAdminSaw() {
    backend.answerEmpty();

    client.dismissStorageProposal(OBJECT, new StarmapProposalDismissalRequest(GUID));

    assertThat(
            backend
                .expect("POST", BASE + "/storage-proposals/" + OBJECT + "/dismissal")
                .getBody()
                .readString(StandardCharsets.UTF_8))
        .isEqualTo("{\"starmapObjectGuid\":\"" + GUID + "\"}");
  }

  @Test
  void aStoragePlace_isPostedOnTheObjectTheAdminSaw() {
    backend.answerJson("{}");

    client.createStoragePlace(
        new StoragePlaceCreateRequest("Lager Lorville", null, false, true, OBJECT, GUID));

    String body =
        backend.expect("POST", "/api/v1/locations").getBody().readString(StandardCharsets.UTF_8);
    assertThat(body)
        .contains("\"name\":\"Lager Lorville\"")
        .contains("\"homeLocation\":true")
        .contains("\"starmapObjectId\":\"" + OBJECT + "\"")
        .contains("\"starmapObjectGuid\":\"" + GUID + "\"");
  }
}
