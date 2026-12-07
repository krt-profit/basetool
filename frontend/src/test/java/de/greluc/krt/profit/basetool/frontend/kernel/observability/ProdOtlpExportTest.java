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

import de.greluc.krt.profit.basetool.testsupport.tls.MutualTlsServer;
import de.greluc.krt.profit.basetool.testsupport.tracing.OtlpExportProbe;
import java.net.URI;
import org.junit.jupiter.api.Test;

/**
 * Starts the frontend's OTLP span export with its shipped {@code prod} profile and tracing on, and
 * proves the spans reach a collector over mutual TLS 1.3 and HTTP/2 with the frontend's own leaf
 * (REQ-OBS-009, REQ-SEC-093).
 */
class ProdOtlpExportTest {

  private static final String SERVICE = "frontend";

  @Test
  void exportsSpansOverMutualTls13WithItsOwnLeaf() {
    try (MutualTlsServer collector = MutualTlsServer.requiringClients(null)) {
      OtlpExportProbe.productionProfile(SERVICE, collector.uri(OtlpExportProbe.TRACES_PATH))
          .run(context ->
              assertThat(OtlpExportProbe.exportViolations(context, collector, SERVICE)).isEmpty());
    }
  }

  @Test
  void failsToStartWhenTheExportBundleCarriesOptions() {
    OtlpExportProbe.productionProfile(SERVICE, URI.create("https://localhost/v1/traces"))
        .withPropertyValues(OtlpExportProbe.bundleOption())
        .run(context ->
            assertThat(context)
                .getFailure()
                .hasRootCauseMessage("SSL options cannot be specified with OTLP tracing"));
  }
}
