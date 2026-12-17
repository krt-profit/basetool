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

import de.greluc.krt.profit.basetool.backend.catalogue.api.P4kValueOrigin;
import java.util.Map;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** The space a cargo item takes, read from its attachment (REQ-P4K-104). */
class P4kReducedCargoShapesTest {

  private static final JsonMapper MAPPER = JsonMapper.builder().build();

  /** The occupancy dimensions of a 32 SCU container, readable. */
  private static final String LONG_BOX = vector("2.5", "10", "2.5");

  private final P4kReducedItems items = new P4kReducedItems();

  @Test
  void aCargoItemsOccupancy_isReadAsItsShape() {
    items.accept(P4kReducedItems.DEFINITIONS, definition("a", standard("32", false), LONG_BOX));

    assertThat(items.cargoShapes())
        .containsExactly(
            Map.entry(
                new P4kCargoShape(32, new P4kCargoBox(2.5, 2.5, 10)), P4kValueOrigin.UNENCRYPTED));
  }

  @Test
  void aVolumeInHundredthsOfAnScu_isConvertedToScu() {
    items.accept(
        P4kReducedItems.DEFINITIONS,
        definition(
            "a",
            cell("{'kind':'centiCargoUnit','centiSCU':" + cell("3200", false) + "}", false),
            LONG_BOX));

    assertThat(items.cargoShapes().keySet()).extracting(P4kCargoShape::scu).containsExactly(32.0);
  }

  @Test
  void oneShapeStatedTwice_isOneShape_readableWhenEitherStatementIs() {
    items.accept(P4kReducedItems.DEFINITIONS, definition("a", standard("32", true), LONG_BOX));
    items.accept(P4kReducedItems.DEFINITIONS, definition("b", standard("32", false), LONG_BOX));

    assertThat(items.cargoShapes())
        .containsOnlyKeys(new P4kCargoShape(32, new P4kCargoBox(2.5, 2.5, 10)));
    assertThat(items.cargoShapes()).containsValue(P4kValueOrigin.UNENCRYPTED);
  }

  @Test
  void anItemWithoutAPositiveVolumeAndReadableDimensions_hasNoShape() {
    items.accept(P4kReducedItems.DEFINITIONS, definition("a", standard("0", false), LONG_BOX));
    items.accept(P4kReducedItems.DEFINITIONS, definition("b", standard("32", false), "null"));
    items.accept(
        P4kReducedItems.DEFINITIONS, definition("c", cell("{'kind':'base'}", false), LONG_BOX));
    items.accept(
        P4kReducedItems.DEFINITIONS,
        json("{'guid':" + cell("'d'", false) + ",'components':" + cell("[]", false) + "}"));

    assertThat(items.cargoShapes()).isEmpty();
  }

  /**
   * Writes an item definition whose attachment states an occupancy.
   *
   * @param guid the item's GUID
   * @param volume the volume cell's JSON, with single quotes
   * @param dimensions the dimension cell's JSON
   * @return the row
   */
  @NotNull
  private static JsonNode definition(
      @NotNull String guid, @NotNull String volume, @NotNull String dimensions) {
    String attachment =
        "{'kind':'attachment','value':"
            + cell(
                "{'inventoryOccupancyVolume':"
                    + volume
                    + ",'inventoryOccupancyDimensions':"
                    + dimensions
                    + "}",
                false)
            + "}";
    return json(
        "{'guid':"
            + cell("'" + guid + "'", false)
            + ",'components':"
            + cell("[" + attachment + "]", false)
            + "}");
  }

  /**
   * Writes a volume in SCU.
   *
   * @param amount the amount's JSON
   * @param encrypted whether the amount's cell has an encrypted source
   * @return the volume cell's JSON, with single quotes
   */
  @NotNull
  private static String standard(@NotNull String amount, boolean encrypted) {
    return cell(
        "{'kind':'standardCargoUnit','sourceType':"
            + cell("'SStandardCargoUnit'", false)
            + ",'standardCargoUnits':"
            + cell(amount, encrypted)
            + "}",
        false);
  }

  /**
   * Writes a vector cell.
   *
   * @param x the x extent's JSON
   * @param y the y extent's JSON
   * @param z the z extent's JSON
   * @return the cell's JSON, with single quotes
   */
  @NotNull
  private static String vector(@NotNull String x, @NotNull String y, @NotNull String z) {
    return cell(
        "{'x':" + cell(x, false) + ",'y':" + cell(y, false) + ",'z':" + cell(z, false) + "}",
        false);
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
