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

import de.greluc.krt.profit.basetool.testsupport.tls.HybridKeyExchange;
import de.greluc.krt.profit.basetool.testsupport.tls.MutualTlsServer;
import java.net.http.HttpClient;
import javax.net.ssl.SSLContext;
import org.junit.jupiter.api.Test;

/**
 * Pins the internal client transport to TLS 1.3 and HTTP/2, with the hybrid post-quantum group
 * offered first and a classical group as fallback.
 */
class InternalTlsTest {

  @Test
  void restrictsTheParametersToTls13() throws Exception {
    SSLContext context = InternalTls.context(null, null);

    assertThat(InternalTls.parameters(context).getProtocols()).containsExactly("TLSv1.3");
    assertThat(context.getDefaultSSLParameters().getProtocols()).contains("TLSv1.2");
  }

  @Test
  void offersTheHybridPostQuantumGroupFirstAndKeepsAClassicalFallback() throws Exception {
    String[] groups = InternalTls.parameters(InternalTls.context(null, null)).getNamedGroups();

    assertThat(groups).startsWith(HybridKeyExchange.GROUP).contains("x25519");
  }

  @Test
  void buildsAnHttp2ClientOnTheGivenContext() throws Exception {
    SSLContext context = MutualTlsServer.presenting("frontend");

    try (HttpClient client = InternalTls.httpClient(context).build()) {
      assertThat(client.version()).isEqualTo(HttpClient.Version.HTTP_2);
      assertThat(client.sslContext()).isSameAs(context);
      assertThat(client.sslParameters().getProtocols()).containsExactly(InternalTls.PROTOCOL);
    }
  }
}
