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

package de.greluc.krt.profit.basetool.frontend.kernel.backend;

import de.greluc.krt.profit.basetool.tls.InternalTls;
import io.netty.handler.ssl.ApplicationProtocolConfig;
import io.netty.handler.ssl.ApplicationProtocolNames;
import io.netty.handler.ssl.SslContextBuilder;
import lombok.AccessLevel;
import lombok.NoArgsConstructor;
import org.jetbrains.annotations.NotNull;

/**
 * The internal transport of {@link InternalTls} for the frontend's Netty clients: TLS 1.3 only and
 * HTTP/2 offered through ALPN (REQ-SEC-093).
 */
@NoArgsConstructor(access = AccessLevel.PRIVATE)
final class NettyInternalTls {

  /**
   * Restricts a Netty client context to TLS 1.3 and, for an HTTP/2 client, offers {@code h2} before
   * {@code http/1.1} through ALPN.
   *
   * @param builder the client context builder carrying the key and trust
   * @param http2 whether the client speaks HTTP/2; without ALPN the peer answers HTTP/1.1
   * @return the same builder, restricted and, for HTTP/2, with ALPN configured
   */
  static @NotNull SslContextBuilder restrict(@NotNull SslContextBuilder builder, boolean http2) {
    builder.protocols(InternalTls.PROTOCOL);
    if (!http2) {
      return builder;
    }
    return builder.applicationProtocolConfig(
        new ApplicationProtocolConfig(
            ApplicationProtocolConfig.Protocol.ALPN,
            ApplicationProtocolConfig.SelectorFailureBehavior.NO_ADVERTISE,
            ApplicationProtocolConfig.SelectedListenerFailureBehavior.ACCEPT,
            ApplicationProtocolNames.HTTP_2,
            ApplicationProtocolNames.HTTP_1_1));
  }
}
