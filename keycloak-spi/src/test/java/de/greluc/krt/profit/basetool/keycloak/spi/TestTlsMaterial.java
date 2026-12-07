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

package de.greluc.krt.profit.basetool.keycloak.spi;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.GeneralSecurityException;
import java.security.KeyStore;
import javax.net.ssl.KeyManagerFactory;
import javax.net.ssl.SSLContext;
import javax.net.ssl.TrustManagerFactory;

/** The committed throwaway TLS material under {@code docker/test-tls} (ADR-0139). */
public final class TestTlsMaterial {

  /** The password of every store under {@code docker/test-tls}. */
  public static final String PASSWORD = "basetool-test";

  private TestTlsMaterial() {}

  /**
   * Finds the repository root above the test's working directory.
   *
   * @return the directory holding {@code settings.gradle.kts}
   * @throws IllegalStateException if no ancestor holds it
   */
  public static Path repositoryRoot() {
    for (Path dir = Path.of(System.getProperty("user.dir")).toAbsolutePath();
        dir != null;
        dir = dir.getParent()) {
      if (Files.exists(dir.resolve("settings.gradle.kts"))) {
        return dir;
      }
    }
    throw new IllegalStateException("no settings.gradle.kts above the working directory");
  }

  /**
   * Locates the truststore that holds the test CA.
   *
   * @return the path of {@code basetool-test-truststore.p12}
   */
  public static Path truststore() {
    return repositoryRoot().resolve("docker/test-tls/basetool-test-truststore.p12");
  }

  /**
   * Locates the keystore of the test Keycloak leaf, whose names include {@code 127.0.0.1} and
   * {@code localhost} and whose key usage allows both server and client authentication.
   *
   * @return the path of {@code basetool-test-keycloak.p12}
   */
  public static Path keycloakKeystore() {
    return repositoryRoot().resolve("docker/test-tls/basetool-test-keycloak.p12");
  }

  /**
   * Builds a server context presenting the test Keycloak leaf and trusting the test CA for the
   * client certificates it asks for.
   *
   * @return a context holding the Keycloak key and chain and the test CA
   * @throws IOException if a store cannot be read
   * @throws GeneralSecurityException if the key or trust managers cannot be initialised
   */
  public static SSLContext keycloakServerContext() throws IOException, GeneralSecurityException {
    KeyManagerFactory keyManagerFactory =
        KeyManagerFactory.getInstance(KeyManagerFactory.getDefaultAlgorithm());
    keyManagerFactory.init(load(keycloakKeystore()), PASSWORD.toCharArray());
    TrustManagerFactory trustManagerFactory =
        TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm());
    trustManagerFactory.init(load(truststore()));
    SSLContext context = SSLContext.getInstance("TLS");
    context.init(keyManagerFactory.getKeyManagers(), trustManagerFactory.getTrustManagers(), null);
    return context;
  }

  private static KeyStore load(Path store) throws IOException, GeneralSecurityException {
    KeyStore keyStore = KeyStore.getInstance("PKCS12");
    try (InputStream in = Files.newInputStream(store)) {
      keyStore.load(in, PASSWORD.toCharArray());
    }
    return keyStore;
  }
}
