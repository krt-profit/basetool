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

package de.greluc.krt.profit.basetool.testsupport.tls;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.attribute.AclEntry;
import java.nio.file.attribute.AclEntryPermission;
import java.nio.file.attribute.AclEntryType;
import java.nio.file.attribute.AclFileAttributeView;
import java.nio.file.attribute.PosixFileAttributeView;
import java.nio.file.attribute.PosixFilePermissions;
import java.security.GeneralSecurityException;
import java.security.Key;
import java.security.KeyStore;
import java.util.Base64;
import java.util.EnumSet;
import java.util.List;
import lombok.AccessLevel;
import lombok.NoArgsConstructor;
import org.jetbrains.annotations.NotNull;

/**
 * The committed throwaway TLS material under {@code docker/test-tls} (ADR-0139), and its leaves in
 * the PEM form the PostgreSQL and Redis containers read.
 */
@NoArgsConstructor(access = AccessLevel.PRIVATE)
public final class TestTlsMaterial {

  /** The password of every store under {@code docker/test-tls}. */
  public static final String PASSWORD = "basetool-test";

  /** The alias of a service's key entry in its keystore. */
  public static final String KEY_ALIAS = "basetool";

  /** The type of every store under {@code docker/test-tls}. */
  public static final String STORE_TYPE = "PKCS12";

  /** The base64 line length of a PEM body. */
  private static final int PEM_LINE_LENGTH = 64;

  /**
   * A leaf certificate and its private key in PEM form.
   *
   * @param certificate the {@code CERTIFICATE} block of the leaf alone
   * @param privateKey the unencrypted PKCS#8 {@code PRIVATE KEY} block
   */
  public record PemLeaf(@NotNull String certificate, @NotNull String privateKey) {

    /**
     * Describes the leaf without its key, so a logged instance never carries the key.
     *
     * @return the certificate block's length
     */
    @Override
    public @NotNull String toString() {
      return "PemLeaf[certificate=" + certificate.length() + " chars]";
    }
  }

  /**
   * Finds the repository root above the working directory of the test JVM.
   *
   * @return the directory holding {@code settings.gradle.kts}
   * @throws IllegalStateException if no ancestor holds it
   */
  public static @NotNull Path repositoryRoot() {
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
   * Locates the test CA certificate, the PEM trust anchor a TLS client verifies against.
   *
   * @return the path of {@code basetool-test-ca.crt}
   */
  public static @NotNull Path caCertificate() {
    return directory().resolve("basetool-test-ca.crt");
  }

  /**
   * Locates the PKCS#12 truststore that holds the test CA alone.
   *
   * @return the path of {@code basetool-test-truststore.p12}
   */
  public static @NotNull Path truststore() {
    return directory().resolve("basetool-test-truststore.p12");
  }

  /**
   * Locates a service's PKCS#12 keystore: its key entry {@code basetool} and the test CA as a
   * trusted entry.
   *
   * @param service the service, the common name of its leaf
   * @return the path of {@code basetool-test-<service>.p12}
   */
  public static @NotNull Path keystore(@NotNull String service) {
    return directory().resolve("basetool-test-" + service + ".p12");
  }

  /**
   * Locates the PEM certificate of a client-only leaf, which names no host.
   *
   * @param client the client file name, such as {@code db-client}
   * @return the path of {@code basetool-test-<client>.crt}
   */
  public static @NotNull Path clientCertificate(@NotNull String client) {
    return directory().resolve("basetool-test-" + client + ".crt");
  }

  /**
   * Locates the unencrypted PKCS#8 PEM key of a client-only leaf.
   *
   * @param client the client file name, such as {@code db-client}
   * @return the path of {@code basetool-test-<client>.key}
   */
  public static @NotNull Path clientKey(@NotNull String client) {
    return directory().resolve("basetool-test-" + client + ".key");
  }

  /**
   * Copies a client-only leaf's key into the directory as a file only its owner may access, which a
   * PostgreSQL driver demands of a client key.
   *
   * @param client the client file name, such as {@code db-client}
   * @param directory the directory the copy goes into
   * @return the path of the copy
   * @throws UncheckedIOException if the copy or its permissions cannot be written
   * @throws IllegalStateException if the file system offers neither POSIX permissions nor ACLs
   */
  public static @NotNull Path ownerOnlyClientKey(@NotNull String client, @NotNull Path directory) {
    Path copy = directory.resolve("basetool-test-" + client + ".key");
    try {
      Files.copy(clientKey(client), copy, StandardCopyOption.REPLACE_EXISTING);
      PosixFileAttributeView posix = Files.getFileAttributeView(copy, PosixFileAttributeView.class);
      AclFileAttributeView acl = Files.getFileAttributeView(copy, AclFileAttributeView.class);
      if (posix != null) {
        posix.setPermissions(PosixFilePermissions.fromString("rw-------"));
      } else if (acl != null) {
        acl.setAcl(
            List.of(
                AclEntry.newBuilder()
                    .setType(AclEntryType.ALLOW)
                    .setPrincipal(acl.getOwner())
                    .setPermissions(EnumSet.allOf(AclEntryPermission.class))
                    .build()));
      } else {
        throw new IllegalStateException("no way to restrict " + copy + " to its owner");
      }
    } catch (IOException e) {
      throw new UncheckedIOException(e);
    }
    return copy;
  }

  /**
   * Reads a store under {@code docker/test-tls}.
   *
   * @param store the path of the store
   * @return the loaded store
   * @throws UncheckedIOException if the store cannot be read
   * @throws IllegalStateException if the store is no PKCS#12 store under the test password
   */
  public static @NotNull KeyStore load(@NotNull Path store) {
    try (InputStream in = Files.newInputStream(store)) {
      KeyStore keyStore = KeyStore.getInstance(STORE_TYPE);
      keyStore.load(in, PASSWORD.toCharArray());
      return keyStore;
    } catch (IOException e) {
      throw new UncheckedIOException(e);
    } catch (GeneralSecurityException e) {
      throw new IllegalStateException("cannot read the test store " + store.getFileName(), e);
    }
  }

  /**
   * Exports a service's leaf as PEM; every leaf names {@code localhost} and {@code 127.0.0.1}.
   *
   * @param service the service whose keystore {@code basetool-test-<service>.p12} to read
   * @return the leaf certificate and its key
   * @throws UncheckedIOException if the keystore cannot be read
   * @throws IllegalStateException if the keystore holds no key entry under the service alias
   */
  public static @NotNull PemLeaf leaf(@NotNull String service) {
    KeyStore store = load(keystore(service));
    try {
      Key key = store.getKey(KEY_ALIAS, PASSWORD.toCharArray());
      if (key == null) {
        throw new IllegalStateException("no key entry " + KEY_ALIAS + " for " + service);
      }
      return new PemLeaf(
          pem("CERTIFICATE", store.getCertificate(KEY_ALIAS).getEncoded()),
          pem("PRIVATE KEY", key.getEncoded()));
    } catch (GeneralSecurityException e) {
      throw new IllegalStateException("cannot read the test keystore of " + service, e);
    }
  }

  private static Path directory() {
    return repositoryRoot().resolve("docker/test-tls");
  }

  private static String pem(String type, byte[] der) {
    String body =
        Base64.getMimeEncoder(PEM_LINE_LENGTH, "\n".getBytes(StandardCharsets.US_ASCII))
            .encodeToString(der);
    return "-----BEGIN " + type + "-----\n" + body + "\n-----END " + type + "-----\n";
  }
}
