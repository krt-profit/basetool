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

package de.greluc.krt.profit.basetool.keycloak.spi.health;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.sun.net.httpserver.HttpsConfigurator;
import com.sun.net.httpserver.HttpsParameters;
import com.sun.net.httpserver.HttpsServer;
import de.greluc.krt.profit.basetool.keycloak.spi.TestTlsMaterial;
import de.greluc.krt.profit.basetool.keycloak.spi.http.InternalTls;
import java.io.IOException;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.GeneralSecurityException;
import java.security.KeyStore;
import javax.net.ssl.SSLContext;
import javax.net.ssl.SSLParameters;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * The Keycloak healthcheck probe against a real TLS server that presents the test Keycloak leaf and
 * requires a client certificate from the test CA.
 */
class ManagementHealthProbeTest {

  private static final String READY_PATH = "/health/ready";
  private static final String TRUSTSTORE = TestTlsMaterial.truststore().toString();
  private static final String KEYSTORE = TestTlsMaterial.keycloakKeystore().toString();
  private static final String PASSWORD = TestTlsMaterial.PASSWORD;

  private HttpsServer server;

  @AfterEach
  void stopServer() {
    if (server != null) {
      server.stop(0);
    }
  }

  @Test
  void aReadyServerIsHealthy() throws Exception {
    String url = start(200, InternalTls.PROTOCOL);

    assertEquals(ManagementHealthProbe.HEALTHY, probe(url));
  }

  @Test
  void aServerThatIsNotReadyIsUnhealthy() throws Exception {
    String url = start(503, InternalTls.PROTOCOL);

    assertEquals(ManagementHealthProbe.UNHEALTHY, probe(url));
  }

  @Test
  void aServerOfferingOnlyTls12IsUnhealthy() throws Exception {
    String url = start(200, "TLSv1.2");

    assertEquals(ManagementHealthProbe.UNHEALTHY, probe(url));
  }

  @Test
  void aCertificateOutsideTheTruststoreIsUnhealthy(@TempDir Path dir) throws Exception {
    String url = start(200, InternalTls.PROTOCOL);
    Path empty = dir.resolve("empty.p12");
    KeyStore store = KeyStore.getInstance("PKCS12");
    store.load(null, null);
    try (OutputStream out = Files.newOutputStream(empty)) {
      store.store(out, PASSWORD.toCharArray());
    }

    assertEquals(
        ManagementHealthProbe.UNHEALTHY,
        ManagementHealthProbe.probe(url, stores(empty.toString(), PASSWORD, KEYSTORE, PASSWORD)));
  }

  @Test
  void theServerUnderTestRefusesAClientWithoutACertificate() throws Exception {
    String url = start(200, InternalTls.PROTOCOL);
    InternalTls.Stores trustOnly = stores(TRUSTSTORE, PASSWORD, null, null);

    try (HttpClient client = InternalTls.httpClient(InternalTls.context(trustOnly)).build()) {
      assertThrows(
          IOException.class,
          () ->
              client.send(
                  HttpRequest.newBuilder(URI.create(url)).GET().build(),
                  HttpResponse.BodyHandlers.discarding()));
    }
  }

  @Test
  void aBadInvocationIsUnhealthy() throws Exception {
    String url = start(200, InternalTls.PROTOCOL);
    InternalTls.Stores complete = stores(TRUSTSTORE, PASSWORD, KEYSTORE, PASSWORD);

    assertEquals(ManagementHealthProbe.UNHEALTHY, ManagementHealthProbe.probe(null, complete));
    assertEquals(
        ManagementHealthProbe.UNHEALTHY,
        ManagementHealthProbe.probe(url.replace("https:", "http:"), complete));
    assertEquals(
        ManagementHealthProbe.UNHEALTHY, ManagementHealthProbe.probe("https://[::1", complete));
    assertEquals(
        ManagementHealthProbe.UNHEALTHY,
        ManagementHealthProbe.probe(url, stores(null, PASSWORD, KEYSTORE, PASSWORD)));
    assertEquals(
        ManagementHealthProbe.UNHEALTHY,
        ManagementHealthProbe.probe(url, stores(" ", PASSWORD, KEYSTORE, PASSWORD)));
    assertEquals(
        ManagementHealthProbe.UNHEALTHY,
        ManagementHealthProbe.probe(url, stores(TRUSTSTORE, PASSWORD, null, PASSWORD)));
    assertEquals(
        ManagementHealthProbe.UNHEALTHY,
        ManagementHealthProbe.probe(url, stores(TRUSTSTORE, PASSWORD, " ", PASSWORD)));
    assertEquals(
        ManagementHealthProbe.UNHEALTHY,
        ManagementHealthProbe.probe(url, stores(TRUSTSTORE, "wrong", KEYSTORE, PASSWORD)));
    assertEquals(
        ManagementHealthProbe.UNHEALTHY,
        ManagementHealthProbe.probe(url, stores(TRUSTSTORE, PASSWORD, KEYSTORE, "wrong")));
  }

  @Test
  void theProductionHealthcheckRunsThisProbeFromTheProviderJar() throws IOException {
    String compose =
        Files.readString(
                TestTlsMaterial.repositoryRoot().resolve("docker-compose.yml"),
                StandardCharsets.UTF_8)
            .replaceAll("\\s+", " ");

    assertTrue(
        compose.contains(
            "-cp /opt/keycloak/providers/keycloak-spi.jar "
                + ManagementHealthProbe.class.getName()
                + " https://localhost:9000"
                + READY_PATH),
        "the prod keycloak healthcheck must run " + ManagementHealthProbe.class.getName());
  }

  private static int probe(String url) {
    return ManagementHealthProbe.probe(url, stores(TRUSTSTORE, PASSWORD, KEYSTORE, PASSWORD));
  }

  private static InternalTls.Stores stores(
      String truststore, String truststorePassword, String keystore, String keystorePassword) {
    return new InternalTls.Stores(truststore, truststorePassword, keystore, keystorePassword);
  }

  /**
   * Starts a server that presents the test Keycloak leaf and, as Keycloak's management interface
   * does, requires a client certificate from the test CA.
   */
  private String start(int status, String protocol) throws IOException, GeneralSecurityException {
    SSLContext context = TestTlsMaterial.keycloakServerContext();
    InetAddress loopback = InetAddress.getByName("127.0.0.1");
    server = HttpsServer.create(new InetSocketAddress(loopback, 0), 0);
    server.setHttpsConfigurator(
        new HttpsConfigurator(context) {
          @Override
          public void configure(HttpsParameters params) {
            SSLParameters parameters = context.getDefaultSSLParameters();
            parameters.setProtocols(new String[] {protocol});
            parameters.setNeedClientAuth(true);
            params.setSSLParameters(parameters);
          }
        });
    server.createContext(
        READY_PATH,
        exchange -> {
          exchange.sendResponseHeaders(status, -1);
          exchange.close();
        });
    server.start();
    return "https://127.0.0.1:" + server.getAddress().getPort() + READY_PATH;
  }
}
