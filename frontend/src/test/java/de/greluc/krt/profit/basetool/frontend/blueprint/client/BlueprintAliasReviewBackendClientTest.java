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

package de.greluc.krt.profit.basetool.frontend.blueprint.client;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import de.greluc.krt.profit.basetool.frontend.blueprint.model.BlueprintAliasDecision;
import de.greluc.krt.profit.basetool.frontend.blueprint.model.BlueprintAliasDecisionRequest;
import de.greluc.krt.profit.basetool.frontend.kernel.backend.BackendClientHarness;
import de.greluc.krt.profit.basetool.frontend.kernel.backend.BackendServiceException;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** Checks the page, decision and stale-version contracts of the blueprint alias review client. */
class BlueprintAliasReviewBackendClientTest {

  private static final UUID ID = UUID.fromString("5b56d828-b54a-4b6a-9b1d-9500527f31af");
  private static final String BASE = "/api/v1/blueprint-alias-reviews";

  private BackendClientHarness backend;
  private BlueprintAliasReviewBackendClient client;

  @BeforeEach
  void setUp() {
    backend = BackendClientHarness.start();
    client = new BlueprintAliasReviewBackendClient(backend.backendApiClient());
  }

  @AfterEach
  void tearDown() {
    backend.close();
  }

  @Test
  void readsTheProposerAndNumberOfMembersUsingTheMapping() {
    backend.answerJson(
        """
        {"content":[{"id":"%s","version":4,"externalName":"Log name","productKey":"item",
          "productName":"Catalogue item","proposerHandle":"Test Member","memberCount":3}],
          "page":1,"size":25,"totalElements":26,"totalPages":2}
        """
            .formatted(ID));
    var page = client.pending(1, 25);
    assertThat(page).isNotNull();
    assertThat(page.content())
        .singleElement()
        .satisfies(row -> {
          assertThat(row.id()).isEqualTo(ID);
          assertThat(row.proposerHandle()).isEqualTo("Test Member");
          assertThat(row.memberCount()).isEqualTo(3);
        });
    backend.expect("GET", BASE + "?page=1&size=25");
  }

  @Test
  void sendsTheDisplayedVersionAndReplacementKey() {
    backend.answerEmpty();
    client.decide(
        ID, new BlueprintAliasDecisionRequest(4L, BlueprintAliasDecision.RETARGET, "item"));
    backend.expect(
        "POST",
        BASE + "/" + ID + "/decision",
        "{\"version\":4,\"decision\":\"RETARGET\",\"productKey\":\"item\"}");
  }

  @Test
  void propagatesAnAlreadyDecidedVersion() {
    backend.answerProblem(409, "OPTIMISTIC_LOCK");
    assertThatThrownBy(() ->
            client.decide(
                ID, new BlueprintAliasDecisionRequest(4L, BlueprintAliasDecision.APPROVE, null)))
        .isInstanceOfSatisfying(
            BackendServiceException.class,
            error -> assertThat(error.getStatusCode()).isEqualTo(409));
  }
}
