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
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import de.greluc.krt.profit.basetool.testsupport.tls.HybridKeyExchange;
import de.greluc.krt.profit.basetool.testsupport.tls.MutualTlsServer;
import java.io.IOException;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import javax.net.ssl.SSLContext;
import org.apache.catalina.connector.Connector;
import org.apache.coyote.http11.AbstractHttp11Protocol;
import org.junit.jupiter.api.Test;
import org.springframework.boot.tomcat.TomcatConnectorCustomizer;
import org.springframework.boot.tomcat.servlet.TomcatServletWebServerFactory;
import org.springframework.boot.web.server.Ssl;

/**
 * Proves on a real Boot Tomcat that a port admits only the services its allow-list names and
 * negotiates the hybrid post-quantum group.
 */
class ServiceAllowListSslImplementationTest {

  private static final Duration TIMEOUT = Duration.ofSeconds(10);

  @Test
  void admitsAListedServiceOverHttp2AndTls13() throws Exception {
    try (MutualTlsServer server = MutualTlsServer.requiringClients(AdmitsFrontend.class)) {
      HttpResponse<Void> response = get(MutualTlsServer.presenting("frontend"), server);

      assertThat(response.statusCode()).isEqualTo(200);
      assertThat(response.version()).isEqualTo(HttpClient.Version.HTTP_2);
      assertThat(response.sslSession())
          .hasValueSatisfying(
              session -> assertThat(session.getProtocol()).isEqualTo(InternalTls.PROTOCOL));
    }
  }

  @Test
  void admitsAClientOfferingOnlyTheHybridPostQuantumGroup() throws Exception {
    try (MutualTlsServer server = MutualTlsServer.requiringClients(AdmitsFrontend.class)) {
      SSLContext frontend = MutualTlsServer.presenting("frontend");
      HttpClient.Builder hybridOnly =
          InternalTls.httpClient(frontend)
              .sslParameters(HybridKeyExchange.restrict(InternalTls.parameters(frontend)));

      HttpResponse<Void> response = get(hybridOnly, server);

      assertThat(response.statusCode()).isEqualTo(200);
      assertThat(response.version()).isEqualTo(HttpClient.Version.HTTP_2);
    }
  }

  @Test
  void refusesAServiceTheInternalCaIssuedButThePortDoesNotList() throws Exception {
    try (MutualTlsServer server = MutualTlsServer.requiringClients(AdmitsFrontend.class)) {
      SSLContext edge = MutualTlsServer.presenting("edge");

      assertThatThrownBy(() -> get(edge, server)).isInstanceOf(IOException.class);
    }
  }

  @Test
  void refusesAClientWithoutACertificate() throws Exception {
    try (MutualTlsServer server = MutualTlsServer.requiringClients(AdmitsFrontend.class)) {
      SSLContext anonymous = MutualTlsServer.anonymous();

      assertThatThrownBy(() -> get(anonymous, server)).isInstanceOf(IOException.class);
    }
  }

  @Test
  void admitsEveryCaIssuedServiceWithoutTheAllowList() throws Exception {
    try (MutualTlsServer server = MutualTlsServer.requiringClients(null)) {
      assertThat(get(MutualTlsServer.presenting("edge"), server).statusCode()).isEqualTo(200);
    }
  }

  @Test
  void leavesAPortThatVerifiesNoClientOpen() throws Exception {
    try (MutualTlsServer server =
        MutualTlsServer.start(Ssl.ClientAuth.NONE, false, AdmitsFrontend.class)) {
      assertThat(get(MutualTlsServer.anonymous(), server).statusCode()).isEqualTo(200);
    }
  }

  @Test
  void refusesToStartAPortThatVerifiesClientsWithoutATruststore() {
    assertThatThrownBy(
            () -> MutualTlsServer.start(Ssl.ClientAuth.NEED, false, AdmitsFrontend.class))
        .isInstanceOf(RuntimeException.class)
        .hasRootCauseInstanceOf(IllegalStateException.class)
        .hasRootCauseMessage("a port that admits listed services needs a truststore");
  }

  @Test
  void installsTheImplementationOnAnHttp11FamilyConnector() {
    Connector connector = new Connector(TomcatServletWebServerFactory.DEFAULT_PROTOCOL);

    connectorCustomizer().customize(connector);

    assertThat(
            ((AbstractHttp11Protocol<?>) connector.getProtocolHandler()).getSslImplementationName())
        .isEqualTo(AdmitsFrontend.class.getName());
  }

  @Test
  void refusesAConnectorOutsideTheHttp11Family() {
    Connector ajp = new Connector("AJP/1.3");
    TomcatConnectorCustomizer customizer = connectorCustomizer();

    assertThatThrownBy(() -> customizer.customize(ajp)).isInstanceOf(IllegalStateException.class);
  }

  @Test
  void namesTheServicesThePortAdmits() {
    assertThat(new AdmitsFrontend().allowedServices()).containsExactly(InternalService.FRONTEND);
  }

  private static TomcatConnectorCustomizer connectorCustomizer() {
    TomcatServletWebServerFactory factory = new TomcatServletWebServerFactory();
    ServiceAllowListSslImplementation.installing(AdmitsFrontend.class).customize(factory);
    assertThat(factory.getConnectorCustomizers()).hasSize(1);
    return factory.getConnectorCustomizers().iterator().next();
  }

  private static HttpResponse<Void> get(SSLContext context, MutualTlsServer server)
      throws Exception {
    return get(InternalTls.httpClient(context), server);
  }

  private static HttpResponse<Void> get(HttpClient.Builder builder, MutualTlsServer server)
      throws Exception {
    try (HttpClient client = builder.connectTimeout(TIMEOUT).build()) {
      return client.send(
          HttpRequest.newBuilder(server.uri(MutualTlsServer.READY)).timeout(TIMEOUT).GET().build(),
          HttpResponse.BodyHandlers.discarding());
    }
  }
}
