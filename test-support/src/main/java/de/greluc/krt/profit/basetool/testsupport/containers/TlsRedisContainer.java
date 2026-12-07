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

package de.greluc.krt.profit.basetool.testsupport.containers;

import de.greluc.krt.profit.basetool.testsupport.tls.TestTlsMaterial;
import lombok.AccessLevel;
import lombok.NoArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.wait.strategy.Wait;
import org.testcontainers.images.builder.Transferable;
import org.testcontainers.utility.DockerImageName;
import org.testcontainers.utility.MountableFile;

/**
 * The production Redis image started through the production TLS entrypoint {@code
 * docker/redis/tls-entrypoint.sh}, booted as root or as its own uid: TLS 1.3 alone on port 6379, no
 * plaintext port, and a client certificate from the test CA required (REQ-SEC-093).
 */
@NoArgsConstructor(access = AccessLevel.PRIVATE)
public final class TlsRedisContainer {

  /** The TLS port inside the container, the port production serves on. */
  public static final int PORT = 6379;

  private static final String ENTRYPOINT = "/usr/local/bin/basetool-tls-entrypoint.sh";

  /** File mode of the bind-mounted key under Docker: readable by the container's root alone. */
  private static final int OWNER_ONLY = 0600;

  /**
   * File mode of the bind-mounted key under Quadlet: root-owned, readable by the server's group.
   */
  private static final int GROUP_READABLE = 0640;

  /** The redis uid with root's group, which reads a key copied in as root-owned. */
  private static final String OWN_UID_WITH_KEY_GROUP = "999:0";

  /**
   * Builds an unstarted container that boots as root, as under Docker, and serves the given leaf.
   *
   * @param leaf the certificate and key the server presents
   * @return the container, which waits for Redis to accept TLS connections
   */
  public static @NotNull GenericContainer<?> serving(TestTlsMaterial.@NotNull PemLeaf leaf) {
    return container(leaf, OWNER_ONLY)
        .withCreateContainerCmdModifier(command -> command.withEntrypoint("sh", ENTRYPOINT));
  }

  /**
   * Builds an unstarted container that runs as the redis uid from the start, as under Quadlet, and
   * reads the given leaf from its root-owned, group-readable mount.
   *
   * @param leaf the certificate and key the server presents
   * @return the container, which waits for Redis to accept TLS connections
   */
  public static @NotNull GenericContainer<?> servingAsItsOwnUid(
      TestTlsMaterial.@NotNull PemLeaf leaf) {
    return container(leaf, GROUP_READABLE)
        .withCreateContainerCmdModifier(
            command -> command.withEntrypoint("sh", ENTRYPOINT).withUser(OWN_UID_WITH_KEY_GROUP));
  }

  private static GenericContainer<?> container(TestTlsMaterial.PemLeaf leaf, int keyMode) {
    return new GenericContainer<>(DockerImageName.parse(TestImages.REDIS))
        .withCopyFileToContainer(
            MountableFile.forHostPath(
                TestTlsMaterial.repositoryRoot().resolve("docker/redis/tls-entrypoint.sh")),
            ENTRYPOINT)
        .withCopyToContainer(Transferable.of(leaf.certificate()), "/run/secrets/tls/server.crt")
        .withCopyFileToContainer(
            MountableFile.forHostPath(TestTlsMaterial.caCertificate()), "/run/secrets/tls/ca.crt")
        .withCopyToContainer(
            Transferable.of(leaf.privateKey(), keyMode), "/run/secrets/tls/server.key")
        .withCommand("redis-server")
        .withExposedPorts(PORT)
        .waitingFor(Wait.forLogMessage(".*Ready to accept connections tls.*", 1));
  }
}
