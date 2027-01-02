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

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Test;

/**
 * Verifies that the {@link TestImages} constants equal the images {@code docker-compose.yml} and
 * the Quadlet units run in production, and that the backend's JDBC URL names the pinned tag.
 */
class TestImagesTest {

  /**
   * The compose file's {@code x-redis} anchor names exactly the constant's image reference.
   *
   * @throws IOException if {@code docker-compose.yml} cannot be read
   */
  @Test
  void theRedisConstantIsTheComposeFilesImage() throws IOException {
    assertThat(imageLines(repositoryRoot().resolve("docker-compose.yml"), "image: redis:"))
        .as("docker-compose.yml must pin exactly the Redis image TestImages.REDIS names")
        .containsExactly("image: " + TestImages.REDIS);
  }

  /**
   * Both generated Redis Quadlet units, the session store's and the shared one's (ADR-0388), name
   * the constant's image reference, qualified with the registry the host pulls from.
   *
   * @throws IOException if a Quadlet unit cannot be read
   */
  @Test
  void theRedisConstantIsTheQuadletUnitsImage() throws IOException {
    for (String unit :
        List.of(
            "quadlet/systemd/redis-session.container", "quadlet/systemd/redis-shared.container")) {
      assertThat(imageLines(repositoryRoot().resolve(unit), "Image=docker.io/redis:"))
          .as(unit + " must pin exactly the Redis image TestImages.REDIS names")
          .containsExactly("Image=docker.io/" + TestImages.REDIS);
    }
  }

  /** The constant is digest-pinned, so a rebuilt-in-place tag cannot change what the tests run. */
  @Test
  void theRedisConstantIsPinnedByDigest() {
    assertThat(TestImages.REDIS).startsWith("redis:8-alpine@sha256:").hasSize(86);
  }

  /**
   * Compose pins each database separately and uses the backend image for sandbox seeding.
   *
   * @throws IOException if {@code docker-compose.yml} cannot be read
   */
  @Test
  void thePostgresConstantIsTheComposeFilesImage() throws IOException {
    assertThat(imageLines(repositoryRoot().resolve("docker-compose.yml"), "image: postgres:"))
        .containsExactly("image: " + TestImages.POSTGRES, "image: " + TestImages.KEYCLOAK_POSTGRES);
    assertThat(
            imageLines(repositoryRoot().resolve("docker-compose.sandbox.yml"), "image: postgres:"))
        .containsExactly("image: " + TestImages.POSTGRES);
  }

  /**
   * Each database unit uses its own registry-qualified image.
   *
   * @throws IOException if the Quadlet unit cannot be read
   */
  @Test
  void thePostgresConstantIsTheQuadletUnitsImage() throws IOException {
    Path units = repositoryRoot().resolve("quadlet/systemd");
    assertThat(imageLines(units.resolve("db-backend.container"), "Image=docker.io/postgres:"))
        .containsExactly("Image=docker.io/" + TestImages.POSTGRES);
    assertThat(imageLines(units.resolve("db-keycloak.container"), "Image=docker.io/postgres:"))
        .containsExactly("Image=docker.io/" + TestImages.KEYCLOAK_POSTGRES);
  }

  /** The PostgreSQL constant is digest-pinned. */
  @Test
  void thePostgresConstantIsPinnedByDigest() {
    assertThat(TestImages.POSTGRES).matches("postgres:19-alpine@sha256:[0-9a-f]{64}");
    assertThat(TestImages.KEYCLOAK_POSTGRES).matches("postgres:18-alpine@sha256:[0-9a-f]{64}");
  }

  /**
   * The backend's Testcontainers JDBC URL names exactly the tag of the PostgreSQL constant, the one
   * reference the backend's image-name substitutor replaces with the pinned image.
   *
   * @throws IOException if the backend's test configuration cannot be read
   */
  @Test
  void theBackendJdbcUrlNamesThePinnedTag() throws IOException {
    String tag =
        TestImages.POSTGRES.substring("postgres:".length(), TestImages.POSTGRES.indexOf('@'));
    assertThat(
            imageLines(
                repositoryRoot().resolve("backend/src/test/resources/application-test.yml"),
                "url: jdbc:tc:"))
        .as("the backend's JDBC URL must name the tag TestImages.POSTGRES pins")
        .containsExactly("url: jdbc:tc:postgresql:" + tag + ":///testdb?TC_DAEMON=true");
  }

  /**
   * Every trimmed line of {@code file} that starts with {@code prefix}, in file order.
   *
   * @param file the file to scan
   * @param prefix the start of an image line
   * @return the matching lines, trimmed; empty when there is none
   * @throws IOException if the file cannot be read
   */
  private static @NotNull List<String> imageLines(@NotNull Path file, @NotNull String prefix)
      throws IOException {
    return Files.readAllLines(file, StandardCharsets.UTF_8).stream()
        .map(String::strip)
        .filter(line -> line.startsWith(prefix))
        .toList();
  }

  /**
   * Walks up from the working directory (the module directory under Gradle) to the directory that
   * holds {@code settings.gradle.kts}.
   *
   * @return the repository root
   */
  private static @NotNull Path repositoryRoot() {
    Path dir = Path.of("").toAbsolutePath();
    while (dir != null && !Files.exists(dir.resolve("settings.gradle.kts"))) {
      dir = dir.getParent();
    }
    assertThat(dir).as("no settings.gradle.kts above the working directory").isNotNull();
    return dir;
  }
}
