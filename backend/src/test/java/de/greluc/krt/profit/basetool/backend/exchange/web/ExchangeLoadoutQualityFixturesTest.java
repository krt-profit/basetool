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

package de.greluc.krt.profit.basetool.backend.exchange.web;

import static org.assertj.core.api.Assertions.assertThat;

import de.greluc.krt.profit.basetool.backend.catalogue.api.BlueprintRecipePosition;
import de.greluc.krt.profit.basetool.backend.catalogue.api.BlueprintRecipePositionDto;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** Checks that published crafted qualities survive the loadout writer's recipe path conversion. */
class ExchangeLoadoutQualityFixturesTest {

  private static final Path EXAMPLES = Path.of("../docs/exchange/examples/v1");
  private static final JsonMapper JSON = JsonMapper.builder().build();

  @ParameterizedTest
  @ValueSource(strings = {"change-set--loadoutChangeSet", "loadout", "page--loadoutPage"})
  void validExamplesPreserveRecipePositions(@NotNull String resource) throws IOException {
    int checked = 0;
    try (var files =
        Files.newDirectoryStream(EXAMPLES.resolve(resource).resolve("valid"), "*.json")) {
      for (Path file : files) {
        JsonNode example = JSON.readTree(Files.readString(file));
        for (JsonNode qualities : example.findValues("qualities")) {
          for (JsonNode quality : qualities) {
            assertPositionRoundTrip(quality.required("position"), file);
            checked++;
          }
        }
      }
    }
    assertThat(checked).as("crafted qualities in %s", resource).isPositive();
  }

  private static void assertPositionRoundTrip(@NotNull JsonNode position, @NotNull Path file) {
    BlueprintRecipePosition stored =
        JSON.treeToValue(position, BlueprintRecipePositionDto.class).toPosition();
    assertThat(stored).as("%s in %s", position, file).isNotNull();
    JsonNode written = JSON.valueToTree(BlueprintRecipePositionDto.of(stored));
    assertThat(written).as("position in %s", file).isEqualTo(position);
  }
}
