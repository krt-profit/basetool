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

import de.greluc.krt.profit.basetool.testsupport.tls.MutualTlsServer;
import de.greluc.krt.profit.basetool.testsupport.tls.TestTlsMaterial;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.HashMap;
import java.util.Map;
import javax.net.ssl.SSLContext;
import org.junit.jupiter.api.Test;
import org.springframework.boot.SpringBootConfiguration;
import org.springframework.boot.WebApplicationType;
import org.springframework.boot.autoconfigure.EnableAutoConfiguration;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.boot.tomcat.ConfigurableTomcatWebServerFactory;
import org.springframework.boot.web.server.WebServerFactoryCustomizer;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.context.annotation.Bean;

/**
 * Proves on a Boot application with a separate management port that each port admits its own
 * allow-list and that neither list reaches the other port (REQ-SEC-093).
 */
class ManagementPortAllowListConfigurationTest {

  private static final Duration TIMEOUT = Duration.ofSeconds(10);

  private static final String HEALTH = "/actuator/health";

  @Test
  void eachPortAdmitsItsOwnServicesAlone() throws Exception {
    try (ConfigurableApplicationContext context = start(TwoPortApplication.class)) {
      URI api = uri(context, "local.server.port", "/");
      URI management = uri(context, "local.management.port", HEALTH);

      assertThat(get(MutualTlsServer.presenting("frontend"), api).statusCode()).isEqualTo(404);
      assertThat(get(MutualTlsServer.presenting("edge"), management).statusCode()).isEqualTo(200);
      SSLContext edge = MutualTlsServer.presenting("edge");
      assertThatThrownBy(() -> get(edge, api)).isInstanceOf(IOException.class);
      SSLContext frontend = MutualTlsServer.presenting("frontend");
      assertThatThrownBy(() -> get(frontend, management)).isInstanceOf(IOException.class);
    }
  }

  @Test
  void refusesToStartASeparateManagementPortWithoutAnAllowList() {
    assertThatThrownBy(() -> start(WithoutManagementAllowList.class))
        .hasStackTraceContaining(ManagementPortAllowList.class.getName());
  }

  private static ConfigurableApplicationContext start(Class<?> application) {
    Map<String, Object> properties = new HashMap<>();
    for (String prefix : new String[] {"server.ssl.", "management.server.ssl."}) {
      properties.put(prefix + "key-store", TestTlsMaterial.keystore("backend").toUri().toString());
      properties.put(prefix + "key-store-password", TestTlsMaterial.PASSWORD);
      properties.put(prefix + "key-store-type", TestTlsMaterial.STORE_TYPE);
      properties.put(prefix + "key-alias", TestTlsMaterial.KEY_ALIAS);
      properties.put(prefix + "trust-store", TestTlsMaterial.truststore().toUri().toString());
      properties.put(prefix + "trust-store-password", TestTlsMaterial.PASSWORD);
      properties.put(prefix + "trust-store-type", TestTlsMaterial.STORE_TYPE);
      properties.put(prefix + "client-auth", "need");
      properties.put(prefix + "enabled-protocols", InternalTls.PROTOCOL);
    }
    properties.put("server.port", "0");
    properties.put("server.address", "127.0.0.1");
    properties.put("server.http2.enabled", "true");
    properties.put("management.server.port", "0");
    properties.put("management.server.address", "127.0.0.1");
    properties.put("management.endpoints.web.exposure.include", "health");
    properties.put("spring.main.banner-mode", "off");
    return new SpringApplicationBuilder(application)
        .web(WebApplicationType.SERVLET)
        .properties(properties)
        .run();
  }

  private static URI uri(ConfigurableApplicationContext context, String portKey, String path) {
    return URI.create(
        "https://localhost:" + context.getEnvironment().getRequiredProperty(portKey) + path);
  }

  private static HttpResponse<Void> get(SSLContext context, URI uri) throws Exception {
    try (HttpClient client = InternalTls.httpClient(context).connectTimeout(TIMEOUT).build()) {
      return client.send(
          HttpRequest.newBuilder(uri).timeout(TIMEOUT).GET().build(),
          HttpResponse.BodyHandlers.discarding());
    }
  }

  /** An application whose API port admits the frontend and whose management port the edge. */
  @SpringBootConfiguration(proxyBeanMethods = false)
  @EnableAutoConfiguration
  static class TwoPortApplication {

    @Bean
    WebServerFactoryCustomizer<ConfigurableTomcatWebServerFactory> apiPortAllowList() {
      return ServiceAllowListSslImplementation.installing(AdmitsFrontend.class);
    }

    @Bean
    ManagementPortAllowList managementPortAllowList() {
      return new ManagementPortAllowList(AdmitsEdge.class);
    }
  }

  /** An application that forgets the allow-list of its management port. */
  @SpringBootConfiguration(proxyBeanMethods = false)
  @EnableAutoConfiguration
  static class WithoutManagementAllowList {

    @Bean
    WebServerFactoryCustomizer<ConfigurableTomcatWebServerFactory> apiPortAllowList() {
      return ServiceAllowListSslImplementation.installing(AdmitsFrontend.class);
    }
  }
}
