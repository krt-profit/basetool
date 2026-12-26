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

import de.greluc.krt.profit.basetool.backend.catalogue.api.P4kValueOrigin;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kGap;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kShipDto;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kShipFreight;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kShipFuel;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kShipInsurance;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kSourced;
import de.greluc.krt.profit.basetool.backend.kernel.StringNormalization;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Function;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import tools.jackson.databind.JsonNode;

/**
 * Joins {@code ships} with {@code projections.shipBaseFacts} by GUID into the catalogue's ships,
 * with the container sizes their cargo grids take; each stored value keeps the origin of the cell
 * it is read from (REQ-P4K-085).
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
   * @param freight the freight capacity
   */
  private record Cargo(
      @NotNull P4kSourced<Double> scu,
      @Nullable Boolean complete,
      @NotNull P4kShipFreight freight) {}

  /**
   * What a ship row needs once every dataset is read.
   *
   * @param texts the text tables
   * @param cargo the cargo facts by ship GUID
   * @param containerSizes the container sizes a ship's cargo grids take, by ship GUID
   * @param powerPools the ships' power pools
   */
  private record Built(
      @NotNull P4kReducedTexts texts,
      @NotNull Map<String, Cargo> cargo,
      @NotNull Function<String, P4kSourced<List<Double>>> containerSizes,
      @NotNull P4kReducedPowerPools powerPools) {}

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
        cargo.put(guid, cargo(row.get("cargo")));
      }
      return;
    }
    String guid = P4kReducedCells.text(row.get("guid"));
    String className = P4kReducedCells.text(row.get("className"));
    String recordPath = P4kReducedCells.text(row.get("recordPath"));
    P4kValueOrigin identityOrigin = P4kReducedCells.identityOrigin(row);
    P4kSourced<String> nameId = P4kReducedCells.sourcedText(row.get("name"));
    P4kSourced<String> descriptionId = P4kReducedCells.sourcedText(row.get("description"));
    P4kSourced<String> roleId = P4kReducedCells.sourcedText(row.get("role"));
    P4kSourced<String> careerId = P4kReducedCells.sourcedText(row.get("career"));
    P4kSourced<String> manufacturerGuid =
        P4kReducedCells.sourcedIn(
            row.get("vehicleManufacturer"), "manufacturer", P4kReducedCells::sourcedLink);
    P4kSourced<String> playability = P4kReducedCells.sourcedText(row.get("playability"));
    P4kSourced<String> variantOf = P4kReducedCells.sourcedLink(row.get("variantOf"));
    P4kSourced<Integer> crewSize = P4kReducedCells.sourcedInteger(row.get("crewSize"));
    P4kSourced<Double> mass = P4kReducedCells.sourcedNumber(row.get("mass"));
    P4kSourced<Double> hullHealth = P4kReducedCells.sourcedNumber(row.get("hullHealth"));
    P4kSourced<Integer> size = P4kReducedCells.sourcedInteger(row.get("size"));
    P4kSourced<String> vehicleKind = P4kReducedCells.sourcedText(row.get("vehicleKind"));
    P4kSourced<List<String>> itemPortTags = vehicleTags(row.get("itemPortTags"));
    P4kSourced<List<String>> requiredItemTags = vehicleTags(row.get("requiredItemTags"));
    P4kShipInsurance insurance = insurance(row.get("insurance"));
    ships.add(built -> {
      Cargo facts = guid == null ? null : built.cargo().get(guid);
      return new P4kShipDto(
          guid,
          className,
          recordPath,
          identityOrigin,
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
          itemPortTags,
          requiredItemTags,
          facts == null ? P4kSourced.absent() : facts.scu(),
          facts == null ? null : facts.complete(),
          facts == null ? P4kShipFreight.UNSTATED : facts.freight(),
          guid == null ? P4kSourced.absent() : built.containerSizes().apply(guid),
          built.powerPools().of(guid),
          insurance,
          P4kShipFuel.UNSTATED);
    });
  }

  /**
   * Reads the cargo facts of a ship.
   *
   * @param cargo the {@code cargo} object, or {@code null}
   * @return the facts; the capacity is as unreadable as whether it is complete
   */
  @NotNull
  private static Cargo cargo(@Nullable JsonNode cargo) {
    P4kSourced<Boolean> complete =
        P4kReducedCells.sourcedIn(cargo, "scuComplete", P4kReducedCells::sourcedBool);
    return new Cargo(
        complete.gap() == P4kGap.UNREADABLE
            ? P4kSourced.missing(P4kGap.UNREADABLE)
            : P4kReducedCells.sourcedIn(cargo, "scu", P4kReducedCells::sourcedNumber),
        complete.value(),
        freight(cargo));
  }

  /**
   * Reads the freight capacity, plain values that share one marker.
   *
   * @param cargo the {@code cargo} object, or {@code null}
   * @return the capacity, unstated while its total is incomplete and as missing as the statement
   *     whether it is
   */
  @NotNull
  private static P4kShipFreight freight(@Nullable JsonNode cargo) {
    P4kSourced<Boolean> complete = freightValue(cargo, "complete", P4kReducedCells::sourcedBool);
    P4kSourced<Double> scu = P4kSourced.absent();
    if (complete.value() == null) {
      scu = P4kSourced.missing(Objects.requireNonNullElse(complete.gap(), P4kGap.UNSTATED));
    } else if (complete.value()) {
      scu = freightValue(cargo, "scu", P4kReducedCells::sourcedNumber);
    }
    return new P4kShipFreight(scu, complete);
  }

  @NotNull
  private static <T> P4kSourced<T> freightValue(
      @Nullable JsonNode cargo,
      @NotNull String name,
      @NotNull Function<JsonNode, P4kSourced<T>> reader) {
    return P4kReducedCells.sourcedIn(
        cargo,
        "freight",
        freight ->
            P4kReducedCells.sourcedIn(
                freight,
                name,
                value -> P4kReducedCells.withOriginOf(reader.apply(value), freight)));
  }

  /**
   * Builds the catalogue's ships in the order of {@code ships}.
   *
   * @param texts the text tables
   * @param containerSizes the container sizes a ship's cargo grids take, by ship GUID
   * @param powerPools the ships' power pools
   * @return the ships
   */
  @NotNull
  List<P4kShipDto> build(
      @NotNull P4kReducedTexts texts,
      @NotNull Function<String, P4kSourced<List<Double>>> containerSizes,
      @NotNull P4kReducedPowerPools powerPools) {
    Built built = new Built(texts, cargo, containerSizes, powerPools);
    return ships.stream().map(ship -> ship.apply(built)).toList();
  }

  /**
   * Reads a vehicle tag cell (p4kx {@code itemPortTags} or {@code requiredItemTags}). A vehicle
   * that leaves the attribute out declares no tags.
   *
   * @param node the cell, or {@code null} for a catalogue without it
   * @return the tags in catalogue order without repeats, with the cell's origin; empty for an
   *     omitted attribute; the cell's gap when it holds no list or one with a tag the catalogue
   *     cannot read
   */
  @NotNull
  static P4kSourced<List<String>> vehicleTags(@Nullable JsonNode node) {
    if (P4kReducedCells.isAbsentCell(node)) {
      return P4kSourced.of(List.of(), P4kReducedCells.origin(node));
    }
    return P4kReducedLists.texts(node)
        .map(tags -> tags.stream().filter(tag -> !tag.isBlank()).distinct().toList());
  }

  /**
   * Reads the insurance cell of a ship.
   *
   * @param node the cell, or {@code null}
   * @return the facts, each with the strictest origin of the insurance's cells; the gap of a
   *     container that holds no object is that of its facts
   */
  @NotNull
  private static P4kShipInsurance insurance(@Nullable JsonNode node) {
    P4kValueOrigin origin = P4kReducedCells.strictest(node);
    return new P4kShipInsurance(
        P4kReducedCells.sourcedIn(node, "restoreOnClaim", P4kReducedCells::sourcedBool).and(origin),
        insuranceParameter(node, "shipEntityClassName", P4kReducedCells::sourcedText)
            .resolve(StringNormalization::blankToNull)
            .and(origin),
        insuranceParameter(node, "baseWaitTimeMinutes", P4kReducedCells::sourcedNumber).and(origin),
        insuranceParameter(node, "mandatoryWaitTimeMinutes", P4kReducedCells::sourcedNumber)
            .and(origin),
        insuranceParameter(node, "expediteFee", P4kReducedCells::sourcedWhole).and(origin));
  }

  @NotNull
  private static <T> P4kSourced<T> insuranceParameter(
      @Nullable JsonNode insurance,
      @NotNull String name,
      @NotNull Function<JsonNode, P4kSourced<T>> reader) {
    return P4kReducedCells.sourcedIn(
        insurance,
        "shipInsuranceParams",
        params -> P4kReducedCells.sourcedIn(params, name, reader));
  }
}
