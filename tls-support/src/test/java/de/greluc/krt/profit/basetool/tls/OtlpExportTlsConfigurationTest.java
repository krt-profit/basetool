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

package de.greluc.krt.profit.basetool.tls;

import static org.assertj.core.api.Assertions.assertThat;

import de.greluc.krt.profit.basetool.testsupport.tls.MutualTlsServer;
import de.greluc.krt.profit.basetool.testsupport.tls.TestTlsMaterial;
import de.greluc.krt.profit.basetool.testsupport.tracing.OtlpExportProbe;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.boot.web.server.Ssl;

/**
 * Proves that the OTLP span exporter, given an SSL bundle without options, offers TLS 1.3 alone and
 * presents the bundle's leaf over HTTP/2 (REQ-SEC-093).
 */
class OtlpExportTlsConfigurationTest {

  private static final String SERVICE = "frontend";

  private static final String TLS_1_2 = "TLSv1.2";

  private static final String BUNDLE = "spring.ssl.bundle.jks.otlp.";

  @Test
  void exportsOverTls13AndHttp2WithTheBundleLeaf() {
    try (MutualTlsServer collector = MutualTlsServer.requiringClients(null)) {
      runner(collector)
          .withConfiguration(OtlpExportProbe.INTERNAL_TLS)
          .run(context ->
              assertThat(OtlpExportProbe.exportViolations(context, collector, SERVICE)).isEmpty());
    }
  }

  @Test
  void aCollectorOfferingOnlyTls12ReceivesNoSpan() {
    try (MutualTlsServer collector = tls12Collector()) {
      runner(collector)
          .withConfiguration(OtlpExportProbe.INTERNAL_TLS)
          .run(context -> {
            assertThat(OtlpExportProbe.exportSpan(context)).isFalse();
            assertThat(collector.received()).isEmpty();
          });
    }
  }

  @Test
  void bootsExporterAloneWouldSendTheSpanOverTls12() {
    try (MutualTlsServer collector = tls12Collector()) {
      runner(collector)
          .run(context -> {
            assertThat(OtlpExportProbe.exportSpan(context)).isTrue();
            assertThat(collector.received())
                .extracting(MutualTlsServer.Received::tlsProtocol)
                .containsExactly(TLS_1_2);
          });
    }
  }

  private static MutualTlsServer tls12Collector() {
    return MutualTlsServer.start(Ssl.ClientAuth.NEED, true, null, TLS_1_2);
  }

  /**
   * Builds a context with Boot's OTLP exporter switched on and pointed at the collector through a
   * bundle that holds the service's leaf and the test CA and carries no options.
   *
   * @param collector the collector stand-in
   * @return the runner
   */
  private static ApplicationContextRunner runner(MutualTlsServer collector) {
    return new ApplicationContextRunner()
        .withConfiguration(OtlpExportProbe.BOOT_EXPORT)
        .withPropertyValues(
            "management.opentelemetry.enabled=true",
            "management.tracing.export.otlp.enabled=true",
            "management.opentelemetry.tracing.export.otlp.endpoint="
                + collector.uri(OtlpExportProbe.TRACES_PATH),
            "management.opentelemetry.tracing.export.otlp.ssl.bundle=otlp",
            BUNDLE + "keystore.location=" + TestTlsMaterial.keystore(SERVICE).toUri(),
            BUNDLE + "keystore.password=" + TestTlsMaterial.PASSWORD,
            BUNDLE + "keystore.type=" + TestTlsMaterial.STORE_TYPE,
            BUNDLE + "key.alias=" + TestTlsMaterial.KEY_ALIAS,
            BUNDLE + "truststore.location=" + TestTlsMaterial.truststore().toUri(),
            BUNDLE + "truststore.password=" + TestTlsMaterial.PASSWORD,
            BUNDLE + "truststore.type=" + TestTlsMaterial.STORE_TYPE);
  }
}
