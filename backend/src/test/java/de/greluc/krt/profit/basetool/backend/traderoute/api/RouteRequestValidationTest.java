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

package de.greluc.krt.profit.basetool.backend.traderoute.api;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;

import de.greluc.krt.profit.basetool.backend.travel.api.DriveSource;
import de.greluc.krt.profit.basetool.backend.travel.api.QuantumDrive;
import de.greluc.krt.profit.basetool.backend.travel.api.RouteAvoidances;
import jakarta.validation.ConstraintViolation;
import jakarta.validation.Validation;
import jakarta.validation.Validator;
import java.lang.reflect.RecordComponent;
import java.time.Duration;
import java.util.Arrays;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** The shape a route request must have, read from the wire (REQ-TRADE-017 to REQ-TRADE-027). */
class RouteRequestValidationTest {

  private static final String ID = "3f1c2f3e-6a53-4c1a-9d0e-1b2c3d4e5f60";
  private static final String OTHER = "7c9e6679-7425-40de-944b-e07fc1f90ae7";
  private static final String SHIP = "{\"shipTypeId\":\"" + ID + "\"}";

  private final Validator validator = Validation.buildDefaultValidatorFactory().getValidator();
  private final JsonMapper json =
      JsonMapper.builder()
          .configure(DeserializationFeature.FAIL_ON_NULL_FOR_PRIMITIVES, false)
          .build();

  @Test
  @DisplayName("a request of only a ship list reads as a fresh form")
  void aShipListAloneReadsAsAFreshForm() {
    RouteRequest request = read("");

    assertThat(violations(request)).isEmpty();
    assertThat(request.maxStops()).isNull();
    assertThat(request.roundTrip()).isFalse();
    assertThat(request.objective()).isNull();
    assertThat(request.plannedRuns()).isOne();
    assertThat(request.safetyMarginPercent()).isEqualTo(5);
    assertThat(request.timeLimitMinutes()).isNull();
    assertThat(request.minimumProfit()).isNull();
    assertThat(request.forcedTerminalIds()).isEmpty();
    assertThat(request.excludedTerminalIds()).isEmpty();
    assertThat(request.places()).isEqualTo(RoutePlaceFilters.DEFAULT);
    assertThat(request.commodities()).isEqualTo(RouteCommodityFilters.DEFAULT);
    assertThat(request.commodities().maxDistinctCommodities()).isEqualTo(3);
    assertThat(request.offers()).isEqualTo(RouteOfferFilters.DEFAULT);
    assertThat(request.avoided()).isEqualTo(RouteAvoidances.DEFAULT);
    RouteShipEntry ship = request.ships().getFirst();
    assertThat(ship.ships()).isOne();
    assertThat(ship.reservedScu()).isZero();
    assertThat(ship.startingCapital()).isNull();
  }

  @Test
  @DisplayName("a stored commodity filter without the count keeps the hold unrestricted")
  void aFilterWithoutTheCountKeepsTheHoldUnrestricted() {
    RouteRequest request = read("\"places\":{},\"commodities\":{},\"offers\":{}");

    assertThat(request.places()).isEqualTo(RoutePlaceFilters.DEFAULT);
    assertThat(request.places().locationKinds()).containsExactlyInAnyOrder(LocationKind.values());
    assertThat(request.places().loadingModes()).containsExactlyInAnyOrder(LoadingMode.values());
    assertThat(request.places().monitoring()).isEqualTo(MonitoringFilter.ANY);
    assertThat(request.commodities()).isEqualTo(RouteCommodityFilters.UNLIMITED);
    assertThat(request.commodities().maxDistinctCommodities()).isZero();
    assertThat(request.offers()).isEqualTo(RouteOfferFilters.DEFAULT);
  }

  @ParameterizedTest
  @ValueSource(ints = {0, 1, 3, 10, Integer.MAX_VALUE})
  void theCommodityLimitSurvivesSavingAndReading(int limit) {
    RouteRequest request = read("\"commodities\":{\"maxDistinctCommodities\":" + limit + "}");
    assertThat(violations(request)).isEmpty();
    assertThat(
            json.readValue(json.writeValueAsBytes(request), RouteRequest.class)
                .commodities()
                .maxDistinctCommodities())
        .isEqualTo(limit);
  }

  @ParameterizedTest
  @ValueSource(strings = {"-1", "0.5", "1.0000000000000000001", "2147483648", "\"3\"", "true"})
  void theCommodityLimitMustBeANonnegativeInteger(String limit) {
    assertThat(isRefused("\"commodities\":{\"maxDistinctCommodities\":" + limit + "}")).isTrue();
  }

  @ParameterizedTest
  @ValueSource(
      strings = {
        "\"maxStops\":2",
        "\"plannedRuns\":100",
        "\"safetyMarginPercent\":0",
        "\"safetyMarginPercent\":25",
        "\"safetyMarginPercent\":5.0",
        "\"avoided\":{}",
        "\"avoided\":{\"starSystemIds\":[\"" + ID + "\"]}",
        "\"avoided\":{\"connections\":[{\"gatewayOrbitId\":\""
            + ID
            + "\","
            + "\"otherGatewayOrbitId\":\""
            + OTHER
            + "\"}]}",
        "\"roundTrip\":true,\"startTerminalId\":\"" + ID + "\"",
        "\"startTerminalId\":\"" + ID + "\",\"endTerminalId\":\"" + OTHER + "\"",
        "\"objective\":\"MAX_PROFIT\"",
        "\"objective\":\"MAX_PROFIT\",\"timeLimitMinutes\":90",
        "\"objective\":\"FASTEST\",\"minimumProfit\":1",
        "\"offers\":{\"maxDanger\":4.5,\"maxBugs\":1,\"minAvailabilityPercent\":90}"
      })
  @DisplayName("every shape a form can send is accepted")
  void aFormsShapesAreAccepted(String fields) {
    assertThat(violations(read(fields))).isEmpty();
  }

  @ParameterizedTest
  @ValueSource(
      strings = {
        "\"maxStops\":1",
        "\"avoided\":{\"starSystemIds\":[null]}",
        "\"avoided\":{\"connections\":[null]}",
        "\"avoided\":{\"connections\":[{\"gatewayOrbitId\":\"" + ID + "\"}]}",
        "\"roundTrip\":true,\"endTerminalId\":\"" + ID + "\"",
        "\"startTerminalId\":\"" + ID + "\",\"endTerminalId\":\"" + ID + "\"",
        "\"plannedRuns\":0",
        "\"plannedRuns\":101",
        "\"safetyMarginPercent\":-1",
        "\"safetyMarginPercent\":26",
        "\"timeLimitMinutes\":90",
        "\"objective\":\"FASTEST\"",
        "\"objective\":\"FASTEST\",\"minimumProfit\":0",
        "\"objective\":\"FASTEST\",\"minimumProfit\":1,\"timeLimitMinutes\":90",
        "\"objective\":\"MAX_PROFIT\",\"timeLimitMinutes\":0",
        "\"objective\":\"MAX_PROFIT\",\"minimumProfit\":1",
        "\"timeLimitMinutes\":90",
        "\"minimumProfit\":1",
        "\"places\":{\"locationKinds\":[]}",
        "\"places\":{\"loadingModes\":[]}",
        "\"places\":{\"starSystemIds\":[null]}",
        "\"forcedTerminalIds\":[null]",
        "\"commodities\":{\"includedIds\":[null]}",
        "\"offers\":{\"maxDanger\":0.5}",
        "\"offers\":{\"maxDanger\":5}",
        "\"offers\":{\"maxBugs\":2.3}",
        "\"offers\":{\"minAvailabilityPercent\":0}",
        "\"offers\":{\"minAvailabilityPercent\":100}",
        "\"offers\":{\"minAvailabilityPercent\":45}"
      })
  @DisplayName("a contradictory or out-of-range request is refused")
  void aContradictoryRequestIsRefused(String fields) {
    assertThat(violations(read(fields))).isNotEmpty();
  }

  @ParameterizedTest
  @ValueSource(
      strings = {
        "[" + SHIP + "]",
        "[{\"shipTypeId\":\"" + ID + "\",\"count\":10}]",
        "[{\"shipTypeId\":\"" + ID + "\",\"count\":9}," + SHIP + "]",
        "[{\"hangarShipId\":\"" + ID + "\",\"reservedScu\":5,\"startingCapital\":0}]",
        "[{\"hangarShipId\":\"" + ID + "\"},{\"hangarShipId\":\"" + OTHER + "\"}]",
        "[{\"hangarShipId\":\"" + ID + "\",\"loadout\":{\"kind\":\"DEFAULT\"}}]",
        "[{\"hangarShipId\":\""
            + ID
            + "\",\"loadout\":{\"kind\":\"STORED\",\"loadoutId\":\""
            + OTHER
            + "\"}}]"
      })
  @DisplayName("one to ten ships, of a type or from the hangar, are accepted")
  void oneToTenShipsAreAccepted(String ships) {
    assertThat(violations(readShips(ships))).isEmpty();
  }

  @ParameterizedTest
  @ValueSource(
      strings = {
        "null",
        "[]",
        "[null]",
        "[{\"shipTypeId\":\"" + ID + "\",\"count\":11}]",
        "[{\"shipTypeId\":\"" + ID + "\",\"count\":10}," + SHIP + "]",
        "[{\"shipTypeId\":\"" + ID + "\",\"count\":0}]",
        "[{}]",
        "[{\"shipTypeId\":\"" + ID + "\",\"hangarShipId\":\"" + ID + "\"}]",
        "[{\"hangarShipId\":\"" + ID + "\",\"count\":2}]",
        "[{\"shipTypeId\":\"" + ID + "\",\"reservedScu\":-1}]",
        "[{\"shipTypeId\":\"" + ID + "\",\"startingCapital\":-1}]",
        "[{\"hangarShipId\":\"" + ID + "\"},{\"hangarShipId\":\"" + ID + "\"}]",
        "[{\"shipTypeId\":\"" + ID + "\",\"loadout\":{\"kind\":\"ACTIVE\"}}]",
        "[{\"hangarShipId\":\"" + ID + "\",\"loadout\":{}}]",
        "[{\"hangarShipId\":\"" + ID + "\",\"loadout\":{\"kind\":\"STORED\"}}]",
        "[{\"hangarShipId\":\""
            + ID
            + "\",\"loadout\":{\"kind\":\"ACTIVE\",\"loadoutId\":\""
            + OTHER
            + "\"}}]"
      })
  @DisplayName("no ship, more than ten, or an entry that names no single source is refused")
  void anInvalidShipListIsRefused(String ships) {
    assertThat(violations(readShips(ships))).isNotEmpty();
  }

  @ParameterizedTest
  @CsvSource({
    "72,300000,1,30,true",
    "0,300000,1,30,true",
    "-1,300000,1,30,false",
    "200001,300000,1,30,false",
    "72,999,1,30,false",
    "72,1e300,1,30,false",
    "72,300000,0.5,30,false",
    "72,300000,1e300,30,false",
    "72,300000,1,3601,false"
  })
  @DisplayName("explicit values of a ship type are accepted within bounds that keep times finite")
  void explicitValuesAreBounded(
      int scu, double speed, double acceleration, double spoolUp, boolean accepted) {
    QuantumDrive drive = new QuantumDrive(speed, 10, acceleration, acceleration, spoolUp, 5);
    RouteShipValues values =
        new RouteShipValues(
            scu,
            List.of(1, 32),
            false,
            new RouteShipDrive(null, DriveSource.LOADOUT, true, Set.of(), drive, null));

    assertThat(validator.validate(entry(ID, null, values)).isEmpty()).isEqualTo(accepted);
  }

  @Test
  @DisplayName("a hangar ship brings no explicit values, and a box is 1 to 32 SCU")
  void misplacedOrImpossibleValuesAreRefused() {
    RouteShipValues values = new RouteShipValues(72, List.of(), false, null);

    assertThat(validator.validate(entry(ID, null, values))).isEmpty();
    assertThat(validator.validate(entry(null, ID, values))).isNotEmpty();
    assertThat(
            validator.validate(entry(ID, null, new RouteShipValues(72, List.of(33), false, null))))
        .isNotEmpty();
  }

  private static RouteShipEntry entry(
      @Nullable String type, @Nullable String hangarShip, RouteShipValues values) {
    return new RouteShipEntry(
        type == null ? null : UUID.fromString(type),
        null,
        hangarShip == null ? null : UUID.fromString(hangarShip),
        null,
        0,
        null,
        null,
        values);
  }

  @ParameterizedTest
  @ValueSource(
      strings = {
        "\"offers\":{\"maxDanger\":%s}",
        "\"offers\":{\"maxBugs\":%s}",
        "\"offers\":{\"minAvailabilityPercent\":%s}",
        "\"maxStops\":%s",
        "\"safetyMarginPercent\":%s",
        "\"commodities\":{\"maxDistinctCommodities\":%s}",
        "\"objective\":\"MAX_PROFIT\",\"timeLimitMinutes\":%s",
        "\"objective\":\"FASTEST\",\"minimumProfit\":%s",
        "\"ships\":[{\"shipTypeId\":\"" + ID + "\",\"count\":%s}]",
        "\"ships\":[{\"shipTypeId\":\"" + ID + "\",\"reservedScu\":%s}]",
        "\"ships\":[{\"shipTypeId\":\"" + ID + "\",\"startingCapital\":%s}]"
      })
  @DisplayName("a number with a huge exponent is refused at once, whichever field holds it")
  void aHugeExponentIsRefusedAtOnce(String field) {
    assertThat(violations(read(""))).isEmpty();

    assertThat(
            assertTimeoutPreemptively(
                Duration.ofSeconds(5), () -> isRefused(field.formatted("1e100000000"))))
        .isTrue();
    assertThat(
            assertTimeoutPreemptively(
                Duration.ofSeconds(5), () -> isRefused(field.formatted("-1e100000000"))))
        .isTrue();
  }

  @ParameterizedTest
  @ValueSource(strings = {"-0.5", "4.5", "25.9"})
  void aFractionalSafetyMarginIsRefused(String margin) {
    assertThat(isRefused("\"safetyMarginPercent\":" + margin)).isTrue();
  }

  @Test
  @DisplayName("a request is written with its own fields only and reads back equal")
  void aRequestSurvivesARoundTrip() {
    RouteRequest request =
        readShips(
            "[{\"shipTypeId\":\"%1$s\",\"count\":2,\"quantumDriveId\":\"%2$s\",\"reservedScu\":4},{\"hangarShipId\":\"%2$s\",\"startingCapital\":7}],\"maxStops\":4,\"startTerminalId\":\"%1$s\",\"endTerminalId\":\"%2$s\",\"objective\":\"FASTEST\",\"minimumProfit\":9,\"forcedTerminalIds\":[\"%1$s\"],\"excludedTerminalIds\":[\"%2$s\"],\"offers\":{\"maxDanger\":2.5,\"minAvailabilityPercent\":40}"
                .formatted(ID, OTHER));

    String written = json.writeValueAsString(request);

    assertThat(json.readValue(written, RouteRequest.class)).isEqualTo(request);
    JsonNode tree = json.readTree(written);
    hasOnlyTheFieldsOf(RouteRequest.class, tree);
    hasOnlyTheFieldsOf(RouteShipEntry.class, tree.get("ships").get(0));
    hasOnlyTheFieldsOf(RoutePlaceFilters.class, tree.get("places"));
    hasOnlyTheFieldsOf(RouteCommodityFilters.class, tree.get("commodities"));
    hasOnlyTheFieldsOf(RouteOfferFilters.class, tree.get("offers"));
  }

  private static void hasOnlyTheFieldsOf(Class<? extends Record> type, JsonNode written) {
    assertThat(written.propertyNames())
        .containsExactlyInAnyOrderElementsOf(
            Arrays.stream(type.getRecordComponents()).map(RecordComponent::getName).toList());
  }

  private boolean isRefused(String field) {
    try {
      return !violations(
              field.startsWith("\"ships\"")
                  ? json.readValue("{" + field + "}", RouteRequest.class)
                  : read(field))
          .isEmpty();
    } catch (JacksonException _) {
      return true;
    }
  }

  private Set<ConstraintViolation<RouteRequest>> violations(RouteRequest request) {
    return validator.validate(request);
  }

  private RouteRequest read(String fields) {
    return json.readValue(
        "{\"ships\":[" + SHIP + "]" + (fields.isEmpty() ? "" : "," + fields) + "}",
        RouteRequest.class);
  }

  private RouteRequest readShips(String ships) {
    return json.readValue("{\"ships\":" + ships + "}", RouteRequest.class);
  }
}
