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

import io.lettuce.core.ClientOptions;
import io.lettuce.core.SslVerifyMode;
import org.jetbrains.annotations.NotNull;
import org.springframework.boot.ssl.SslBundle;
import org.springframework.boot.ssl.SslOptions;
import org.springframework.data.redis.connection.lettuce.LettuceClientConfiguration;

/**
 * Turns on TLS for a hand-built Lettuce client the way Spring Boot's Redis auto-configuration does
 * for {@code spring.data.redis.ssl.bundle} (REQ-SEC-093).
 */
final class RedisTls {

  private RedisTls() {}

  /**
   * Switches the client to TLS with certificate and hostname verification, taking key material,
   * trust, protocols and cipher suites from the bundle.
   *
   * @param client the client configuration under construction
   * @param options the client options under construction, which receive the SSL options
   * @param bundle the SSL bundle naming the trust and the allowed protocols
   */
  static void apply(
      LettuceClientConfiguration.@NotNull LettuceClientConfigurationBuilder client,
      ClientOptions.@NotNull Builder options,
      @NotNull SslBundle bundle) {
    client.useSsl().verifyPeer(SslVerifyMode.FULL);
    io.lettuce.core.SslOptions.Builder ssl =
        io.lettuce.core.SslOptions.builder()
            .keyManager(bundle.getManagers().getKeyManagerFactory())
            .trustManager(bundle.getManagers().getTrustManagerFactory());
    SslOptions bundleOptions = bundle.getOptions();
    if (bundleOptions.getCiphers() != null) {
      ssl.cipherSuites(bundleOptions.getCiphers());
    }
    if (bundleOptions.getEnabledProtocols() != null) {
      ssl.protocols(bundleOptions.getEnabledProtocols());
    }
    options.sslOptions(ssl.build());
  }
}
