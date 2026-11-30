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
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import de.greluc.krt.profit.basetool.frontend.catalogue.model.LoanerMatrixReadOutcome;
import de.greluc.krt.profit.basetool.frontend.catalogue.model.LoanerPairOverrideRequest;
import de.greluc.krt.profit.basetool.frontend.catalogue.model.LoanerPairSetting;
import de.greluc.krt.profit.basetool.frontend.catalogue.model.LoanerTextChoice;
import de.greluc.krt.profit.basetool.frontend.catalogue.model.LoanerTextConfirmationRequest;
import de.greluc.krt.profit.basetool.frontend.catalogue.model.LoanerTextIgnoreRequest;
import de.greluc.krt.profit.basetool.frontend.catalogue.model.LoanerTextMappingRequest;
import de.greluc.krt.profit.basetool.frontend.kernel.backend.BackendClientHarness;
import de.greluc.krt.profit.basetool.frontend.kernel.backend.BackendServiceException;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * Pins the requests {@link LoanerMatrixBackendClient} sends for the page „Loaner-Matrix"
 * (REQ-HANGAR-025…033, REQ-HANGAR-038…040): each verb, path, query and body, and a refused read.
 */
class LoanerMatrixBackendClientTest {

  private static final String BASE = "/api/v1/catalog/admin/loaner-matrix";
  private static final UUID REVISION = UUID.fromString("7a11e000-0000-4000-8000-000000000001");
  private static final UUID TEXT = UUID.fromString("7a11e000-0000-4000-8000-000000000002");
  private static final UUID KRAKEN = UUID.fromString("7a11e000-0000-4000-8000-000000000003");
  private static final UUID POLARIS = UUID.fromString("7a11e000-0000-4000-8000-000000000004");

  private BackendClientHarness backend;
  private LoanerMatrixBackendClient client;

  @BeforeEach
  void setUp() {
    backend = BackendClientHarness.start();
    client = new LoanerMatrixBackendClient(backend.backendApiClient());
  }

  @AfterEach
  void tearDown() {
    backend.close();
  }

  @Test
  void theTabReadsGoToTheirPaths() {
    backend.answerJson("{}");
    backend.answerJson("{}");
    backend.answerJson("{}");
    backend.answerJson("{}");

    client.overview();
    client.waiting();
    client.pairs();
    client.texts();

    backend.expect("GET", BASE);
    backend.expect("GET", BASE + "/waiting");
    backend.expect("GET", BASE + "/pairs");
    backend.expect("GET", BASE + "/texts");
  }

  @Test
  void readNowPostsWithoutABodyAndAnswersTheTypedOutcome() {
    backend.answerJson(
        "{\"outcome\":\"NEW_REVISION\",\"revisionId\":\"" + REVISION + "\",\"rows\":53}");

    assertThat(client.readNow().outcome()).isEqualTo(LoanerMatrixReadOutcome.NEW_REVISION);

    backend.expect("POST", BASE + "/read");
  }

  @Test
  void aReadRefusedWhileASyncRunsFails() {
    backend.answerProblem(409, "CATALOGUE_SYNC_RUNNING");

    assertThatThrownBy(() -> client.readNow()).isInstanceOf(BackendServiceException.class);
  }

  @Test
  void theRevisionWritesAndTheDryRunCarryTheRevisionInThePath() {
    backend.answerJson("{}");
    backend.answerJson("{}");
    backend.answerJson("{}");

    client.applyRevision(REVISION);
    client.rollbackImpact(REVISION);
    client.rollback(REVISION);

    backend.expect("POST", BASE + "/revisions/" + REVISION + "/apply");
    backend.expect("GET", BASE + "/revisions/" + REVISION + "/impact");
    backend.expect("POST", BASE + "/revisions/" + REVISION + "/rollback");
  }

  @Test
  void aPairOverridePutsThePairItsSettingAndItsCounter() {
    backend.answerJson("{}");

    client.setPairOverride(
        new LoanerPairOverrideRequest(KRAKEN, POLARIS, LoanerPairSetting.DO_NOT_GRANT, 3L));

    backend.expect(
        "PUT",
        BASE + "/pairs",
        "{\"shipTypeId\":\""
            + KRAKEN
            + "\",\"loanerTypeId\":\""
            + POLARIS
            + "\",\"setting\":\"DO_NOT_GRANT\",\"version\":3}");
  }

  @Test
  void theTypeSearchCarriesTheKindAndTheEncodedQuery_andNoBodyIsAnEmptyList() {
    backend.answerJson("[{\"id\":\"" + POLARIS + "\",\"name\":\"Polaris\"}]");
    backend.answerEmpty();

    assertThat(client.shipTypes("LOANER", "Hull D & E")).hasSize(1);
    assertThat(client.shipTypes("SHIP", "")).isEmpty();

    backend.expect("GET", BASE + "/ship-types?kind=LOANER&query=Hull%20D%20%26%20E");
    backend.expect("GET", BASE + "/ship-types?kind=SHIP&query=");
  }

  @Test
  void theTextWritesCarryTheTextTheTypesAndTheCounters() {
    backend.answerJson("{}");
    backend.answerJson("{}");
    backend.answerJson("{}");

    client.mapText(TEXT, new LoanerTextMappingRequest(2L, List.of(POLARIS)));
    client.ignoreText(TEXT, new LoanerTextIgnoreRequest(4L));
    client.confirmTexts(
        new LoanerTextConfirmationRequest(
            List.of(new LoanerTextChoice(TEXT, 1L, List.of(KRAKEN, POLARIS)))));

    backend.expect(
        "PUT",
        BASE + "/texts/" + TEXT + "/mapping",
        "{\"version\":2,\"shipTypeIds\":[\"" + POLARIS + "\"]}");
    backend.expect("POST", BASE + "/texts/" + TEXT + "/ignore", "{\"version\":4}");
    backend.expect(
        "POST",
        BASE + "/texts/confirm",
        "{\"texts\":[{\"id\":\""
            + TEXT
            + "\",\"version\":1,\"shipTypeIds\":[\""
            + KRAKEN
            + "\",\""
            + POLARIS
            + "\"]}]}");
  }
}
