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

import de.greluc.krt.profit.basetool.frontend.kernel.backend.BackendClientHarness;
import de.greluc.krt.profit.basetool.frontend.kernel.backend.BackendServiceException;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * Pins the one read {@link ShipTypeLoanerBackendClient} sends for the column „Loaner" of {@code
 * /ship-data} (REQ-ADMIN-001): its path, an empty answer as no pairs, and a failed read.
 */
class ShipTypeLoanerBackendClientTest {

  private BackendClientHarness backend;
  private ShipTypeLoanerBackendClient client;

  @BeforeEach
  void setUp() {
    backend = BackendClientHarness.start();
    client = new ShipTypeLoanerBackendClient(backend.backendApiClient());
  }

  @AfterEach
  void tearDown() {
    backend.close();
  }

  @Test
  void thePairsAreOneReadOfTheirPath_andNoBodyIsNoPair() {
    backend.answerJson("[{}]");
    backend.answerEmpty();

    assertThat(client.pairs()).hasSize(1);
    assertThat(client.pairs()).isEmpty();

    backend.expect("GET", "/api/v1/ship-types/loaner-pairs");
    backend.expect("GET", "/api/v1/ship-types/loaner-pairs");
  }

  @Test
  void aRefusedReadFails() {
    backend.answerProblem(403, "ACCESS_DENIED");

    assertThatThrownBy(() -> client.pairs()).isInstanceOf(BackendServiceException.class);
  }
}
