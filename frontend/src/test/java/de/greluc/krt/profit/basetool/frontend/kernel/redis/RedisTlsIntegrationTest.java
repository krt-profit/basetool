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

package de.greluc.krt.profit.basetool.frontend.kernel.redis;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import de.greluc.krt.profit.basetool.testsupport.containers.TlsRedisContainer;
import de.greluc.krt.profit.basetool.testsupport.profile.ProductionProfile;
import de.greluc.krt.profit.basetool.testsupport.tls.HybridKeyExchange;
import de.greluc.krt.profit.basetool.testsupport.tls.MutualTlsServer;
import de.greluc.krt.profit.basetool.testsupport.tls.TestTlsMaterial;
import java.util.LinkedHashMap;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.autoconfigure.ssl.SslAutoConfiguration;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.data.redis.autoconfigure.DataRedisAutoConfiguration;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.boot.validation.autoconfigure.ValidationAutoConfiguration;
import org.springframework.context.annotation.Configuration;
import org.springframework.data.redis.RedisConnectionFailureException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

/**
 * With the TLS settings of the {@code prod} profile, the session store and the shared Redis both
 * reach a Redis that serves TLS 1.3 alone through the production entrypoint and requires a client
 * certificate the internal CA issued (REQ-SEC-093), a client that offers less is turned away, and a
 * client that offers the hybrid post-quantum group alone is served.
 */
@Testcontainers
class RedisTlsIntegrationTest {

  @Container
  static final GenericContainer<?> REDIS =
      TlsRedisContainer.serving(TestTlsMaterial.leaf("frontend"));

  private static final String BUNDLE = "spring.ssl.bundle.jks.redis-trust.";

  @Test
  void bothStoresWorkOverTlsWithTheProdSettings() {
    runner(settings(Map.of()))
        .run(context -> {
          context.getBean(StringRedisTemplate.class).opsForValue().set("tls:session", "session");
          StringRedisTemplate shared = context.getBean(SharedRedis.class).template();
          shared.opsForValue().set("tls:shared", "shared");

          assertThat(context.getBean(StringRedisTemplate.class).opsForValue().get("tls:shared"))
              .isEqualTo("shared");
          assertThat(shared.opsForValue().get("tls:session")).isEqualTo("session");
        });
  }

  @Test
  void aClientOfferingOnlyTheHybridPostQuantumGroupIsServed() throws Exception {
    String answer =
        HybridKeyExchange.firstLine(
            MutualTlsServer.presenting("frontend"),
            REDIS.getHost(),
            REDIS.getMappedPort(TlsRedisContainer.PORT),
            "PING\r\n");

    assertThat(answer).isEqualTo("+PONG");
  }

  @Test
  void aClientOfferingOnlyTls12IsRefused() {
    runner(settings(Map.of(BUNDLE + "options.enabled-protocols", "TLSv1.2")))
        .run(context -> {
          assertThatThrownBy(
                  () -> context.getBean(StringRedisTemplate.class).opsForValue().get("tls:probe"))
              .isInstanceOf(RedisConnectionFailureException.class);
          assertThatThrownBy(() ->
                  context.getBean(SharedRedis.class).template().opsForValue().get("tls:probe"))
              .isInstanceOf(RedisConnectionFailureException.class);
        });
  }

  @Test
  void aClientWithoutACertificateIsRefused() {
    Map<String, String> settings = settings(Map.of());
    settings
        .keySet()
        .removeIf(
            name -> name.startsWith(BUNDLE + "keystore.") || name.startsWith(BUNDLE + "key."));

    runner(settings)
        .run(context -> {
          assertThatThrownBy(
                  () -> context.getBean(StringRedisTemplate.class).opsForValue().get("tls:probe"))
              .isInstanceOf(RedisConnectionFailureException.class);
          assertThatThrownBy(() ->
                  context.getBean(SharedRedis.class).template().opsForValue().get("tls:probe"))
              .isInstanceOf(RedisConnectionFailureException.class);
        });
  }

  @Test
  void aPlaintextClientIsRefused() {
    runner(
            settings(
                Map.of(
                    "spring.data.redis.ssl.enabled", "false",
                    "spring.data.redis.ssl.bundle", "",
                    "app.shared-redis.ssl-bundle", "")))
        .run(context -> {
          assertThatThrownBy(
                  () -> context.getBean(StringRedisTemplate.class).opsForValue().get("tls:probe"))
              .isInstanceOf(RedisConnectionFailureException.class);
          assertThatThrownBy(() ->
                  context.getBean(SharedRedis.class).template().opsForValue().get("tls:probe"))
              .isInstanceOf(RedisConnectionFailureException.class);
        });
  }

  /**
   * Collects the {@code prod} profile's Redis TLS settings with the key and trust material swapped
   * for the test material and both stores pointed at the container.
   *
   * @param overrides settings applied last
   * @return the settings, open to further changes
   */
  private static Map<String, String> settings(Map<String, String> overrides) {
    Map<String, String> settings = new LinkedHashMap<>();
    settings.putAll(ProductionProfile.properties(BUNDLE));
    settings.putAll(ProductionProfile.properties("spring.data.redis.ssl."));
    settings.putAll(ProductionProfile.properties("app.shared-redis.ssl-bundle"));
    settings.put(BUNDLE + "truststore.location", TestTlsMaterial.truststore().toUri().toString());
    settings.put(BUNDLE + "truststore.password", TestTlsMaterial.PASSWORD);
    settings.put(
        BUNDLE + "keystore.location", TestTlsMaterial.keystore("frontend").toUri().toString());
    settings.put(BUNDLE + "keystore.password", TestTlsMaterial.PASSWORD);
    String port = String.valueOf(REDIS.getMappedPort(TlsRedisContainer.PORT));
    settings.put("spring.data.redis.host", REDIS.getHost());
    settings.put("spring.data.redis.port", port);
    settings.put("spring.data.redis.timeout", "2s");
    settings.put("spring.data.redis.connect-timeout", "2s");
    settings.put("app.shared-redis.host", REDIS.getHost());
    settings.put("app.shared-redis.port", port);
    settings.putAll(overrides);
    return settings;
  }

  /**
   * Builds a context with both stores' Redis configuration bound to the settings.
   *
   * @param settings the property values of the context
   * @return the runner
   */
  private static ApplicationContextRunner runner(Map<String, String> settings) {
    return new ApplicationContextRunner()
        .withConfiguration(
            AutoConfigurations.of(
                DataRedisAutoConfiguration.class,
                SslAutoConfiguration.class,
                ValidationAutoConfiguration.class))
        .withUserConfiguration(SharedRedisConfig.class, Properties.class)
        .withPropertyValues(
            settings.entrySet().stream()
                .map(setting -> setting.getKey() + "=" + setting.getValue())
                .toArray(String[]::new));
  }

  /** Binds the shared Redis's properties, as the application's properties scan does. */
  @Configuration(proxyBeanMethods = false)
  @EnableConfigurationProperties(SharedRedisProperties.class)
  static class Properties {}
}
