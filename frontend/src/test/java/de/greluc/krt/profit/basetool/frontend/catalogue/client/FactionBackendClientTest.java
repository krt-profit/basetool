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

import de.greluc.krt.profit.basetool.frontend.kernel.backend.BackendClientHarness;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** Pins the requests of {@link FactionBackendClient}: an absent filter is left out. */
class FactionBackendClientTest {

  private static final String BASE = "/api/v1/catalog/admin/factions";

  private static final String EMPTY_PAGE =
      "{\"content\":[],\"page\":0,\"size\":25,\"totalElements\":0,\"totalPages\":0}";

  private BackendClientHarness backend;
  private FactionBackendClient client;

  @BeforeEach
  void setUp() {
    backend = BackendClientHarness.start();
    client = new FactionBackendClient(backend.backendApiClient());
  }

  @AfterEach
  void tearDown() {
    backend.close();
  }

  @Test
  void theFactionList_sendsOnlyTheFiltersGiven() {
    backend.answerJson(EMPTY_PAGE);
    backend.answerJson(EMPTY_PAGE);

    client.factions(null, false, 0, 25);
    client.factions("Xi'an & Co", true, 2, 25);

    backend.expect("GET", BASE + "?page=0&size=25&unlinkedOnly=false");
    backend.expect("GET", BASE + "?page=2&size=25&unlinkedOnly=true&query=Xi%27an%20%26%20Co");
  }

  @Test
  void theUexFactionSearch_encodesTheFragment() {
    backend.answerJson("[]");

    client.uexFactions("Bounty & Hunters");

    backend.expect("GET", BASE + "/uex-factions?query=Bounty%20%26%20Hunters");
  }
}
