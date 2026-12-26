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

package de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.reduced;

import static org.assertj.core.api.Assertions.assertThat;

import de.greluc.krt.profit.basetool.backend.catalogue.api.CargoGridValues;
import de.greluc.krt.profit.basetool.backend.catalogue.api.P4kValueOrigin;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kComponentValue;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kGap;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kSourced;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ObjectNode;

/** The container sizes a ship's cargo grids take (REQ-P4K-104). */
class P4kReducedCargoGridsTest {

  private static final JsonMapper MAPPER = JsonMapper.builder().build();

  /** The ship every mount belongs to. */
  private static final String SHIP = "11111111-2222-3333-4444-555555555555";

  /** The physical owner of every grid. */
  private static final String OWNER = "99999999-2222-3333-4444-555555555555";

  /** A 1 SCU container. */
  private static final P4kCargoShape ONE = shape(1, 1.25, 1.25, 1.25);

  /** A 2 SCU container. */
  private static final P4kCargoShape TWO = shape(2, 1.25, 2.5, 1.25);

  /** An 8 SCU container. */
  private static final P4kCargoShape EIGHT = shape(8, 2.5, 2.5, 2.5);

  /** The three containers, readable. */
  private static final P4kSourced<Map<P4kCargoShape, P4kValueOrigin>> SHAPES =
      new P4kSourced<>(
          Map.of(
              ONE, P4kValueOrigin.UNENCRYPTED,
              TWO, P4kValueOrigin.UNENCRYPTED,
              EIGHT, P4kValueOrigin.UNENCRYPTED),
          P4kValueOrigin.UNENCRYPTED);

  /** What a value nobody can read is replaced with. */
  private static final String UNREADABLE =
      "{'state':'unreadable','value':null,'containsEncryptedSource':null}";

  /** A grid with no lower limit beyond the 1 SCU container. */
  private static final String SMALLEST = vector(1.25, 1.25, 1.25, false);

  private final P4kReducedCargoGrids grids = new P4kReducedCargoGrids();

  @Test
  void theSizesOfEveryGrid_join_ascendingAndDistinct() {
    grids.accept(
        P4kReducedCargoGrids.FACILITIES,
        grid(1, SMALLEST, vector(1.25, 2.5, 1.25, false), vector(5, 5, 5, false), "false"));
    grids.accept(
        P4kReducedCargoGrids.FACILITIES,
        grid(2, SMALLEST, vector(2.5, 2.5, 2.5, false), vector(2.5, 2.5, 2.5, false), "false"));
    grids.accept(P4kReducedCargoGrids.MOUNTS, mounts(1, 2));

    assertThat(sizes())
        .isEqualTo(new P4kSourced<>(List.of(1.0, 2.0, 8.0), P4kValueOrigin.UNENCRYPTED));
  }

  @Test
  void aContainerLargerThanTheInterior_isRefused_inEveryOrientation() {
    grids.accept(
        P4kReducedCargoGrids.FACILITIES,
        grid(1, SMALLEST, vector(2.5, 2.5, 2.5, false), vector(1.25, 5, 5, false), "false"));
    grids.accept(P4kReducedCargoGrids.MOUNTS, mounts(1));

    assertThat(sizes().value()).containsExactly(1.0, 2.0);
  }

  @Test
  void aFacilityOfNoKind_andAMiningOnlyGrid_takeNoContainer() {
    grids.accept(
        P4kReducedCargoGrids.FACILITIES,
        json(
            "{'kind':null,'ownerGuid':"
                + cell("'" + OWNER + "'", false)
                + ",'componentOrdinal':"
                + cell("1", false)
                + "}"));
    grids.accept(
        P4kReducedCargoGrids.FACILITIES,
        grid(2, SMALLEST, vector(2.5, 2.5, 2.5, false), vector(5, 5, 5, false), "true"));
    grids.accept(P4kReducedCargoGrids.MOUNTS, mounts(1, 2));

    assertThat(sizes()).isEqualTo(new P4kSourced<>(List.of(), P4kValueOrigin.UNENCRYPTED));
  }

  @Test
  void aShipWithoutMounts_takesNoContainer() {
    assertThat(sizes().value()).isEmpty();
  }

  @Test
  void anAbsentMiningFlag_andAnAbsentLimit_leaveTheSizesUnstated() {
    String largest = vector(2.5, 2.5, 2.5, false);
    String interior = vector(5, 5, 5, false);

    for (JsonNode grid :
        List.of(
            grid(1, SMALLEST, largest, interior, null),
            grid(1, SMALLEST, "null", interior, "false"),
            grid(1, SMALLEST, largest, "null", "false"))) {
      assertThat(sizes(grid)).isEqualTo(P4kSourced.absent());
    }
  }

  @ParameterizedTest
  @ValueSource(
      strings = {
        "minPermittedItemSize",
        "maxPermittedItemSize",
        "interiorDimensions",
        "miningOnly",
        "capacity"
      })
  void aValueOfAGridInAnotherForm_isNamed_andOneItsRowLacksIsKept(@NotNull String field) {
    for (String wrong : List.of(UNREADABLE, "'krt'", "[true]", cell("'krt'", false))) {
      ObjectNode row = wholeGrid();
      if ("capacity".equals(field)) {
        row.putObject(field).set("scu", json(wrong));
      } else {
        row.set(field, json(wrong));
      }

      P4kComponentValue<CargoGridValues> grid = gridOf(row);

      assertThat(grid.unreadable()).as(wrong).isNotEmpty().allMatch(path -> path.startsWith(field));
      if (!"capacity".equals(field)) {
        assertThat(sizes(row)).as(wrong).isEqualTo(P4kSourced.missing(P4kGap.UNREADABLE));
      }
    }
    ObjectNode row = wholeGrid();
    row.remove(field);

    assertThat(gridOf(row).untold()).isTrue();
    assertThat(gridOf(row).unreadable()).isEmpty();
  }

  @Test
  void anAxisOfAnotherForm_isNamed_andKeepsTheSizes() {
    ObjectNode row = wholeGrid();
    ((ObjectNode) row.at("/interiorDimensions/value/y/value")).put("finite", "wide");

    assertThat(gridOf(row).unreadable())
        .isNotEmpty()
        .allMatch(path -> path.startsWith("interiorDimensions"));
    assertThat(sizes(row)).isEqualTo(P4kSourced.missing(P4kGap.UNREADABLE));
  }

  @Test
  void aGridWithoutASmallestPermittedSize_hasNoLowerLimit() {
    grids.accept(
        P4kReducedCargoGrids.FACILITIES,
        grid(1, "null", vector(2.5, 2.5, 2.5, false), vector(5, 5, 5, false), "false"));
    grids.accept(P4kReducedCargoGrids.MOUNTS, mounts(1));

    assertThat(sizes().value()).containsExactly(1.0, 2.0, 8.0);
  }

  @Test
  void aMountOfAnUnlistedFacility_leavesTheSizesUnknown() {
    grids.accept(P4kReducedCargoGrids.MOUNTS, mounts(7));

    assertThat(sizes()).isEqualTo(P4kSourced.missing(P4kGap.UNKNOWN));
  }

  @ParameterizedTest
  @CsvSource(
      delimiter = '|',
      quoteCharacter = '`',
      value = {
        "'kind':'facility' | UNKNOWN",
        "'kind':'facility','owner':null | UNKNOWN",
        "'kind':'facility','owner':5 | UNREADABLE",
        "'kind':'facility','owner':{'ownerGuid':5} | UNREADABLE"
      })
  void aMountWithoutAnOwner_leavesTheSizesUnknown_andOneThatCannotBeReadIsUnreadable(
      @NotNull String configuration, @NotNull P4kGap gap) {
    grids.accept(
        P4kReducedCargoGrids.MOUNTS,
        json(
            "{'shipGuid':"
                + cell("'" + SHIP + "'", false)
                + ",'configurations':[{"
                + configuration
                + "}]}"));

    assertThat(sizes()).isEqualTo(P4kSourced.missing(gap));
  }

  @Test
  void aPartialCatalogue_orOneWithoutContainers_leavesTheSizesUnknown() {
    grids.accept(
        P4kReducedCargoGrids.FACILITIES,
        grid(1, SMALLEST, vector(2.5, 2.5, 2.5, false), vector(5, 5, 5, false), "false"));
    grids.accept(P4kReducedCargoGrids.MOUNTS, mounts(1));

    assertThat(grids.containerSizes(SHIP, SHAPES, false))
        .isEqualTo(P4kSourced.missing(P4kGap.UNKNOWN));
    for (P4kGap gap : P4kGap.values()) {
      assertThat(grids.containerSizes(SHIP, P4kSourced.missing(gap), true))
          .isEqualTo(P4kSourced.missing(gap));
    }
  }

  @Test
  void anEncryptedGridCell_orAnEncryptedContainer_marksTheSizesEncrypted() {
    grids.accept(
        P4kReducedCargoGrids.FACILITIES,
        grid(1, SMALLEST, vector(2.5, 2.5, 2.5, true), vector(5, 5, 5, false), "false"));
    grids.accept(P4kReducedCargoGrids.MOUNTS, mounts(1));
    assertThat(sizes().origin()).isEqualTo(P4kValueOrigin.ENCRYPTED);

    P4kReducedCargoGrids readable = new P4kReducedCargoGrids();
    readable.accept(
        P4kReducedCargoGrids.FACILITIES,
        grid(1, SMALLEST, vector(2.5, 2.5, 2.5, false), vector(5, 5, 5, false), "false"));
    readable.accept(P4kReducedCargoGrids.MOUNTS, mounts(1));
    P4kSourced<Map<P4kCargoShape, P4kValueOrigin>> encrypted =
        new P4kSourced<>(Map.of(ONE, P4kValueOrigin.ENCRYPTED), P4kValueOrigin.UNENCRYPTED);
    assertThat(readable.containerSizes(SHIP, encrypted, true).origin())
        .isEqualTo(P4kValueOrigin.ENCRYPTED);
  }

  @Test
  void aGridItem_statesItsCapacityMiningFlagAndSizes() {
    grids.accept(
        P4kReducedCargoGrids.FACILITIES,
        withCapacity(
            grid(1, SMALLEST, vector(1.25, 2.5, 1.25, false), vector(5, 5, 5, false), "false"),
            cell(number(12), false)));

    assertThat(grids.grid(OWNER, SHAPES))
        .isEqualTo(
            new P4kComponentValue<>(
                new CargoGridValues(12.0, false, List.of(1.0, 2.0)),
                P4kValueOrigin.UNENCRYPTED,
                Set.of()));
    assertThat(grids.grid(SHIP, SHAPES)).isNull();
  }

  @Test
  void aMiningOnlyGridItem_takesNoContainer_andOneTheCatalogueCannotJudgeHasUnknownSizes() {
    grids.accept(
        P4kReducedCargoGrids.FACILITIES,
        withCapacity(
            grid(1, SMALLEST, vector(5, 5, 5, false), vector(5, 5, 5, false), "true"),
            cell(number(32), false)));
    assertThat(grids.grid(OWNER, SHAPES).value())
        .isEqualTo(new CargoGridValues(32.0, true, List.of()));

    P4kReducedCargoGrids unjudged = new P4kReducedCargoGrids();
    unjudged.accept(
        P4kReducedCargoGrids.FACILITIES,
        withCapacity(
            grid(1, SMALLEST, vector(5, 5, 5, false), vector(5, 5, 5, false), null),
            cell(number(32), true)));
    P4kComponentValue<CargoGridValues> grid = unjudged.grid(OWNER, SHAPES);
    assertThat(grid.value()).isEqualTo(new CargoGridValues(32.0, null, null));
    assertThat(grid.origin()).isEqualTo(P4kValueOrigin.ENCRYPTED);
  }

  @Test
  void aCapacityTheCatalogueCannotRead_isReported_andNeverZero() {
    grids.accept(
        P4kReducedCargoGrids.FACILITIES,
        withCapacity(
            grid(1, SMALLEST, vector(5, 5, 5, false), vector(5, 5, 5, false), "false"),
            UNREADABLE));

    P4kComponentValue<CargoGridValues> grid = grids.grid(OWNER, SHAPES);

    assertThat(grid.value()).isNull();
    assertThat(grid.unreadable()).containsExactly("capacity.scu");
  }

  @ParameterizedTest
  @ValueSource(strings = {"{'state':'unreadable','value':null}", "5", "'medBed'", ""})
  void aFacilityWhoseKindIsNotKnown_mayBeACargoGrid(@NotNull String kind) {
    JsonNode row =
        withCapacity(
            grid(1, SMALLEST, vector(5, 5, 5, false), vector(5, 5, 5, false), "false"),
            cell(number(12), false));
    setKind((ObjectNode) row, kind);
    grids.accept(P4kReducedCargoGrids.FACILITIES, row);
    grids.accept(P4kReducedCargoGrids.MOUNTS, mounts(1));

    P4kComponentValue<CargoGridValues> grid = grids.grid(OWNER, SHAPES);

    assertThat(grid.value()).isNull();
    assertThat(grid.unreadable()).containsExactly("kind");
    assertThat(sizes()).isEqualTo(P4kSourced.missing(P4kGap.UNREADABLE));
  }

  @ParameterizedTest
  @ValueSource(strings = {"{'state':'unreadable','value':null}", "5", "'turret'", ""})
  void aMountThatDoesNotSayItsKind_leavesTheSizesUnknown(@NotNull String kind) {
    JsonNode row = mounts();
    setKind((ObjectNode) row.get("configurations").get(0), kind);
    grids.accept(P4kReducedCargoGrids.MOUNTS, row);

    assertThat(sizes())
        .isEqualTo(P4kSourced.missing(kind.isEmpty() ? P4kGap.UNKNOWN : P4kGap.UNREADABLE));
  }

  @Test
  void aListOfMountsThatCannotBeRead_leavesTheSizesUnknown() {
    grids.accept(P4kReducedCargoGrids.MOUNTS, ((ObjectNode) mounts()).put("configurations", 5));

    assertThat(sizes()).isEqualTo(P4kSourced.missing(P4kGap.UNREADABLE));
  }

  /** Puts a kind into a row, or takes it away for an empty text. */
  private static void setKind(@NotNull ObjectNode row, @NotNull String kind) {
    if (kind.isEmpty()) {
      row.remove("kind");
    } else {
      row.set("kind", json(kind));
    }
  }

  /**
   * Adds a capacity to a grid row.
   *
   * @param row the row
   * @param scu the capacity cell's JSON, with single quotes
   * @return the row
   */
  @NotNull
  private static JsonNode withCapacity(@NotNull JsonNode row, @NotNull String scu) {
    ((ObjectNode) row).putObject("capacity").set("scu", json(scu));
    return row;
  }

  /**
   * Derives the ship's sizes from the three readable containers of a complete catalogue.
   *
   * @return the sizes
   */
  @NotNull
  private P4kSourced<List<Double>> sizes() {
    return grids.containerSizes(SHIP, SHAPES, true);
  }

  /** The sizes of the ship that mounts one grid. */
  @NotNull
  private static P4kSourced<List<Double>> sizes(@NotNull JsonNode grid) {
    P4kReducedCargoGrids single = new P4kReducedCargoGrids();
    single.accept(P4kReducedCargoGrids.FACILITIES, grid);
    single.accept(P4kReducedCargoGrids.MOUNTS, mounts(1));
    return single.containerSizes(SHIP, SHAPES, true);
  }

  /** What the item is as a cargo grid. */
  @NotNull
  private static P4kComponentValue<CargoGridValues> gridOf(@NotNull JsonNode row) {
    P4kReducedCargoGrids single = new P4kReducedCargoGrids();
    single.accept(P4kReducedCargoGrids.FACILITIES, row);
    return Objects.requireNonNull(single.grid(OWNER, SHAPES));
  }

  /** A grid that states each of its values. */
  @NotNull
  private static ObjectNode wholeGrid() {
    return (ObjectNode)
        withCapacity(
            grid(1, SMALLEST, vector(5, 5, 5, false), vector(5, 5, 5, false), "false"),
            cell(number(12), false));
  }

  /**
   * Builds a container shape.
   *
   * @param scu the volume in SCU
   * @param x the first extent
   * @param y the second extent
   * @param z the third extent
   * @return the shape
   */
  @NotNull
  private static P4kCargoShape shape(double scu, double x, double y, double z) {
    return new P4kCargoShape(scu, P4kCargoBox.read(json(vector(x, y, z, false))));
  }

  /**
   * Writes a cargo grid row of {@link #OWNER}.
   *
   * @param ordinal the grid component's ordinal
   * @param minimum the smallest permitted item size's JSON, with single quotes
   * @param maximum the largest permitted item size's JSON
   * @param interior the interior's JSON
   * @param miningOnly the mining flag's JSON, or {@code null} for an absent flag
   * @return the row
   */
  @NotNull
  private static JsonNode grid(
      int ordinal,
      @NotNull String minimum,
      @NotNull String maximum,
      @NotNull String interior,
      @Nullable String miningOnly) {
    String flag =
        miningOnly == null
            ? "{'state':'absent','value':null,'containsEncryptedSource':false}"
            : cell(miningOnly, false);
    return json(
        "{'kind':'cargoGrid','ownerGuid':"
            + cell("'" + OWNER + "'", false)
            + ",'componentOrdinal':"
            + cell(String.valueOf(ordinal), false)
            + ",'minPermittedItemSize':"
            + minimum
            + ",'maxPermittedItemSize':"
            + maximum
            + ",'interiorDimensions':"
            + interior
            + ",'miningOnly':"
            + flag
            + "}");
  }

  /**
   * Writes the facility mounts of {@link #SHIP}, each a grid of {@link #OWNER}.
   *
   * @param ordinals the mounted grids' component ordinals
   * @return the row
   */
  @NotNull
  private static JsonNode mounts(int... ordinals) {
    StringBuilder configurations = new StringBuilder();
    for (int ordinal : ordinals) {
      configurations
          .append(",{'kind':'facility','owner':{'ownerGuid':")
          .append(cell("'" + OWNER + "'", false))
          .append(",'componentOrdinal':")
          .append(cell(String.valueOf(ordinal), false))
          .append("}}");
    }
    return json(
        "{'shipGuid':"
            + cell("'" + SHIP + "'", false)
            + ",'configurations':[{'kind':'inventory'}"
            + configurations
            + "]}");
  }

  /**
   * Writes a vector cell whose axes are 32-bit floats.
   *
   * @param x the x extent
   * @param y the y extent
   * @param z the z extent
   * @param encrypted whether the x axis has an encrypted source
   * @return the cell's JSON, with single quotes
   */
  @NotNull
  private static String vector(double x, double y, double z, boolean encrypted) {
    return cell(
        "{'x':"
            + cell(number(x), encrypted)
            + ",'y':"
            + cell(number(y), false)
            + ",'z':"
            + cell(number(z), false)
            + "}",
        false);
  }

  /**
   * Writes a 32-bit float.
   *
   * @param value the value
   * @return the typed number's JSON, with single quotes
   */
  @NotNull
  private static String number(double value) {
    return "{'type':'f32','finite':" + value + "}";
  }

  /**
   * Wraps a value in a present sourced cell.
   *
   * @param value the value's JSON, with single quotes
   * @param encrypted whether the cell has an encrypted source
   * @return the cell's JSON, with single quotes
   */
  @NotNull
  private static String cell(@NotNull String value, boolean encrypted) {
    return "{'state':'present','value':" + value + ",'containsEncryptedSource':" + encrypted + "}";
  }

  /**
   * Parses JSON written with single quotes.
   *
   * @param text the JSON with single quotes for double quotes
   * @return the tree
   */
  @NotNull
  private static JsonNode json(@NotNull String text) {
    return MAPPER.readTree(text.replace('\'', '"'));
  }
}
