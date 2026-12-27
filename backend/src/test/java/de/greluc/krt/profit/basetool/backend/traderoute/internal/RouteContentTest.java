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

package de.greluc.krt.profit.basetool.backend.traderoute.internal;

import static org.assertj.core.api.Assertions.assertThat;

import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteJobLoadout;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteJobShip;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteLoadoutKind;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteRequest;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteShipDrive;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteShipEntry;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteShipLoadout;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteShipValues;
import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeRoute;
import de.greluc.krt.profit.basetool.backend.travel.TestDrives;
import de.greluc.krt.profit.basetool.backend.travel.api.DriveEstimate;
import de.greluc.krt.profit.basetool.backend.travel.api.DriveSource;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

/** How a stored route is copied for others (REQ-TRADE-087). */
class RouteContentTest {

  private static final UUID HANGAR_SHIP = UUID.randomUUID();
  private static final UUID LOADOUT = UUID.randomUUID();
  private static final UUID CATERPILLAR = UUID.randomUUID();
  private static final UUID RETALIATOR = UUID.randomUUID();
  private static final DriveEstimate NEUTRAL = DriveEstimate.FACTORY_DRIVE_ASSUMED;

  @Test
  void aCopyHoldsOnlyTypesWithTheValuesTheSnapshotCountsWith() {
    RouteShipValues crafted =
        new RouteShipValues(
            72,
            List.of(1, 8),
            false,
            new RouteShipDrive(
                UUID.randomUUID(),
                DriveSource.LOADOUT,
                true,
                Set.of(),
                TestDrives.BEACON,
                "4.10.0"));
    RouteShipValues factory = new RouteShipValues(576, List.of(32), false, null);
    RouteRequest request =
        RouteWorld.request(3, true)
            .withShips(
                List.of(
                    new RouteShipEntry(CATERPILLAR, 2, null, null, 0, null, null, null),
                    new RouteShipEntry(
                        null,
                        null,
                        HANGAR_SHIP,
                        UUID.randomUUID(),
                        8,
                        5_000L,
                        new RouteShipLoadout(RouteLoadoutKind.STORED, LOADOUT),
                        null)));
    RouteContent own =
        new RouteContent(
            request,
            List.of(
                new RouteJobShip(CATERPILLAR, null, 576, factory, null),
                new RouteJobShip(CATERPILLAR, null, 576, factory, null),
                new RouteJobShip(
                    RETALIATOR,
                    HANGAR_SHIP,
                    64,
                    crafted,
                    new RouteJobLoadout(LOADOUT, false, List.of()))),
            new RandomRoutes().route(),
            "v1");

    RouteContent copy = own.withoutMemberShips();

    assertThat(copy.getRequest().ships())
        .containsExactly(
            new RouteShipEntry(CATERPILLAR, 2, null, null, 0, null, null, factory),
            new RouteShipEntry(RETALIATOR, null, null, null, 8, null, null, crafted));
    assertThat(copy.getShips())
        .containsExactly(
            new RouteJobShip(CATERPILLAR, null, 576, factory, null),
            new RouteJobShip(CATERPILLAR, null, 576, factory, null),
            new RouteJobShip(RETALIATOR, null, 64, crafted, null));
    assertThat(copy.getRoute()).isEqualTo(own.getRoute());
    assertThat(own.getShips().getLast().hangarShipId()).isEqualTo(HANGAR_SHIP);
  }

  @ParameterizedTest
  @EnumSource(
      value = DriveEstimate.class,
      names = {"STALE_LOADOUT_ENTRY", "EMPTY_LOADOUT_SLOT"})
  void aCopySaysThatADriveIsEstimatedButNothingOfTheLoadout(DriveEstimate reason) {
    RouteShipValues told = guessed(DriveEstimate.SUBSTITUTE_VALUES, NEUTRAL);
    RouteContent own = flying(guessed(DriveEstimate.SUBSTITUTE_VALUES, reason));

    RouteContent copy = own.withoutMemberShips();

    assertThat(copy.getRequest().ships()).extracting(RouteShipEntry::values).containsOnly(told);
    assertThat(copy.getShips()).extracting(RouteJobShip::values).containsOnly(told);
  }

  @Test
  void aStoredRouteIsMarkedAsAnEstimateOnlyForAReasonItsShipsTell() {
    RouteShipValues concealed = guessed(NEUTRAL).withDrive(null);

    assertThat(storedWithoutReasons(guessed(NEUTRAL)).estimated()).isTrue();
    assertThat(storedWithoutReasons(concealed).estimated()).isFalse();
  }

  private static TradeRoute storedWithoutReasons(RouteShipValues values) {
    return new RouteContent(
            RouteWorld.request(3, true),
            List.of(new RouteJobShip(CATERPILLAR, null, 72, values, null)),
            new RandomRoutes().routeWithoutReasons(),
            "v1")
        .getRoute();
  }

  @Test
  void aMissionTakesAHangarShipWithoutWhatItsLoadoutSays() {
    RouteShipValues told = guessed(NEUTRAL);

    RouteContent plan = flying(guessed(DriveEstimate.EMPTY_LOADOUT_SLOT)).withoutHangarShips();

    assertThat(plan.getRequest().ships())
        .containsExactly(
            new RouteShipEntry(
                CATERPILLAR,
                null,
                null,
                null,
                0,
                null,
                null,
                guessed(DriveEstimate.EMPTY_LOADOUT_SLOT)),
            new RouteShipEntry(RETALIATOR, null, null, null, 0, 5_000L, null, told));
    assertThat(plan.getShips())
        .containsExactly(
            new RouteJobShip(
                CATERPILLAR, null, 72, guessed(DriveEstimate.EMPTY_LOADOUT_SLOT), null),
            new RouteJobShip(RETALIATOR, null, 72, told, null));
  }

  @Test
  void aMembersOwnRouteKeepsTheReasonsOfTheirShipOnly() {
    RouteShipValues own = guessed(DriveEstimate.STALE_LOADOUT_ENTRY);

    RouteContent kept = flying(own).withoutForeignLoadouts();

    assertThat(kept.getRequest().ships())
        .extracting(RouteShipEntry::values)
        .containsExactly(guessed(NEUTRAL), null);
    assertThat(kept.getShips())
        .extracting(RouteJobShip::values)
        .containsExactly(guessed(NEUTRAL), own);
    assertThat(kept.getShips().getLast().hangarShipId()).isEqualTo(HANGAR_SHIP);
  }

  @Test
  void aStoredCopyFliesTheChosenDriveAndForgetsWhatTheShipBrought() {
    UUID chosen = UUID.randomUUID();
    RouteContent plan = flying(guessed(DriveEstimate.STALE_LOADOUT_ENTRY));
    RouteShipEntry copied = plan.getRequest().ships().getFirst();
    RouteShipEntry chosenFor =
        new RouteShipEntry(CATERPILLAR, null, null, chosen, 4, null, null, copied.values());
    RouteContent asked =
        new RouteContent(
            plan.getRequest().withShips(List.of(chosenFor, plan.getRequest().ships().getLast())),
            plan.getShips(),
            plan.getRoute(),
            "v1");

    RouteContent kept = asked.withoutForeignLoadouts();

    assertThat(kept.getRequest().ships())
        .containsExactly(
            chosenFor.withValues(new RouteShipValues(72, List.of(1, 8), false, null)),
            asked.getRequest().ships().getLast());
    assertThat(kept.withoutFleet().getRequest().ships().getFirst().values().drive()).isNull();
    assertThat(kept.getShips().getFirst().values().drive()).isNotNull();
  }

  /** Flies a ship copied from somebody and one of the member's own, both with the same values. */
  private static RouteContent flying(RouteShipValues values) {
    return new RouteContent(
        RouteWorld.request(3, true)
            .withShips(
                List.of(
                    new RouteShipEntry(CATERPILLAR, null, null, null, 0, null, null, values),
                    new RouteShipEntry(null, null, HANGAR_SHIP, null, 0, 5_000L, null, null))),
        List.of(
            new RouteJobShip(CATERPILLAR, null, 72, values, null),
            new RouteJobShip(
                RETALIATOR,
                HANGAR_SHIP,
                72,
                values,
                new RouteJobLoadout(LOADOUT, false, List.of()))),
        new RandomRoutes().route(),
        "v1");
  }

  private static RouteShipValues guessed(DriveEstimate... reasons) {
    return new RouteShipValues(
        72,
        List.of(1, 8),
        false,
        new RouteShipDrive(
            null, DriveSource.FACTORY, false, Set.of(reasons), TestDrives.BEACON, null));
  }
}
