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

package de.greluc.krt.profit.basetool.frontend.architecture;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Test;
import org.yaml.snakeyaml.LoaderOptions;
import org.yaml.snakeyaml.Yaml;

/**
 * Verifies that {@code E2eStackExtension.STACK_PORTS} names every host port the dev-profile
 * services of {@code docker-compose.yml} publish, so the pre-flight check of an E2E or preview
 * stack (REQ-OPS-057) finds every port a second stack would collide on. The production services'
 * loopback ports for the edge (ADR-0439) are not part of such a stack and are not compared.
 */
class E2eStackPortsParityTest {

  /** The base compose file, relative to the {@code frontend} module the test runs in. */
  private static final Path COMPOSE = Path.of("..", "docker-compose.yml");

  /** The extension that checks the ports before {@code docker compose up}. */
  private static final Path STACK_EXTENSION =
      Path.of("src/e2e/java/de/greluc/krt/profit/basetool/frontend/e2e/E2eStackExtension.java");

  /** The Compose profile an E2E or preview stack starts. */
  private static final String DEV_PROFILE = "dev";

  /** Upper bound of the collection aliases the compose file's templates and merges may use. */
  private static final int MAX_COMPOSE_ALIASES = 500;

  /** A loopback-bound port mapping, the form every dev-profile service publishes. */
  private static final Pattern LOOPBACK_PORT = Pattern.compile("127\\.0\\.0\\.1:(\\d+):\\d+");

  /** The {@code STACK_PORTS = List.of(...)} declaration, its numbers in group 1. */
  private static final Pattern STACK_PORTS =
      Pattern.compile("STACK_PORTS\\s*=\\s*List\\.of\\(([\\d,\\s]+)\\)");

  /**
   * The extension checks exactly the ports the dev profile publishes; both sides are compared as
   * digit strings.
   *
   * @throws IOException if one of the files cannot be read
   */
  @Test
  void theExtensionChecksEveryPortTheDevProfilePublishes() throws IOException {
    List<String> published =
        devProfileLoopbackPorts(Files.readString(COMPOSE, StandardCharsets.UTF_8));
    Matcher declared =
        STACK_PORTS.matcher(Files.readString(STACK_EXTENSION, StandardCharsets.UTF_8));
    assertThat(declared.find()).as("E2eStackExtension declares STACK_PORTS").isTrue();
    List<String> checked =
        Arrays.stream(declared.group(1).split(","))
            .map(String::strip)
            .filter(port -> !port.isEmpty())
            .toList();

    assertThat(published).as("docker-compose.yml publishes the dev-profile ports").isNotEmpty();
    assertThat(checked)
        .as("STACK_PORTS must name every loopback port the dev profile publishes")
        .containsExactlyInAnyOrderElementsOf(published);
  }

  /**
   * Lists the host ports that the services of the dev profile publish on loopback.
   *
   * @param compose the raw {@code docker-compose.yml}
   * @return one host port per loopback mapping of a dev-profile service, as a digit string
   */
  private static @NotNull List<String> devProfileLoopbackPorts(@NotNull String compose) {
    LoaderOptions options = new LoaderOptions();
    options.setMaxAliasesForCollections(MAX_COMPOSE_ALIASES);
    Object document = new Yaml(options).load(compose);
    List<String> ports = new ArrayList<>();
    if (!(document instanceof Map<?, ?> root) || !(root.get("services") instanceof Map<?, ?> all)) {
      return ports;
    }
    for (Object service : all.values()) {
      if (service instanceof Map<?, ?> definition
          && definition.get("profiles") instanceof List<?> profiles
          && profiles.contains(DEV_PROFILE)
          && definition.get("ports") instanceof List<?> mappings) {
        for (Object mapping : mappings) {
          Matcher matcher = LOOPBACK_PORT.matcher(String.valueOf(mapping));
          if (matcher.matches()) {
            ports.add(matcher.group(1));
          }
        }
      }
    }
    return ports;
  }
}
