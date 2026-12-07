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

import io.lettuce.core.ClientOptions;
import io.lettuce.core.SslVerifyMode;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.springframework.boot.data.redis.autoconfigure.DataRedisProperties;
import org.springframework.boot.ssl.SslBundle;
import org.springframework.boot.ssl.SslBundles;
import org.springframework.boot.ssl.SslOptions;
import org.springframework.data.redis.connection.lettuce.LettuceClientConfiguration;
import org.springframework.util.StringUtils;

/**
 * Turns on TLS for the gateway's hand-built Lettuce client the way Spring Boot's Redis
 * auto-configuration does for {@code spring.data.redis.ssl.*} (REQ-SEC-093).
 */
final class RedisTls {

  private RedisTls() {}

  /**
   * Switches the client to TLS with certificate and hostname verification when {@code
   * spring.data.redis.ssl} is enabled, taking key material, trust, protocols and cipher suites from
   * the bundle it names; without a bundle the JVM's default trust applies.
   *
   * @param ssl {@code spring.data.redis.ssl.*}; enabled explicitly or by naming a bundle
   * @param sslBundles the configured SSL bundles, among them the one {@code ssl} names
   * @param client the client configuration under construction
   * @param options the client options under construction, which receive the bundle's SSL options
   */
  static void apply(
      DataRedisProperties.@NotNull Ssl ssl,
      @NotNull SslBundles sslBundles,
      LettuceClientConfiguration.@NotNull LettuceClientConfigurationBuilder client,
      ClientOptions.@NotNull Builder options) {
    if (!ssl.isEnabled()) {
      return;
    }
    client.useSsl().verifyPeer(SslVerifyMode.FULL);
    SslBundle bundle = bundle(ssl, sslBundles);
    if (bundle == null) {
      return;
    }
    io.lettuce.core.SslOptions.Builder lettuce =
        io.lettuce.core.SslOptions.builder()
            .keyManager(bundle.getManagers().getKeyManagerFactory())
            .trustManager(bundle.getManagers().getTrustManagerFactory());
    SslOptions bundleOptions = bundle.getOptions();
    if (bundleOptions.getCiphers() != null) {
      lettuce.cipherSuites(bundleOptions.getCiphers());
    }
    if (bundleOptions.getEnabledProtocols() != null) {
      lettuce.protocols(bundleOptions.getEnabledProtocols());
    }
    options.sslOptions(lettuce.build());
  }

  private static @Nullable SslBundle bundle(
      DataRedisProperties.@NotNull Ssl ssl, @NotNull SslBundles sslBundles) {
    return StringUtils.hasText(ssl.getBundle()) ? sslBundles.getBundle(ssl.getBundle()) : null;
  }
}
