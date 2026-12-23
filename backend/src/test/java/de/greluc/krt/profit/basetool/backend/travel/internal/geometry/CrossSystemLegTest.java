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

package de.greluc.krt.profit.basetool.backend.travel.internal.geometry;

import static de.greluc.krt.profit.basetool.backend.travel.internal.geometry.TravelFactsBuilder.connection;
import static de.greluc.krt.profit.basetool.backend.travel.internal.geometry.TravelFactsBuilder.gate;
import static de.greluc.krt.profit.basetool.backend.travel.internal.geometry.TravelFactsBuilder.id;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import de.greluc.krt.profit.basetool.backend.catalogue.api.JumpConnection;
import de.greluc.krt.profit.basetool.backend.catalogue.api.JumpTunnelSize;
import de.greluc.krt.profit.basetool.backend.catalogue.api.LandingPadSize;
import de.greluc.krt.profit.basetool.backend.travel.TestDrives;
import de.greluc.krt.profit.basetool.backend.travel.api.Avoidances;
import de.greluc.krt.profit.basetool.backend.travel.api.ClosedTunnel;
import de.greluc.krt.profit.basetool.backend.travel.api.ClosureReason;
import de.greluc.krt.profit.basetool.backend.travel.api.PathPoint;
import de.greluc.krt.profit.basetool.backend.travel.api.PathSection;
import de.greluc.krt.profit.basetool.backend.travel.api.TravelConditions;
import de.greluc.krt.profit.basetool.backend.travel.api.TravelEstimate;
import de.greluc.krt.profit.basetool.backend.travel.api.TravelGap;
import de.greluc.krt.profit.basetool.backend.travel.api.TravelLeg;
import de.greluc.krt.profit.basetool.backend.travel.api.TravelPlace;
import de.greluc.krt.profit.basetool.backend.travel.internal.time.TravelTimes;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/** The way between star systems and what closes it (REQ-TRADE-029 to REQ-TRADE-031). */
class CrossSystemLegTest {

  private static final double GM = 1e9;
  private static final TravelTimes TIMES = new TravelTimes(10, 300);

  /** The gateway to Nyx while no object may stand for it. */
  private static final PathPoint GAP =
      new PathPoint.UnlinkedGateway(connection("stanton", "nyx"), id(gate("stanton", "nyx")));

  private static final TravelConditions WITH_TS_2 = TravelConditions.with(List.of(TestDrives.TS_2));

  @Test
  @DisplayName("a leg names its gateways in order; the tunnel adds five minutes and no distance")
  void aLegNamesItsGateways() {
    TravelLeg.Known leg = known(threeSystems(), WITH_TS_2);

    assertThat(leg.path())
        .containsExactly(
            point("a"), point(gate("stanton", "nyx")), point(gate("nyx", "stanton")), point("b"));
    assertThat(leg.sections())
        .containsExactly(
            new PathSection.Jump(4 * GM),
            new PathSection.Crossing(TravelFactsBuilder.edge("stanton", "nyx")),
            new PathSection.Jump(3 * GM));
    assertThat(leg.metres()).isEqualTo(7 * GM);
    assertThat(leg.straightMetres()).isNull();
    assertThat(leg.estimates()).isEmpty();
    assertThat(leg.detour()).isNull();
    TravelLeg.Known withoutTunnel =
        known(new TravelFactsBuilder().station("a", 0, 0).station("b", 4 * GM, 0), WITH_TS_2);
    assertThat(leg.seconds())
        .isEqualTo(TIMES.seconds(leg.sections(), TestDrives.TS_2))
        .isGreaterThan(Objects.requireNonNull(withoutTunnel.seconds()) + 300);
  }

  @Test
  @DisplayName("an avoided connection reroutes through the third system and says what it costs")
  void anAvoidedConnectionReroutes() {
    TravelLeg.Known free = known(threeSystems(), WITH_TS_2);
    TravelLeg.Known leg = known(threeSystems(), WITH_TS_2.withAvoided(avoiding("stanton", "nyx")));

    assertThat(leg.path())
        .containsExactly(
            point("a"),
            point(gate("stanton", "pyro")),
            point(gate("pyro", "stanton")),
            point(gate("pyro", "nyx")),
            point(gate("nyx", "pyro")),
            point("b"));
    assertThat(leg.detour())
        .isNotNull()
        .satisfies(detour -> {
          assertThat(detour.closed())
              .containsExactly(
                  new ClosedTunnel(connection("stanton", "nyx"), ClosureReason.AVOIDED_CONNECTION));
          assertThat(detour.extraMetres()).isCloseTo(leg.metres() - free.metres(), within(1.0));
          assertThat(detour.extraSeconds())
              .isEqualTo(
                  Objects.requireNonNull(leg.seconds()) - Objects.requireNonNull(free.seconds()));
        });
  }

  @Test
  @DisplayName("without a ship a detour states only the extra distance")
  void withoutAShipADetourHasNoExtraTime() {
    TravelLeg.Known leg =
        known(
            threeSystems(), TravelConditions.WITHOUT_SHIP.withAvoided(avoiding("stanton", "nyx")));

    assertThat(leg.detour())
        .isNotNull()
        .satisfies(detour -> assertThat(detour.extraSeconds()).isNull());
  }

  @Test
  @DisplayName("an avoided system is not crossed, and only a way through it is a detour")
  void anAvoidedSystemIsNotCrossed() {
    TravelFactsBuilder map = threeSystems();
    assertThat(known(map, avoidingSystem("pyro")).detour()).isNull();

    TravelFactsBuilder longWay =
        new TravelFactsBuilder()
            .station("a", 0, 0)
            .jumpPoint(gate("stanton", "pyro"), GM, null)
            .jumpPoint(gate("stanton", "nyx"), 90 * GM, null)
            .in("pyro")
            .jumpPoint(gate("pyro", "stanton"), 0, null)
            .jumpPoint(gate("pyro", "nyx"), GM, null)
            .in("nyx")
            .jumpPoint(gate("nyx", "pyro"), 0, null)
            .jumpPoint(gate("nyx", "stanton"), 90 * GM, null)
            .station("b", GM, 0);
    TravelFactsBuilder ring = tunnels(longWay);

    assertThat(crossings(known(ring, WITH_TS_2)))
        .containsExactly(connection("stanton", "pyro"), connection("pyro", "nyx"));
    TravelLeg.Known around =
        known(ring, WITH_TS_2.withAvoided(new Avoidances(Set.of(), Set.of(id("pyro")))));
    assertThat(crossings(around)).containsExactly(connection("stanton", "nyx"));
    assertThat(Objects.requireNonNull(around.detour()).closed())
        .containsExactly(
            new ClosedTunnel(connection("stanton", "pyro"), ClosureReason.AVOIDED_SYSTEM),
            new ClosedTunnel(connection("pyro", "nyx"), ClosureReason.AVOIDED_SYSTEM));
  }

  @Test
  @DisplayName("without a ship the fewest tunnels count, with one the time does")
  void theShipDecidesWhatIsBest() {
    TravelFactsBuilder ring =
        tunnels(
            new TravelFactsBuilder()
                .station("a", 0, 0)
                .jumpPoint(gate("stanton", "pyro"), GM, null)
                .jumpPoint(gate("stanton", "nyx"), 90 * GM, null)
                .in("pyro")
                .jumpPoint(gate("pyro", "stanton"), 0, null)
                .jumpPoint(gate("pyro", "nyx"), GM, null)
                .in("nyx")
                .jumpPoint(gate("nyx", "pyro"), 0, null)
                .jumpPoint(gate("nyx", "stanton"), 90 * GM, null)
                .station("b", GM, 0));

    assertThat(crossings(known(ring, TravelConditions.WITHOUT_SHIP)))
        .containsExactly(connection("stanton", "nyx"));
    assertThat(crossings(known(ring, WITH_TS_2)))
        .containsExactly(connection("stanton", "pyro"), connection("pyro", "nyx"));
  }

  @ParameterizedTest
  @CsvSource({
    "XL, L, , true",
    "XL, , L, true",
    "XL, XL, L, true",
    "L, L, L, false",
    "S, L, , false",
    "XS, XS, XS, false",
    "XS, TINY, , true",
    "XS, XL, TINY, true",
    ", TINY, TINY, false",
    "XL, , , false",
    ", XS, XS, false"
  })
  @DisplayName("a gate too small for the largest ship closes the tunnel, an unknown size does not")
  void aSmallGateClosesTheTunnel(
      LandingPadSize ship, JumpTunnelSize here, JumpTunnelSize there, boolean closes) {
    TravelFactsBuilder map =
        tunnels(
            new TravelFactsBuilder()
                .station("a", 0, 0)
                .jumpPoint(gate("stanton", "nyx"), 4 * GM, here)
                .jumpPoint(gate("stanton", "pyro"), 5 * GM, null)
                .in("nyx")
                .jumpPoint(gate("nyx", "stanton"), 0, there)
                .jumpPoint(gate("nyx", "pyro"), 9 * GM, null)
                .station("b", 3 * GM, 0)
                .in("pyro")
                .jumpPoint(gate("pyro", "stanton"), 0, null)
                .jumpPoint(gate("pyro", "nyx"), 6 * GM, null));

    TravelLeg.Known leg = known(map, WITH_TS_2.withLargestShip(ship));

    if (closes) {
      assertThat(Objects.requireNonNull(leg.detour()).closed())
          .containsExactly(new ClosedTunnel(connection("stanton", "nyx"), ClosureReason.SHIP_SIZE));
    } else {
      assertThat(crossings(leg)).containsExactly(connection("stanton", "nyx"));
      assertThat(leg.detour()).isNull();
    }
  }

  @Test
  @DisplayName("a gateway is its station, else its jump point, else only its orbit")
  void aGatewayIsPositionedByTheChain() {
    assertThat(toGateway(gates().jumpPoint("jump", 4 * GM, null).station("station", 5 * GM, 0)))
        .isEqualTo(new Reached(point("station"), 5 * GM, Set.of()));
    assertThat(toGateway(gates().jumpPoint("jump", 4 * GM, null).unplaced("station", null)))
        .isEqualTo(new Reached(point("jump"), 4 * GM, Set.of()));
    assertThat(toGateway(gates().unplaced("jump", null).unplaced("station", null)))
        .isEqualTo(new Reached(point("station"), 6 * GM, Set.of(TravelEstimate.ORBIT_DISTANCE)));
    assertThat(toGateway(gates()))
        .isEqualTo(new Reached(GAP, 6 * GM, Set.of(TravelEstimate.ORBIT_DISTANCE)));
  }

  @Test
  @DisplayName("a hidden jump point gives its position and never its name")
  void aHiddenJumpPointIsNotNamed() {
    assertThat(
            toGateway(gates().hiddenJumpPoint("jump", 4 * GM, null).station("station", 5 * GM, 0)))
        .isEqualTo(new Reached(point("station"), 5 * GM, Set.of()));
    assertThat(toGateway(gates().hiddenJumpPoint("jump", 4 * GM, null)))
        .isEqualTo(new Reached(GAP, 4 * GM, Set.of()));
    assertThat(toGateway(gates().hiddenJumpPoint("jump", 4 * GM, null).unplaced("station", null)))
        .isEqualTo(new Reached(GAP, 4 * GM, Set.of()));
  }

  @Test
  @DisplayName(
      "a terminal at a hidden gateway station crosses at once and is avoided with the gate")
  void aTerminalAtAHiddenGatewayStation() {
    TravelFactsBuilder map =
        new TravelFactsBuilder()
            .tunnel("stanton", "nyx")
            .gateway(gate("stanton", "nyx"), null, "station")
            .gateway(gate("nyx", "stanton"), null, "far station")
            .station("station", GM, 0)
            .hide("station")
            .terminal("desk", null, "station")
            .in("nyx")
            .station("far station", 0, 0)
            .station("b", 3, 4);
    StarmapGeometry geometry = StarmapGeometry.of(map.build(), TIMES);
    TravelPlace desk = new TravelPlace.Terminal(id("desk"));
    TravelPlace end = new TravelPlace.MapObject(id("b"));
    PathPoint gap = new PathPoint.UnlinkedTerminal(id("desk"));
    TravelConditions avoiding =
        TravelConditions.WITHOUT_SHIP.withAvoided(avoiding("stanton", "nyx"));

    assertThat(geometry.leg(desk, end, TravelConditions.WITHOUT_SHIP))
        .isInstanceOfSatisfying(
            TravelLeg.Known.class,
            leg -> {
              assertThat(leg.path()).containsExactly(gap, point("far station"), point("b"));
              assertThat(leg.metres()).isEqualTo(5);
            });
    assertThat(geometry.leg(desk, end, avoiding))
        .isEqualTo(
            new TravelLeg.Unreachable(gap, point("b"), Set.of(ClosureReason.AVOIDED_CONNECTION)));
    assertThat(geometry.avoidedTerminals(avoiding("stanton", "nyx"))).containsExactly(id("desk"));
  }

  @Test
  @DisplayName("a gateway without a position and an orbit distance leaves the leg unknown")
  void aGatewayWithoutADistanceLeavesTheLegUnknown() {
    TravelFactsBuilder map =
        new TravelFactsBuilder()
            .tunnel("stanton", "nyx")
            .station("a", 0, 0)
            .in("nyx")
            .station("b", 0, 0);

    assertThat(leg(map, WITH_TS_2))
        .isEqualTo(new TravelLeg.Unknown(point("a"), point("b"), TravelGap.NO_DISTANCE));
  }

  @Test
  @DisplayName("a leg nothing but a closure prevents is unreachable, never unknown")
  void aClosedLegIsUnreachable() {
    TravelFactsBuilder map =
        new TravelFactsBuilder()
            .tunnel("stanton", "nyx")
            .gateway(gate("stanton", "nyx"), "gate")
            .station("a", 0, 0)
            .jumpPoint("gate", GM, JumpTunnelSize.M)
            .in("nyx")
            .station("b", 0, 0);

    assertThat(leg(map, WITH_TS_2.withAvoided(avoiding("stanton", "nyx"))))
        .isEqualTo(unreachable(ClosureReason.AVOIDED_CONNECTION));
    assertThat(leg(map, avoidingSystem("nyx")))
        .isEqualTo(unreachable(ClosureReason.AVOIDED_SYSTEM));
    assertThat(leg(map, WITH_TS_2.withLargestShip(LandingPadSize.L)))
        .isEqualTo(unreachable(ClosureReason.SHIP_SIZE));
  }

  @Test
  @DisplayName("an unreachable leg names only the closures on its own ways")
  void onlyTheClosuresOnTheWayAreNamed() {
    TravelFactsBuilder map =
        new TravelFactsBuilder()
            .tunnel("stanton", "nyx")
            .tunnel("stanton", "pyro")
            .tunnel("nyx", "castra")
            .gateway(gate("nyx", "castra"), "narrow")
            .station("a", 0, 0)
            .in("nyx")
            .jumpPoint("narrow", GM, JumpTunnelSize.M)
            .station("b", 0, 0)
            .in("castra")
            .station("c", 0, 0);
    TravelConditions large = WITH_TS_2.withLargestShip(LandingPadSize.L);
    Avoidances toNyx = avoiding("stanton", "nyx");
    Avoidances alsoToPyro =
        new Avoidances(
            Set.of(connection("stanton", "nyx"), connection("stanton", "pyro")), Set.of());

    assertThat(leg(map, large.withAvoided(alsoToPyro)))
        .isEqualTo(unreachable(ClosureReason.AVOIDED_CONNECTION));
    assertThat(
            StarmapGeometry.of(map.build(), TIMES)
                .leg(
                    new TravelPlace.MapObject(id("a")),
                    new TravelPlace.MapObject(id("c")),
                    large.withAvoided(toNyx)))
        .isEqualTo(
            new TravelLeg.Unreachable(
                point("a"),
                point("c"),
                Set.of(ClosureReason.AVOIDED_CONNECTION, ClosureReason.SHIP_SIZE)));
  }

  @Test
  @DisplayName("without a tunnel between the systems the leg is unknown, whatever is avoided")
  void withoutATunnelTheLegIsUnknown() {
    TravelFactsBuilder map =
        new TravelFactsBuilder()
            .station("a", 0, 0)
            .in("pyro")
            .station("c", 0, 0)
            .in("nyx")
            .station("b", 0, 0);

    TravelLeg unknown = new TravelLeg.Unknown(point("a"), point("b"), TravelGap.NO_TUNNEL);
    assertThat(leg(map, WITH_TS_2)).isEqualTo(unknown);
    assertThat(leg(map, avoidingSystem("pyro"))).isEqualTo(unknown);
    assertThat(leg(map, WITH_TS_2.withAvoided(avoiding("stanton", "nyx")))).isEqualTo(unknown);
  }

  @Test
  @DisplayName("a gateway of an avoided connection is neither a waypoint nor a stop")
  void anAvoidedGatewayIsNoPlace() {
    TravelFactsBuilder map =
        new TravelFactsBuilder()
            .tunnel("stanton", "nyx")
            .gateway(gate("stanton", "nyx"), null, "gateway station")
            .station("a", -100, 0)
            .planet("planet", 0, 10.0)
            .station("gateway station", 0, 20)
            .station("other", 0, 40)
            .station("b", 100, 0)
            .terminal("at gateway", gate("stanton", "nyx"), "gateway station")
            .terminal("in orbit", gate("stanton", "nyx"))
            .terminal("elsewhere", "orbit", "other")
            .in("nyx")
            .terminal("far", "nyx orbit");
    Avoidances avoided = avoiding("stanton", "nyx");
    StarmapGeometry geometry = StarmapGeometry.of(map.build(), TIMES);

    assertThat(known(map, TravelConditions.WITHOUT_SHIP).path())
        .containsExactly(point("a"), point("gateway station"), point("b"));
    assertThat(known(map, TravelConditions.WITHOUT_SHIP.withAvoided(avoided)).path())
        .containsExactly(point("a"), point("other"), point("b"));
    assertThat(
            geometry.leg(
                new TravelPlace.MapObject(id("a")),
                new TravelPlace.Terminal(id("at gateway")),
                TravelConditions.WITHOUT_SHIP.withAvoided(avoided)))
        .isEqualTo(
            new TravelLeg.Unreachable(
                point("a"), point("gateway station"), Set.of(ClosureReason.AVOIDED_CONNECTION)));
    assertThat(geometry.avoidedTerminals(avoided))
        .containsExactlyInAnyOrder(id("at gateway"), id("in orbit"));
    assertThat(geometry.avoidedTerminals(new Avoidances(Set.of(), Set.of(id("nyx")))))
        .containsExactly(id("far"));
    assertThat(geometry.avoidedTerminals(Avoidances.NONE)).isEmpty();
  }

  @Test
  @DisplayName("the systems out of reach are named, an avoided one before a cut-off one")
  void theSystemsOutOfReachAreNamed() {
    StarmapGeometry geometry =
        StarmapGeometry.of(
            new TravelFactsBuilder().tunnel("stanton", "pyro").tunnel("pyro", "nyx").build(),
            TIMES);
    List<UUID> all = List.of(id("pyro"), id("stanton"), id("nyx"));

    assertThat(geometry.unreachableSystems(all, WITH_TS_2)).isEmpty();
    assertThat(geometry.unreachableSystems(all, WITH_TS_2.withAvoided(avoiding("pyro", "nyx"))))
        .containsExactly(id("nyx"));
    assertThat(geometry.unreachableSystems(all, avoidingSystem("pyro")))
        .containsExactly(id("pyro"), id("nyx"));
    assertThat(geometry.unreachableSystems(List.of(id("nyx")), avoidingSystem("nyx")))
        .containsExactly(id("nyx"));
    assertThat(geometry.unreachableSystems(List.of(), avoidingSystem("nyx"))).isEmpty();
  }

  /** What the way to the gateway of Stanton comes to. */
  private record Reached(PathPoint gateway, double metres, Set<TravelEstimate> estimates) {}

  private static Reached toGateway(TravelFactsBuilder stanton) {
    TravelFactsBuilder map = stanton.in("nyx").jumpPoint("arrival", 0, null).station("b", GM, 0);
    TravelLeg.Known leg =
        (TravelLeg.Known)
            StarmapGeometry.of(map.build(), TIMES)
                .leg(
                    new TravelPlace.Terminal(id("ta")),
                    new TravelPlace.MapObject(id("b")),
                    WITH_TS_2);
    return new Reached(leg.path().get(1), leg.sections().getFirst().metres(), leg.estimates());
  }

  /** Stanton with a terminal, 6 Gm from the orbit of the gateway to Nyx. */
  private static TravelFactsBuilder gates() {
    return new TravelFactsBuilder()
        .tunnel("stanton", "nyx")
        .gateway(gate("stanton", "nyx"), "jump", "station")
        .gateway(gate("nyx", "stanton"), "arrival")
        .station("a", 0, 0)
        .terminal("ta", "start orbit", "a")
        .orbitDistance("start orbit", gate("stanton", "nyx"), 6);
  }

  /** Three systems in a ring, whose direct way between the ends is the shortest. */
  private static TravelFactsBuilder threeSystems() {
    return tunnels(
        new TravelFactsBuilder()
            .station("a", 0, 0)
            .jumpPoint(gate("stanton", "nyx"), 4 * GM, null)
            .jumpPoint(gate("stanton", "pyro"), 5 * GM, null)
            .in("nyx")
            .jumpPoint(gate("nyx", "stanton"), 0, null)
            .jumpPoint(gate("nyx", "pyro"), 9 * GM, null)
            .station("b", 3 * GM, 0)
            .in("pyro")
            .jumpPoint(gate("pyro", "stanton"), 0, null)
            .jumpPoint(gate("pyro", "nyx"), 6 * GM, null));
  }

  private static TravelFactsBuilder tunnels(TravelFactsBuilder map) {
    List<List<String>> pairs =
        List.of(List.of("stanton", "nyx"), List.of("stanton", "pyro"), List.of("pyro", "nyx"));
    for (List<String> pair : pairs) {
      String here = gate(pair.getFirst(), pair.getLast());
      String there = gate(pair.getLast(), pair.getFirst());
      map.tunnel(pair.getFirst(), pair.getLast()).gateway(here, here).gateway(there, there);
    }
    return map;
  }

  private static List<JumpConnection> crossings(TravelLeg.Known leg) {
    return leg.sections().stream()
        .filter(PathSection.Crossing.class::isInstance)
        .map(section -> ((PathSection.Crossing) section).connection())
        .toList();
  }

  private static Avoidances avoiding(String from, String to) {
    return new Avoidances(Set.of(connection(from, to)), Set.of());
  }

  private static TravelConditions avoidingSystem(String name) {
    return WITH_TS_2.withAvoided(new Avoidances(Set.of(), Set.of(id(name))));
  }

  private static TravelLeg unreachable(ClosureReason reason) {
    return new TravelLeg.Unreachable(point("a"), point("b"), Set.of(reason));
  }

  private static TravelLeg.Known known(TravelFactsBuilder map, TravelConditions conditions) {
    return (TravelLeg.Known) leg(map, conditions);
  }

  private static TravelLeg leg(TravelFactsBuilder map, TravelConditions conditions) {
    return StarmapGeometry.of(map.build(), TIMES)
        .leg(new TravelPlace.MapObject(id("a")), new TravelPlace.MapObject(id("b")), conditions);
  }

  private static PathPoint point(String name) {
    return new PathPoint.MapObject(id(name));
  }
}
