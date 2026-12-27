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

package de.greluc.krt.profit.basetool.backend.blueprint.internal.quality;

import static org.assertj.core.api.Assertions.assertThat;

import de.greluc.krt.profit.basetool.backend.catalogue.api.BlueprintCostRoot;
import de.greluc.krt.profit.basetool.backend.catalogue.api.BlueprintModifierValueKind;
import de.greluc.krt.profit.basetool.backend.catalogue.api.BlueprintRecipePosition;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * One vendored file of p4kx's conformance vectors, mapped onto the types of the quality formula.
 *
 * @param document the file
 */
public record CombatQualityVectors(@NotNull JsonNode document) {

  private static final String FOLDER = "/p4k/";

  /**
   * Reads a vector file.
   *
   * @param file the file's name
   * @return the vectors
   */
  @NotNull
  public static CombatQualityVectors read(@NotNull String file) {
    try (InputStream in = CombatQualityVectors.class.getResourceAsStream(FOLDER + file)) {
      return new CombatQualityVectors(
          JsonMapper.builder().build().readTree(Objects.requireNonNull(in, file)));
    } catch (IOException e) {
      throw new UncheckedIOException(e);
    }
  }

  /**
   * Builds the recipe of a part: every slot is an active position, its modifiers in slot and
   * authored order, each bound to the target its property maps to.
   *
   * @param part the part
   * @return the recipe
   */
  @NotNull
  public QualityRecipe recipe(@NotNull JsonNode part) {
    Map<String, String> targets = new HashMap<>();
    for (JsonNode mapping : document.path("propertyMappings")) {
      targets.put(mapping.path("propertyId").stringValue(), mapping.path("target").stringValue());
    }
    int tier = part.path("tierIndex").intValue();
    Set<BlueprintRecipePosition> positions = new HashSet<>();
    List<QualityContribution> contributions = new ArrayList<>();
    for (JsonNode slot : part.path("slots")) {
      BlueprintRecipePosition position = position(tier, slot.path("slotPath"));
      positions.add(position);
      for (JsonNode modifier : slot.path("modifiers")) {
        String property = modifier.path("propertyId").stringValue();
        contributions.add(
            new QualityContribution(
                position,
                property,
                Objects.requireNonNull(targets.get(property), property),
                BlueprintModifierValueKind.valueOf(modifier.path("valueKind").stringValue()),
                curve(modifier)));
      }
    }
    return new QualityRecipe(positions, contributions, Set.of());
  }

  /**
   * Builds a modifier's curve from its segments or band.
   *
   * @param modifier the modifier
   * @return the curve
   */
  @NotNull
  private static QualityCurve curve(@NotNull JsonNode modifier) {
    List<CurveSegment> segments = new ArrayList<>();
    for (JsonNode segment : modifier.path("segments")) {
      segments.add(segment(segment));
    }
    JsonNode band = modifier.path("band");
    return new QualityCurve(
        "step".equals(modifier.path("rangeType").stringValue()),
        segments,
        band.isMissingNode() ? null : segment(band));
  }

  /**
   * Builds a segment from its authored endpoints.
   *
   * @param node the segment or band
   * @return the segment
   */
  @NotNull
  private static CurveSegment segment(@NotNull JsonNode node) {
    return CurveSegment.authored(
        number(node.path("a")),
        number(node.path("b")),
        number(node.path("start")),
        number(node.path("end")));
  }

  /**
   * Reads quality entries of a part.
   *
   * @param part the part
   * @param stated the entries' nodes
   * @return the entries, empty when none is stated
   */
  @NotNull
  public static List<QualityEntry> qualities(@NotNull JsonNode part, @NotNull JsonNode stated) {
    List<QualityEntry> entries = new ArrayList<>();
    for (JsonNode entry : stated) {
      assertThat(entry.path("blueprintGuid").stringValue())
          .isEqualTo(part.path("blueprintGuid").stringValue());
      entries.add(
          new QualityEntry(
              position(entry.path("tierIndex").intValue(), entry.path("slotPath")),
              entry.path("quality").doubleValue()));
    }
    return entries;
  }

  /**
   * Builds a position from a vector slot path.
   *
   * @param tier the tier index
   * @param path the slot path
   * @return the position
   */
  @NotNull
  private static BlueprintRecipePosition position(int tier, @NotNull JsonNode path) {
    JsonNode root = path.get(0);
    boolean optional = "optional".equals(root.path("type").stringValue());
    List<Integer> options = new ArrayList<>();
    for (int i = 1; i < path.size(); i++) {
      options.add(path.get(i).path("index").intValue());
    }
    return new BlueprintRecipePosition(
        tier,
        optional ? BlueprintCostRoot.OPTIONAL : BlueprintCostRoot.MANDATORY,
        optional ? root.path("index").intValue() : null,
        options);
  }

  /**
   * Compares damage per channel.
   *
   * @param expected the expected values by channel
   * @param actual the actual values
   */
  public void assertChannels(@NotNull JsonNode expected, @NotNull Map<String, Double> actual) {
    assertThat(actual.keySet()).containsExactlyInAnyOrderElementsOf(expected.propertyNames());
    actual.forEach((channel, value) -> assertClose(expected.path(channel), value));
  }

  /**
   * Compares a value with the vectors' tolerance, the larger of the absolute and relative limit.
   *
   * @param expected the expected value, JSON {@code null} for none
   * @param actual the actual value
   */
  public void assertClose(@NotNull JsonNode expected, @Nullable Double actual) {
    if (expected.isNull() || expected.isMissingNode()) {
      assertThat(actual).isNull();
      return;
    }
    double want = expected.doubleValue();
    double got = Objects.requireNonNull(actual, () -> "no value, expected " + want);
    JsonNode tolerance = document.path("tolerance");
    double limit =
        Math.max(
            tolerance.path("absolute").doubleValue(),
            tolerance.path("relative").doubleValue() * Math.abs(want));
    assertThat(Math.abs(got - want)).as("%s vs %s", got, want).isLessThanOrEqualTo(limit);
  }

  /**
   * Reads a number that may be absent.
   *
   * @param node the node
   * @return the number, or {@code null} for JSON {@code null} and a missing node
   */
  @Nullable
  public static Double number(@NotNull JsonNode node) {
    return node.isNumber() ? node.doubleValue() : null;
  }
}
