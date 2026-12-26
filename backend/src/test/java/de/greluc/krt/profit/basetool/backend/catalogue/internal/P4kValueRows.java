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

package de.greluc.krt.profit.basetool.backend.catalogue.internal;

import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kCells;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import tools.jackson.databind.node.ObjectNode;

/** Writes the component rows a ship part takes its calculated values from. */
final class P4kValueRows {

  private P4kValueRows() {}

  /**
   * Writes the turret component of an item.
   *
   * @param owner the item
   * @param vehiclePilot the cell that says whether the pilot can fire it
   * @return the row
   */
  @NotNull
  static ObjectNode turret(@NotNull UUID owner, @NotNull String vehiclePilot) {
    return P4kCells.component(owner.toString(), 0, "allowVehiclePilot", vehiclePilot);
  }

  /**
   * Writes the explosive of a missile with physical and energy damage alone.
   *
   * @param owner the missile
   * @return the row
   */
  @NotNull
  static ObjectNode missile(@NotNull UUID owner) {
    return missile(owner, P4kCells.ABSENT);
  }

  /**
   * Writes the explosive of a missile with 100 physical and no energy damage.
   *
   * @param owner the missile
   * @param others the cell of every other damage type
   * @return the row
   */
  @NotNull
  static ObjectNode missile(@NotNull UUID owner, @NotNull String others) {
    return explosive(owner, "missile", P4kCells.number(100), others);
  }

  /**
   * Writes the explosive of a bomb without any but physical damage.
   *
   * @param owner the bomb
   * @param physical the cell of its physical damage
   * @return the row
   */
  @NotNull
  static ObjectNode bomb(@NotNull UUID owner, @NotNull String physical) {
    return explosive(owner, "bomb", physical, P4kCells.number(0));
  }

  @NotNull
  private static ObjectNode explosive(
      @NotNull UUID owner, @NotNull String kind, @NotNull String physical, @NotNull String others) {
    String damage =
        P4kCells.object(
            "physical",
            physical,
            "energy",
            P4kCells.number(0),
            "distortion",
            others,
            "thermal",
            others,
            "biochemical",
            others,
            "stun",
            others);
    String explosion =
        P4kCells.object(
            "damage",
            P4kCells.cell(P4kCells.object("type", "\"info\"", "value", damage)),
            "minRadius",
            P4kCells.number(2),
            "maxRadius",
            P4kCells.number(3.5));
    return P4kCells.component(
        owner.toString(),
        1,
        "configuration",
        P4kCells.cell(
            P4kCells.object(
                "type",
                '"' + kind + '"',
                "value",
                P4kCells.object("explosionParams", P4kCells.cell(explosion)))));
  }

  /**
   * Writes the resource component of an item that generates 20 power segments and has a signature
   * of 700.
   *
   * @param owner the item
   * @return the row
   */
  @NotNull
  static ObjectNode generator(@NotNull UUID owner) {
    String amount =
        P4kCells.object("kind", "\"powerSegmentResourceUnit\"", "units", P4kCells.cell("20"));
    String delta =
        P4kCells.object(
            "kind",
            "\"generation\"",
            "generation",
            P4kCells.cell(
                P4kCells.object(
                    "resource",
                    P4kCells.text("Power"),
                    "resourceAmountPerSecond",
                    P4kCells.cell(amount))));
    String signature = P4kCells.cell(P4kCells.object("nominalSignature", P4kCells.number(700)));
    String state =
        P4kCells.object(
            "name",
            P4kCells.text("Online"),
            "deltas",
            P4kCells.cell("[" + delta + "]"),
            "signatureParams",
            P4kCells.cell(P4kCells.object("EMSignature", signature, "IRSignature", signature)));
    return P4kCells.component(owner.toString(), 0, "states", P4kCells.cell("[" + state + "]"));
  }

  /**
   * Writes the resource component of an item that draws power while idle and has no online state.
   *
   * @param owner the item
   * @return the row
   */
  @NotNull
  static ObjectNode idleConsumer(@NotNull UUID owner) {
    String amount =
        P4kCells.object("kind", "\"powerSegmentResourceUnit\"", "units", P4kCells.cell("1"));
    String consumed =
        P4kCells.object(
            "resource", P4kCells.text("Power"), "resourceAmountPerSecond", P4kCells.cell(amount));
    String delta =
        P4kCells.object("kind", "\"consumption\"", "consumption", P4kCells.cell(consumed));
    String state =
        P4kCells.object("name", P4kCells.text("Idle"), "deltas", P4kCells.cell("[" + delta + "]"));
    return P4kCells.component(owner.toString(), 0, "states", P4kCells.cell("[" + state + "]"));
  }

  /**
   * Writes the flight controller of an item.
   *
   * @param owner the item
   * @return the row
   */
  @NotNull
  static ObjectNode controller(@NotNull UUID owner) {
    String rates =
        P4kCells.object(
            "x", P4kCells.number(38), "y", P4kCells.number(110), "z", P4kCells.number(32));
    return P4kCells.component(
        owner.toString(),
        4,
        "scmSpeed",
        P4kCells.number(212),
        "maxSpeed",
        P4kCells.number(1200),
        "boostSpeedForward",
        P4kCells.number(450),
        "boostSpeedBackward",
        P4kCells.number(240),
        "maxAngularVelocity",
        P4kCells.cell(rates));
  }

  /**
   * Adds a cargo grid component to an item.
   *
   * @param root the catalogue
   * @param owner the item
   * @param capacity the capacity's cell
   * @param miningOnly the mining flag's cell
   */
  static void grid(
      @NotNull ObjectNode root,
      @NotNull UUID owner,
      @NotNull String capacity,
      @NotNull String miningOnly) {
    P4kReducedRecords.rows(root, P4kReducedRecords.FACILITIES)
        .add(
            P4kCells.component(
                owner.toString(),
                1,
                "kind",
                "\"cargoGrid\"",
                "capacity",
                P4kCells.object("scu", capacity, "status", "\"available\""),
                "minPermittedItemSize",
                "null",
                "maxPermittedItemSize",
                "null",
                "interiorDimensions",
                "null",
                "miningOnly",
                miningOnly));
  }
}
