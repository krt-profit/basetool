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

package de.greluc.krt.profit.basetool.keycloak.spi.http;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.greluc.krt.profit.basetool.keycloak.spi.TestTlsMaterial;
import java.io.IOException;
import java.net.http.HttpClient;
import java.nio.file.Path;
import javax.net.ssl.SSLContext;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * The SPI's internal transport: TLS 1.3 alone, HTTP/2 first, trust and client key from the PKCS#12
 * stores.
 */
class InternalTlsTest {

  @Test
  void theClientSpeaksHttp2OverTls13Only() throws Exception {
    SSLContext context = InternalTls.context(stores(TestTlsMaterial.PASSWORD));

    try (HttpClient client = InternalTls.httpClient(context).build()) {
      assertEquals(HttpClient.Version.HTTP_2, client.version());
      assertArrayEquals(new String[] {InternalTls.PROTOCOL}, client.sslParameters().getProtocols());
      assertEquals(context, client.sslContext());
    }
  }

  @Test
  void aWrongPasswordRefusesTheTruststore() {
    InternalTls.Stores stores =
        new InternalTls.Stores(
            TestTlsMaterial.truststore().toString(), "not-the-password", null, null);

    assertThrows(IOException.class, () -> InternalTls.context(stores));
  }

  @Test
  void aWrongPasswordRefusesTheKeystore() {
    assertThrows(IOException.class, () -> InternalTls.context(stores("not-the-password")));
  }

  @Test
  void aMissingTruststoreIsAnIoError(@TempDir Path dir) {
    InternalTls.Stores stores =
        new InternalTls.Stores(
            dir.resolve("absent.p12").toString(), TestTlsMaterial.PASSWORD, null, null);

    assertThrows(IOException.class, () -> InternalTls.context(stores));
  }

  @Test
  void aContextNeedsATruststore() {
    InternalTls.Stores stores =
        new InternalTls.Stores(
            " ",
            TestTlsMaterial.PASSWORD,
            TestTlsMaterial.keycloakKeystore().toString(),
            TestTlsMaterial.PASSWORD);

    assertFalse(stores.hasTruststore());
    assertTrue(stores.hasKeystore());
    assertThrows(IllegalArgumentException.class, () -> InternalTls.context(stores));
  }

  @Test
  void theStoresNeverPrintAPassword() {
    String printed = stores("a-secret-password").toString();

    assertFalse(printed.contains("a-secret-password"), printed);
    assertTrue(printed.contains(TestTlsMaterial.keycloakKeystore().toString()), printed);
  }

  private static InternalTls.Stores stores(String keystorePassword) {
    return new InternalTls.Stores(
        TestTlsMaterial.truststore().toString(),
        TestTlsMaterial.PASSWORD,
        TestTlsMaterial.keycloakKeystore().toString(),
        keystorePassword);
  }
}
