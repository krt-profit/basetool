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

import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kShipDto;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kShipInsurance;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kSourced;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import tools.jackson.databind.JsonNode;

/**
 * Joins {@code ships} with {@code projections.shipBaseFacts} by GUID into the catalogue's ships.
 */
final class P4kReducedShips {

  /** The ship list. */
  static final String SHIPS = "ships";

  /** The cargo facts per ship. */
  static final String BASE_FACTS = "projections.shipBaseFacts";

  /** The datasets this part reads. */
  static final Set<String> PATHS = Set.of(SHIPS, BASE_FACTS);

  /** The ships in catalogue order, each waiting for its cargo facts and texts. */
  private final List<Function<Built, P4kShipDto>> ships = new ArrayList<>();

  /** The cargo facts by ship GUID; the first row of a GUID counts. */
  private final Map<String, Cargo> cargo = new HashMap<>();

  /**
   * The cargo facts of one ship.
   *
   * @param scu the cargo capacity in SCU
   * @param complete whether the producer states the cargo total complete
   */
  private record Cargo(@Nullable Double scu, @Nullable Boolean complete) {}

  /**
   * What a ship row needs once every dataset is read.
   *
   * @param texts the text tables
   * @param cargo the cargo facts by ship GUID
   */
  private record Built(@NotNull P4kReducedTexts texts, @NotNull Map<String, Cargo> cargo) {}

  /**
   * Takes one row.
   *
   * @param path {@link #SHIPS} or {@link #BASE_FACTS}
   * @param row the row
   */
  void accept(@NotNull String path, @NotNull JsonNode row) {
    if (BASE_FACTS.equals(path)) {
      String guid = P4kReducedCells.text(row.get("shipGuid"));
      if (guid != null && !cargo.containsKey(guid)) {
        JsonNode facts = P4kReducedCells.field(row, "cargo");
        cargo.put(
            guid,
            new Cargo(
                P4kReducedCells.number(facts.get("scu")),
                P4kReducedCells.bool(facts.get("scuComplete"))));
      }
      return;
    }
    String guid = P4kReducedCells.text(row.get("guid"));
    String className = P4kReducedCells.text(row.get("className"));
    String recordPath = P4kReducedCells.text(row.get("recordPath"));
    P4kSourced<String> nameId = P4kReducedCells.sourcedText(row.get("name"));
    P4kSourced<String> descriptionId = P4kReducedCells.sourcedText(row.get("description"));
    P4kSourced<String> roleId = P4kReducedCells.sourcedText(row.get("role"));
    P4kSourced<String> careerId = P4kReducedCells.sourcedText(row.get("career"));
    String manufacturerGuid =
        P4kReducedCells.link(P4kReducedCells.field(row.get("vehicleManufacturer"), "manufacturer"));
    String playability = P4kReducedCells.text(row.get("playability"));
    String variantOf = P4kReducedCells.link(row.get("variantOf"));
    Integer crewSize = P4kReducedCells.integer(row.get("crewSize"));
    Double mass = P4kReducedCells.number(row.get("mass"));
    Double hullHealth = P4kReducedCells.number(row.get("hullHealth"));
    Integer size = P4kReducedCells.integer(row.get("size"));
    String vehicleKind = P4kReducedCells.text(row.get("vehicleKind"));
    P4kShipInsurance insurance = insurance(row.get("insurance"));
    ships.add(built -> {
      Cargo facts = guid == null ? null : built.cargo().get(guid);
      return new P4kShipDto(
          guid,
          className,
          recordPath,
          built.texts().resolve(nameId),
          built.texts().resolve(descriptionId),
          manufacturerGuid,
          playability,
          variantOf,
          built.texts().resolve(roleId),
          built.texts().resolve(careerId),
          crewSize,
          mass,
          hullHealth,
          size,
          vehicleKind,
          facts == null ? null : facts.scu(),
          facts == null ? null : facts.complete(),
          insurance);
    });
  }

  /**
   * Builds the catalogue's ships in the order of {@code ships}.
   *
   * @param texts the text tables
   * @return the ships
   */
  @NotNull
  List<P4kShipDto> build(@NotNull P4kReducedTexts texts) {
    Built built = new Built(texts, cargo);
    return ships.stream().map(ship -> ship.apply(built)).toList();
  }

  /**
   * Reads the insurance cell of a ship.
   *
   * @param node the cell, or {@code null}
   * @return the insurance, or {@code null} when the ship states none
   */
  @Nullable
  private static P4kShipInsurance insurance(@Nullable JsonNode node) {
    JsonNode insurance = P4kReducedCells.value(node);
    if (!insurance.isObject()) {
      return null;
    }
    JsonNode params = P4kReducedCells.field(insurance, "shipInsuranceParams");
    String entityClassName = P4kReducedCells.text(params.get("shipEntityClassName"));
    return new P4kShipInsurance(
        P4kReducedCells.bool(insurance.get("restoreOnClaim")),
        entityClassName == null || entityClassName.isEmpty() ? null : entityClassName,
        P4kReducedCells.number(params.get("baseWaitTimeMinutes")),
        P4kReducedCells.number(params.get("mandatoryWaitTimeMinutes")),
        P4kReducedCells.whole(params.get("expediteFee")));
  }
}
