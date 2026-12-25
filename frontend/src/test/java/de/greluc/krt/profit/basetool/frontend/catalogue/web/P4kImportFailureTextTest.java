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

package de.greluc.krt.profit.basetool.frontend.catalogue.web;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Properties;
import java.util.stream.Stream;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Every reason the backend publishes for a failed P4K import job has a German and an English text,
 * and the page hands it to its script (REQ-P4K-122).
 */
class P4kImportFailureTextTest {

  private static final Path RESOURCES = Path.of("src", "main", "resources");

  private static final Path OPENAPI =
      Path.of("..", "backend", "src", "main", "resources", "api", "openapi.json");

  @NotNull
  static Stream<String> reasons() {
    JsonNode reasons =
        JsonMapper.shared()
            .readTree(OPENAPI.toFile())
            .at("/components/schemas/P4kImportJobDto/properties/failureReason/enum");
    List<String> codes =
        reasons.valueStream().filter(JsonNode::isString).map(JsonNode::asString).toList();
    assertThat(codes).contains("INTERRUPTED");
    return codes.stream();
  }

  @ParameterizedTest
  @MethodSource("reasons")
  void everyReasonHasItsTextInBothLanguages_onThePage(@NotNull String reason) throws IOException {
    String key = "admin.p4kImport.failure." + reason;

    assertThat(bundle("messages_de.properties").getProperty(key)).isNotBlank();
    assertThat(bundle("messages_en.properties").getProperty(key)).isNotBlank();
    assertThat(Files.readString(RESOURCES.resolve("templates/catalogue/admin/p4k-import.html")))
        .contains("'failure." + reason + "': /*[[#{" + key + "}]]*/");
  }

  @NotNull
  private static Properties bundle(@NotNull String name) throws IOException {
    Properties properties = new Properties();
    try (Reader reader = Files.newBufferedReader(RESOURCES.resolve(name), StandardCharsets.UTF_8)) {
      properties.load(reader);
    }
    return properties;
  }
}
