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

package de.greluc.krt.profit.basetool.backend.traderoute.internal.engine;

import static org.assertj.core.api.Assertions.assertThat;

import de.greluc.krt.profit.basetool.backend.traderoute.api.LoadingMode;
import de.greluc.krt.profit.basetool.backend.traderoute.api.LocationKind;
import de.greluc.krt.profit.basetool.backend.traderoute.api.MonitoringFilter;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RoutePlaceFilters;
import de.greluc.krt.profit.basetool.backend.traderoute.api.StopViolation;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Stream;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.MethodSource;

/** Which terminals can be stops (REQ-TRADE-023, REQ-TRADE-024). */
class TerminalAdmissionTest {

  private static final UUID SYSTEM = UUID.randomUUID();
  private static final Set<LocationKind> ALL_KINDS = Set.of(LocationKind.values());
  private static final Set<LoadingMode> ALL_MODES = Set.of(LoadingMode.values());

  /** Passes every filter of the cases below. */
  private static final RouteTerminal FITTING =
      terminal(SYSTEM, LocationKind.CITY, Set.of(LoadingMode.AUTO_LOAD), true, true, true);

  @ParameterizedTest(name = "{0}")
  @MethodSource("filtersAndTheTerminalsTheyRemove")
  @DisplayName("each filter removes exactly the terminals it names and is named itself")
  void eachFilterRemovesWhatItNames(
      String name,
      StopViolation filter,
      RoutePlaceFilters filters,
      RouteTerminal removed,
      RouteTerminal kept) {
    assertThat(new PlaceRules(filters).brokenBy(removed)).containsExactly(filter);
    assertThat(new PlaceRules(filters).brokenBy(kept)).isEmpty();
    TerminalAdmission admission =
        new TerminalAdmission(RouteQueries.with(filters), RouteRatings.NONE);

    assertThat(admission.judge(removed)).isEqualTo(Admission.REFUSED);
    assertThat(admission.judge(kept)).isEqualTo(Admission.ADMITTED);
    assertThat(
            new TerminalAdmission(RouteQueries.with(RoutePlaceFilters.DEFAULT), RouteRatings.NONE)
                .judge(removed))
        .as("a fresh form keeps the terminal")
        .isEqualTo(Admission.ADMITTED);
  }

  static Stream<Arguments> filtersAndTheTerminalsTheyRemove() {
    Set<LoadingMode> auto = Set.of(LoadingMode.AUTO_LOAD);
    Set<UUID> anywhere = Set.of();
    MonitoringFilter any = MonitoringFilter.ANY;
    LocationKind city = LocationKind.CITY;
    RoutePlaceFilters inSystem =
        new RoutePlaceFilters(Set.of(SYSTEM), ALL_KINDS, ALL_MODES, false, false, any);
    RoutePlaceFilters armistice =
        new RoutePlaceFilters(anywhere, ALL_KINDS, ALL_MODES, false, true, any);
    RoutePlaceFilters monitored =
        new RoutePlaceFilters(
            anywhere, ALL_KINDS, ALL_MODES, false, false, MonitoringFilter.MONITORED);
    RoutePlaceFilters unmonitored =
        new RoutePlaceFilters(
            anywhere, ALL_KINDS, ALL_MODES, false, false, MonitoringFilter.UNMONITORED);
    RouteTerminal nowhere = terminal(null, city, auto, true, true, true);
    RouteTerminal unknownPlace = terminal(SYSTEM, city, auto, true, null, null);
    RouteTerminal unwatched = terminal(SYSTEM, city, auto, true, true, false);
    return Stream.of(
        Arguments.of(
            "system",
            StopViolation.STAR_SYSTEM,
            inSystem,
            terminal(UUID.randomUUID(), city, auto, true, true, true),
            FITTING),
        Arguments.of("system unknown", StopViolation.STAR_SYSTEM, inSystem, nowhere, FITTING),
        Arguments.of(
            "location kind",
            StopViolation.LOCATION_KIND,
            new RoutePlaceFilters(anywhere, Set.of(city), ALL_MODES, false, false, any),
            terminal(SYSTEM, LocationKind.OUTPOST, auto, true, true, true),
            FITTING),
        Arguments.of(
            "loading mode",
            StopViolation.LOADING_MODE,
            new RoutePlaceFilters(anywhere, ALL_KINDS, auto, false, false, any),
            terminal(SYSTEM, city, Set.of(LoadingMode.LOADING_DOCK), true, true, true),
            FITTING),
        Arguments.of(
            "refuelling",
            StopViolation.REFUELLING,
            new RoutePlaceFilters(anywhere, ALL_KINDS, ALL_MODES, true, false, any),
            terminal(SYSTEM, city, auto, false, true, true),
            FITTING),
        Arguments.of(
            "armistice",
            StopViolation.ARMISTICE,
            armistice,
            terminal(SYSTEM, city, auto, true, false, true),
            FITTING),
        Arguments.of(
            "armistice unknown", StopViolation.ARMISTICE, armistice, unknownPlace, FITTING),
        Arguments.of("monitored", StopViolation.MONITORING, monitored, unwatched, FITTING),
        Arguments.of(
            "monitored unknown", StopViolation.MONITORING, monitored, unknownPlace, FITTING),
        Arguments.of("unmonitored", StopViolation.MONITORING, unmonitored, FITTING, unwatched),
        Arguments.of(
            "unmonitored unknown", StopViolation.MONITORING, unmonitored, unknownPlace, unwatched));
  }

  @ParameterizedTest
  @EnumSource(LocationKind.class)
  @DisplayName("a fresh form takes every location kind")
  void aFreshFormTakesEveryKind(LocationKind kind) {
    RouteTerminal terminal =
        terminal(SYSTEM, kind, Set.of(LoadingMode.FREIGHT_ELEVATOR), false, null, null);

    assertThat(
            new TerminalAdmission(RouteQueries.with(RoutePlaceFilters.DEFAULT), RouteRatings.NONE)
                .judge(terminal))
        .isEqualTo(Admission.ADMITTED);
  }

  @Test
  @DisplayName("a terminal without a known loading mode is no stop")
  void aTerminalWithoutALoadingModeIsNoStop() {
    RouteTerminal terminal = terminal(SYSTEM, LocationKind.CITY, Set.of(), true, true, true);

    assertThat(
            new TerminalAdmission(RouteQueries.with(RoutePlaceFilters.DEFAULT), RouteRatings.NONE)
                .judge(terminal))
        .isEqualTo(Admission.REFUSED);
  }

  @Test
  @DisplayName("a forced, start or end terminal outside the filters is a marked stop")
  void aNamedTerminalBeatsTheFilters() {
    RoutePlaceFilters outposts =
        new RoutePlaceFilters(
            Set.of(), Set.of(LocationKind.OUTPOST), ALL_MODES, false, false, MonitoringFilter.ANY);
    UUID id = FITTING.id();

    assertThat(
            List.of(
                RouteQueries.with(outposts, null, null, Set.of(id), Set.of()),
                RouteQueries.with(outposts, id, null, Set.of(), Set.of()),
                RouteQueries.with(outposts, null, id, Set.of(), Set.of())))
        .allSatisfy(query ->
            assertThat(new TerminalAdmission(query, RouteRatings.NONE).judge(FITTING))
                .isEqualTo(Admission.ADMITTED_MARKED));
  }

  @Test
  @DisplayName("a forced terminal inside the filters carries no mark")
  void aForcedTerminalInsideTheFiltersIsUnmarked() {
    RouteQuery query =
        RouteQueries.with(RoutePlaceFilters.DEFAULT, null, null, Set.of(FITTING.id()), Set.of());

    assertThat(new TerminalAdmission(query, RouteRatings.NONE).judge(FITTING))
        .isEqualTo(Admission.ADMITTED);
  }

  @Test
  @DisplayName("an excluded terminal never enters, even when it is forced")
  void anExclusionBeatsEverything() {
    Set<UUID> id = Set.of(FITTING.id());
    RouteQuery query = RouteQueries.with(RoutePlaceFilters.DEFAULT, null, null, id, id);

    assertThat(new TerminalAdmission(query, RouteRatings.NONE).judge(FITTING).isAdmitted())
        .isFalse();
  }

  private static RouteTerminal terminal(
      @Nullable UUID system,
      LocationKind kind,
      Set<LoadingMode> modes,
      boolean refuelling,
      @Nullable Boolean armistice,
      @Nullable Boolean monitored) {
    return new RouteTerminal(
        UUID.randomUUID(), system, null, kind, modes, null, refuelling, armistice, monitored);
  }
}
