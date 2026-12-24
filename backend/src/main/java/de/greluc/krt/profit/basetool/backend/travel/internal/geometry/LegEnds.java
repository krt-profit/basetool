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

import de.greluc.krt.profit.basetool.backend.catalogue.api.GatewayFacts;
import de.greluc.krt.profit.basetool.backend.catalogue.api.JumpConnection;
import de.greluc.krt.profit.basetool.backend.catalogue.api.JumpGateway;
import de.greluc.krt.profit.basetool.backend.catalogue.api.JumpTunnelSize;
import de.greluc.krt.profit.basetool.backend.catalogue.api.StarmapPosition;
import de.greluc.krt.profit.basetool.backend.catalogue.api.TravelCatalogueFacts;
import de.greluc.krt.profit.basetool.backend.catalogue.api.TravelObjectFacts;
import de.greluc.krt.profit.basetool.backend.catalogue.api.TravelObjectKind;
import de.greluc.krt.profit.basetool.backend.catalogue.api.TravelTerminalFacts;
import de.greluc.krt.profit.basetool.backend.travel.api.PathPoint;
import de.greluc.krt.profit.basetool.backend.travel.api.TravelPlace;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/** Finds where the places a leg joins lie (REQ-TRADE-010). */
final class LegEnds {

  private final Map<UUID, TravelObjectFacts> objects;
  private final Map<UUID, TravelTerminalFacts> terminals;

  /** The gateways by orbit. */
  private final Map<UUID, GatewayFacts> gateways;

  /** The placed planets and moons of each star system. */
  private final Map<UUID, List<Body>> bodies;

  /**
   * Indexes the places.
   *
   * @param facts the data
   */
  LegEnds(@NotNull TravelCatalogueFacts facts) {
    objects =
        facts.objects().stream()
            .collect(Collectors.toMap(TravelObjectFacts::id, Function.identity()));
    terminals =
        facts.terminals().stream()
            .collect(Collectors.toMap(TravelTerminalFacts::terminalId, Function.identity()));
    gateways =
        facts.gateways().stream()
            .collect(Collectors.toMap(GatewayFacts::orbitId, Function.identity()));
    bodies =
        facts.objects().stream()
            .filter(LegEnds::isPlacedBody)
            .collect(
                Collectors.groupingBy(
                    object -> Objects.requireNonNull(object.starSystemId()),
                    Collectors.mapping(LegEnds::bodyOf, Collectors.toList())));
  }

  /**
   * Tells what an object is.
   *
   * @param objectId the object
   * @return its kind, or {@code null} for an unknown object
   */
  @Nullable
  TravelObjectKind kindOf(@NotNull UUID objectId) {
    TravelObjectFacts object = objects.get(objectId);
    return object == null ? null : object.kind();
  }

  /**
   * Finds the body a place stands on. For a ground place without a position it is the body whose
   * position stands in for it.
   *
   * @param objectId the place
   * @return the planet or moon, or {@code null} for an object that stands on none
   */
  @Nullable
  UUID groundOf(@NotNull UUID objectId) {
    LegEnd end = ofObject(objectId);
    if (end.ground() != null) {
      return end.ground().objectId();
    }
    TravelObjectFacts around = end.positionedBy() == null ? null : objects.get(end.positionedBy());
    return around != null
            && around.kind().isBody()
            && kindOf(objectId) == TravelObjectKind.GROUND_PLACE
        ? around.id()
        : null;
  }

  /**
   * Finds the body whose centre lies nearest to a place.
   *
   * @param objectId the place
   * @param within how far the centre may lie from it, in metres
   * @return the planet or moon, or {@code null} without one that near and for a celestial body
   */
  @Nullable
  UUID bodyNear(@NotNull UUID objectId, double within) {
    LegEnd end = ofObject(objectId);
    StarmapPosition position = end.position();
    if (position == null || end.positionedBy() != null || end.surface() != null) {
      return null;
    }
    return objects.values().stream()
        .filter(object -> object.kind().isBody() && isPlaced(object))
        .filter(body -> Objects.equals(body.starSystemId(), end.starSystemId()))
        .filter(body -> distanceTo(body, position) <= within)
        .min(
            Comparator.<TravelObjectFacts>comparingDouble(body -> distanceTo(body, position))
                .thenComparing(TravelObjectFacts::id))
        .map(TravelObjectFacts::id)
        .orElse(null);
  }

  private static double distanceTo(
      @NotNull TravelObjectFacts placed, @NotNull StarmapPosition position) {
    return Objects.requireNonNull(placed.position()).distanceTo(position);
  }

  /**
   * Finds what is known of a place.
   *
   * @param place the place
   * @return the end; one that knows nothing but its point for an unknown place
   */
  @NotNull
  LegEnd of(@NotNull TravelPlace place) {
    return switch (place) {
      case TravelPlace.MapObject(UUID objectId) -> ofObject(objectId);
      case TravelPlace.Terminal(UUID terminalId) -> ofTerminal(terminalId);
    };
  }

  /**
   * Finds what is known of a gateway (REQ-TRADE-031): the first placed one of its stations and its
   * jump point that players see, else the position of one they do not see, else only its orbit. It
   * never names an object players do not see.
   *
   * @param gateway the gateway
   * @param connection the jump connection it belongs to
   * @return the end
   */
  @NotNull
  LegEnd ofGateway(@NotNull JumpGateway gateway, @NotNull JumpConnection connection) {
    List<TravelObjectFacts> known =
        known(objectsAt(gateway.orbitId()))
            .filter(object -> gateway.starSystemId().equals(object.starSystemId()))
            .toList();
    List<TravelObjectFacts> placed = known.stream().filter(LegEnds::isPlaced).toList();
    TravelObjectFacts shown =
        firstVisible(placed)
            .or(() -> placed.isEmpty() ? firstVisible(known) : Optional.empty())
            .orElse(null);
    TravelObjectFacts positioned = shown == null && !placed.isEmpty() ? placed.getFirst() : shown;
    return new LegEnd(
        shown == null
            ? new PathPoint.UnlinkedGateway(connection, gateway.orbitId())
            : new PathPoint.MapObject(shown.id()),
        positioned == null ? null : positioned.id(),
        gateway.starSystemId(),
        gateway.orbitId(),
        positioned == null ? null : positioned.position(),
        null,
        null,
        null);
  }

  /**
   * Lists the starmap objects at a gateway.
   *
   * @param orbitId the gateway's orbit
   * @return the stations, then the jump point
   */
  @NotNull
  List<UUID> objectsAt(@NotNull UUID orbitId) {
    GatewayFacts gateway = gateways.get(orbitId);
    return gateway == null
        ? List.of()
        : Stream.concat(gateway.stationIds().stream(), Stream.ofNullable(gateway.jumpPointId()))
            .toList();
  }

  @NotNull
  private static Optional<TravelObjectFacts> firstVisible(
      @NotNull List<TravelObjectFacts> candidates) {
    return candidates.stream().filter(TravelObjectFacts::visible).findFirst();
  }

  /**
   * Returns the largest ship the jump tunnel at a gateway takes.
   *
   * @param orbitId the gateway's orbit
   * @return the size, or {@code null} when it is unknown
   */
  @Nullable
  JumpTunnelSize largestShipAt(@NotNull UUID orbitId) {
    GatewayFacts gateway = gateways.get(orbitId);
    TravelObjectFacts jumpPoint =
        gateway == null || gateway.jumpPointId() == null
            ? null
            : objects.get(gateway.jumpPointId());
    return jumpPoint == null ? null : jumpPoint.largestShipSize();
  }

  /** Names the object itself while the place that gives its position is hidden. */
  @NotNull
  private LegEnd ofObject(@NotNull UUID objectId) {
    PathPoint own = new PathPoint.MapObject(objectId);
    TravelObjectFacts object = objects.get(objectId);
    return object == null
        ? new LegEnd(own, null, null, null, null, null, null, null)
        : located(
            own,
            Stream.concat(Stream.of(objectId), object.enclosingObjectIds().stream()).toList(),
            object.surroundingObjectIds(),
            object.starSystemId(),
            object.orbitId());
  }

  /** Never names an object players do not see, but keeps its position. */
  @NotNull
  private LegEnd ofTerminal(@NotNull UUID terminalId) {
    PathPoint unlinked = new PathPoint.UnlinkedTerminal(terminalId);
    TravelTerminalFacts terminal = terminals.get(terminalId);
    return terminal == null
        ? new LegEnd(unlinked, null, null, null, null, null, null, null)
        : located(
            unlinked,
            terminal.placeObjectIds(),
            terminal.surroundingObjectIds(),
            terminal.starSystemId(),
            terminal.orbitId());
  }

  /**
   * Gives an end its position (REQ-TRADE-010): that of its place, else of what surrounds it.
   *
   * @param unnamed what stands for the end in the leg's path when players do not see its place
   * @param placeIds the objects that are its place, the nearest first
   * @param surroundingIds the objects its place lies at, the nearest first
   * @param starSystemId the star system UEX names, or {@code null}
   * @param orbitId the orbit UEX names, or {@code null}
   * @return the end, without a position when none of the objects has one
   */
  @NotNull
  private LegEnd located(
      @NotNull PathPoint unnamed,
      @NotNull List<UUID> placeIds,
      @NotNull List<UUID> surroundingIds,
      @Nullable UUID starSystemId,
      @Nullable UUID orbitId) {
    TravelObjectFacts place =
        firstPlaced(placeIds).or(() -> known(placeIds).findFirst()).orElse(null);
    PathPoint point =
        place == null || !place.visible() ? unnamed : new PathPoint.MapObject(place.id());
    UUID placeId = place == null ? null : place.id();
    if (place != null && isPlaced(place)) {
      return new LegEnd(
          point,
          placeId,
          place.starSystemId(),
          orbitId,
          place.position(),
          bodyUnder(place),
          surfaceOf(place),
          null);
    }
    return firstPlaced(surroundingIds)
        .map(around ->
            new LegEnd(
                point,
                placeId,
                around.starSystemId(),
                orbitId,
                around.position(),
                null,
                null,
                around.id()))
        .orElseGet(() -> new LegEnd(point, placeId, starSystemId, orbitId, null, null, null, null));
  }

  @NotNull
  private Optional<TravelObjectFacts> firstPlaced(@NotNull List<UUID> objectIds) {
    return known(objectIds).filter(LegEnds::isPlaced).findFirst();
  }

  @NotNull
  private Stream<TravelObjectFacts> known(@NotNull List<UUID> objectIds) {
    return objectIds.stream().map(objects::get).filter(Objects::nonNull);
  }

  /**
   * Finds the body a ground place stands on: the nearest one it lies at. The starmap tree does not
   * decide it, because the game files hang some places under another body.
   *
   * @param object the placed object
   * @return the body, or {@code null} for any other object and a place inside a station
   */
  @Nullable
  private Body bodyUnder(@NotNull TravelObjectFacts object) {
    StarmapPosition position = object.position();
    if (position == null
        || object.kind() != TravelObjectKind.GROUND_PLACE
        || isInsideStation(object)) {
      return null;
    }
    return bodies.getOrDefault(object.starSystemId(), List.of()).stream()
        .filter(body -> body.centre().distanceTo(position) <= body.reach())
        .min(Comparator.comparingDouble(body -> body.centre().distanceTo(position)))
        .orElse(null);
  }

  @Nullable
  private static Surface surfaceOf(@NotNull TravelObjectFacts object) {
    return object.kind().isBody() || object.kind() == TravelObjectKind.STAR
        ? new Surface(object.bodyRadius())
        : null;
  }

  private boolean isInsideStation(@NotNull TravelObjectFacts object) {
    Set<UUID> seen = new HashSet<>();
    UUID above = object.parentId();
    while (above != null && seen.add(above)) {
      TravelObjectFacts parent = objects.get(above);
      if (parent == null) {
        return false;
      }
      if (parent.kind() == TravelObjectKind.STATION) {
        return true;
      }
      above = parent.parentId();
    }
    return false;
  }

  private static boolean isPlaced(@NotNull TravelObjectFacts object) {
    return object.position() != null && object.starSystemId() != null;
  }

  private static boolean isPlacedBody(@NotNull TravelObjectFacts object) {
    return object.kind().isBody() && isPlaced(object) && reachOf(object) != null;
  }

  @NotNull
  private static Body bodyOf(@NotNull TravelObjectFacts object) {
    return new Body(
        object.id(),
        Objects.requireNonNull(object.position()),
        Objects.requireNonNull(reachOf(object)));
  }

  @Nullable
  private static Double reachOf(@NotNull TravelObjectFacts body) {
    return body.arrivalRadius() != null ? body.arrivalRadius() : body.obstructionRadius();
  }
}
