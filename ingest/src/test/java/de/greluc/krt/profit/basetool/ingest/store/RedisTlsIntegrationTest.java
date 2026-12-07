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

package de.greluc.krt.profit.basetool.ingest.store;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import de.greluc.krt.profit.basetool.testsupport.containers.TlsRedisContainer;
import de.greluc.krt.profit.basetool.testsupport.profile.ProductionProfile;
import de.greluc.krt.profit.basetool.testsupport.tls.TestTlsMaterial;
import java.util.LinkedHashMap;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.autoconfigure.ssl.SslAutoConfiguration;
import org.springframework.boot.data.redis.autoconfigure.DataRedisAutoConfiguration;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.data.redis.RedisConnectionFailureException;
import org.springframework.data.redis.connection.RedisConnectionFactory;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

/**
 * With the TLS settings of the {@code prod} profile, the gateway's own connection factory reaches a
 * Redis that serves TLS 1.3 alone through the production entrypoint and requires a client
 * certificate the internal CA issued (REQ-SEC-093), and a client that offers less is turned away.
 */
@Testcontainers
class RedisTlsIntegrationTest {

  @Container
  static final GenericContainer<?> REDIS =
      TlsRedisContainer.serving(TestTlsMaterial.leaf("ingest"));

  @Container
  static final GenericContainer<?> REDIS_AS_ITS_OWN_UID =
      TlsRedisContainer.servingAsItsOwnUid(TestTlsMaterial.leaf("ingest"));

  private static final String BUNDLE = "spring.ssl.bundle.jks.redis-trust.";

  @Test
  void theGatewayFactoryWorksOverTlsWithTheProdSettings() {
    runner(settings(Map.of()))
        .run(context -> {
          assertThat(context.getBean(RedisConnectionFactory.class))
              .isInstanceOf(RedisClientConfig.DiscardableConnectionFactory.class);
          StringRedisTemplate template = context.getBean(StringRedisTemplate.class);
          template.opsForValue().set("tls:ingest", "ingest");

          assertThat(template.opsForValue().get("tls:ingest")).isEqualTo("ingest");
        });
  }

  @Test
  void aRedisRunAsItsOwnUidServesFromItsMountedKey() throws Exception {
    assertThat(REDIS_AS_ITS_OWN_UID.execInContainer("stat", "-c", "%u", "/proc/1").getStdout())
        .isEqualTo("999\n");

    runner(
            settings(
                Map.of(
                    "spring.data.redis.port",
                    String.valueOf(REDIS_AS_ITS_OWN_UID.getMappedPort(TlsRedisContainer.PORT)))))
        .run(context -> {
          StringRedisTemplate template = context.getBean(StringRedisTemplate.class);
          template.opsForValue().set("tls:own-uid", "ingest");

          assertThat(template.opsForValue().get("tls:own-uid")).isEqualTo("ingest");
        });
  }

  @Test
  void aClientOfferingOnlyTls12IsRefused() {
    runner(settings(Map.of(BUNDLE + "options.enabled-protocols", "TLSv1.2")))
        .run(context ->
            assertThatThrownBy(
                    () -> context.getBean(StringRedisTemplate.class).opsForValue().get("tls:probe"))
                .isInstanceOf(RedisConnectionFailureException.class));
  }

  @Test
  void aClientWithoutACertificateIsRefused() {
    Map<String, String> settings = settings(Map.of());
    settings
        .keySet()
        .removeIf(
            name -> name.startsWith(BUNDLE + "keystore.") || name.startsWith(BUNDLE + "key."));

    runner(settings)
        .run(context ->
            assertThatThrownBy(
                    () -> context.getBean(StringRedisTemplate.class).opsForValue().get("tls:probe"))
                .isInstanceOf(RedisConnectionFailureException.class));
  }

  @Test
  void aPlaintextClientIsRefused() {
    runner(
            settings(
                Map.of(
                    "spring.data.redis.ssl.enabled", "false", "spring.data.redis.ssl.bundle", "")))
        .run(context ->
            assertThatThrownBy(
                    () -> context.getBean(StringRedisTemplate.class).opsForValue().get("tls:probe"))
                .isInstanceOf(RedisConnectionFailureException.class));
  }

  /**
   * Collects the {@code prod} profile's Redis TLS settings with the key and trust material swapped
   * for the test material and the store pointed at the container.
   *
   * @param overrides settings applied last
   * @return the settings, open to further changes
   */
  private static Map<String, String> settings(Map<String, String> overrides) {
    Map<String, String> settings = new LinkedHashMap<>();
    settings.putAll(ProductionProfile.properties(BUNDLE));
    settings.putAll(ProductionProfile.properties("spring.data.redis.ssl."));
    settings.put(BUNDLE + "truststore.location", TestTlsMaterial.truststore().toUri().toString());
    settings.put(BUNDLE + "truststore.password", TestTlsMaterial.PASSWORD);
    settings.put(
        BUNDLE + "keystore.location", TestTlsMaterial.keystore("ingest").toUri().toString());
    settings.put(BUNDLE + "keystore.password", TestTlsMaterial.PASSWORD);
    settings.put("spring.data.redis.host", REDIS.getHost());
    settings.put(
        "spring.data.redis.port", String.valueOf(REDIS.getMappedPort(TlsRedisContainer.PORT)));
    settings.put("spring.data.redis.timeout", "2s");
    settings.put("spring.data.redis.connect-timeout", "2s");
    settings.putAll(overrides);
    return settings;
  }

  /**
   * Builds a context with the gateway's Redis configuration bound to the settings.
   *
   * @param settings the property values of the context
   * @return the runner
   */
  private static ApplicationContextRunner runner(Map<String, String> settings) {
    return new ApplicationContextRunner()
        .withConfiguration(
            AutoConfigurations.of(DataRedisAutoConfiguration.class, SslAutoConfiguration.class))
        .withUserConfiguration(RedisClientConfig.class)
        .withPropertyValues(
            settings.entrySet().stream()
                .map(setting -> setting.getKey() + "=" + setting.getValue())
                .toArray(String[]::new));
  }
}
