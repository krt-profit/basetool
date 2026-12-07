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

import static de.greluc.krt.profit.basetool.tls.HealthProbe.HEALTHY;
import static de.greluc.krt.profit.basetool.tls.HealthProbe.UNHEALTHY;
import static org.assertj.core.api.Assertions.assertThat;

import de.greluc.krt.profit.basetool.testsupport.tls.MutualTlsServer;
import de.greluc.krt.profit.basetool.testsupport.tls.TestTlsMaterial;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.nio.file.Path;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

/** Proves the container healthcheck against a port that requires a listed client certificate. */
class HealthProbeTest {

  private static final String PASSWORD = TestTlsMaterial.PASSWORD;

  private static MutualTlsServer server;

  @BeforeAll
  static void startServer() {
    server = MutualTlsServer.requiringClients(AdmitsFrontend.class);
  }

  @AfterAll
  static void stopServer() {
    server.close();
  }

  @Test
  void reportsAReadyServerHealthy() {
    assertThat(HealthProbe.probe(ready(), keystore("frontend"), PASSWORD)).isEqualTo(HEALTHY);
    assertThat(HealthProbe.probe(ready(), "file:" + keystore("frontend"), PASSWORD))
        .isEqualTo(HEALTHY);
  }

  @Test
  void reportsANonOkAnswerUnhealthy() {
    assertThat(
            HealthProbe.probe(
                server.uri(MutualTlsServer.DOWN).toString(), keystore("frontend"), PASSWORD))
        .isEqualTo(UNHEALTHY);
  }

  @Test
  void reportsARefusedHandshakeUnhealthy() {
    assertThat(HealthProbe.probe(ready(), keystore("edge"), PASSWORD)).isEqualTo(UNHEALTHY);
    assertThat(HealthProbe.probe(ready(), TestTlsMaterial.truststore().toString(), PASSWORD))
        .isEqualTo(UNHEALTHY);
  }

  @Test
  void reportsAClosedPortUnhealthy() throws Exception {
    int closedPort;
    try (ServerSocket socket = new ServerSocket(0, 1, InetAddress.getLoopbackAddress())) {
      closedPort = socket.getLocalPort();
    }

    assertThat(
            HealthProbe.probe(
                "https://localhost:" + closedPort + MutualTlsServer.READY,
                keystore("frontend"),
                PASSWORD))
        .isEqualTo(UNHEALTHY);
  }

  @Test
  void reportsABadInvocationUnhealthy() {
    String keystore = keystore("frontend");

    assertThat(HealthProbe.probe(null, keystore, PASSWORD)).isEqualTo(UNHEALTHY);
    assertThat(HealthProbe.probe(ready(), null, PASSWORD)).isEqualTo(UNHEALTHY);
    assertThat(HealthProbe.probe(ready(), keystore, null)).isEqualTo(UNHEALTHY);
    assertThat(HealthProbe.probe(ready().replace("https:", "http:"), keystore, PASSWORD))
        .isEqualTo(UNHEALTHY);
    assertThat(HealthProbe.probe("https://local host/", keystore, PASSWORD)).isEqualTo(UNHEALTHY);
  }

  @Test
  void reportsAnUnreadableKeystoreUnhealthy() {
    assertThat(HealthProbe.probe(ready(), keystore("frontend"), "wrong")).isEqualTo(UNHEALTHY);
    assertThat(HealthProbe.probe(ready(), keystore("absent"), PASSWORD)).isEqualTo(UNHEALTHY);
  }

  @Test
  void resolvesAPathOrAFileUrl() {
    assertThat(HealthProbe.keystorePath("file:/run/secrets/keystore.p12"))
        .isEqualTo(Path.of("/run/secrets/keystore.p12"));
    assertThat(HealthProbe.keystorePath("/run/secrets/keystore.p12"))
        .isEqualTo(Path.of("/run/secrets/keystore.p12"));
    assertThat(HealthProbe.keystorePath("keystore.p12")).isEqualTo(Path.of("keystore.p12"));
  }

  @ParameterizedTest
  @NullAndEmptySource
  @ValueSource(strings = {" ", "classpath:keystore.p12", "https://host/keystore.p12"})
  void resolvesNoOtherLocation(String location) {
    assertThat(HealthProbe.keystorePath(location)).isNull();
  }

  private static String ready() {
    return server.uri(MutualTlsServer.READY).toString();
  }

  private static String keystore(String service) {
    return TestTlsMaterial.keystore(service).toString();
  }
}
