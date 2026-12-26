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

import de.greluc.krt.profit.basetool.backend.catalogue.api.LocationRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.api.LocationRepository.StationStoragePlaceRow;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kKind;
import de.greluc.krt.profit.basetool.backend.kernel.BadRequestException;
import de.greluc.krt.profit.basetool.backend.kernel.BusinessConflictException;
import de.greluc.krt.profit.basetool.backend.kernel.Entities;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.springframework.stereotype.Component;

/**
 * Proposes starmap objects for the UEX location named by a link case; for a location with a storage
 * place these move the place (REQ-P4K-117), so an object that carries one is none of them. A
 * storage case gets no proposal, only the starmap path of its object, and is kept or hidden
 * (REQ-P4K-088).
 */
@Component
@RequiredArgsConstructor
class P4kStarmapReviewActions implements P4kReviewActionProvider {

  private static final int MAX_ALTERNATIVES = 20;

  private final StarmapPlaceRows placeRows;
  private final StarmapObjectRepository objectRepository;
  private final StarmapLinkChanger linkChanger;
  private final StoragePlaceRelinker storagePlaceRelinker;
  private final LocationRepository locationRepository;
  private final UexStoragePlaceRows uexStoragePlaceRows;
  private final StarmapRunHistory runHistory;

  @Override
  public boolean supports(@NotNull P4kKind kind) {
    return kind == P4kKind.STARMAP_OBJECT;
  }

  @Override
  @NotNull
  public Map<UUID, P4kReviewReadiness> summarize(@NotNull List<P4kReviewCaseSource> reviews) {
    List<P4kReviewCaseSource> links =
        reviews.stream().filter(source -> isLinkCase(source.review())).toList();
    if (links.isEmpty()) {
      return Map.of();
    }
    Set<StarmapPlaceKind> kinds = EnumSet.noneOf(StarmapPlaceKind.class);
    links.forEach(source -> kind(source.review()).ifPresent(kinds::add));
    P4kStarmapReviewIndex index =
        new P4kStarmapReviewIndex(
            P4kStarmapTree.stored(objectRepository.findAll()),
            placeRows,
            kinds,
            runHistory.sinceNewestComparison());
    Placed placed = placed();
    Map<UUID, P4kReviewReadiness> readiness = new HashMap<>();
    for (P4kReviewCaseSource source : links) {
      P4kReviewCaseDto review = source.review();
      readiness.put(
          review.id(), match(index, review, index.subject(review.guid()), placed).readiness());
    }
    return Map.copyOf(readiness);
  }

  @Override
  @NotNull
  public P4kReviewOptions options(@NotNull P4kReviewCaseDto review, @Nullable String recordPath) {
    if (!isLinkCase(review)) {
      return new P4kReviewOptions(
          P4kReviewReadiness.CHECK_REQUIRED,
          P4kStarmapTree.stored(objectRepository.findAll()).path(review.guid()),
          List.of());
    }
    Optional<StarmapPlaceKind> kind = kind(review);
    if (kind.isEmpty()) {
      return new P4kReviewOptions(P4kReviewReadiness.BLOCKED, review.nameEn(), List.of());
    }
    P4kStarmapTree tree = P4kStarmapTree.stored(objectRepository.findAll());
    P4kStarmapReviewIndex index =
        new P4kStarmapReviewIndex(
            tree, placeRows, Set.of(kind.orElseThrow()), runHistory.sinceNewestComparison());
    StarmapPlaceRow row = index.subject(review.guid());
    Placed placed = placed();
    Match match = match(index, review, row, placed);
    if (row == null) {
      return new P4kReviewOptions(match.readiness(), review.nameEn(), List.of());
    }
    StationStoragePlaceRow place = placed.byStation().get(row.id());
    StarmapObject placeObject =
        place == null
            ? null
            : Entities.require(
                objectRepository.findById(place.getLocationId()), "Starmap object not found");
    P4kReviewStoragePlace storagePlace =
        place == null || placeObject == null
            ? null
            : new P4kReviewStoragePlace(place.getName(), tree.path(placeObject.getP4kUuid()));
    if (match.readiness() == P4kReviewReadiness.BLOCKED) {
      return new P4kReviewOptions(match.readiness(), row.reviewPath(), List.of(), storagePlace);
    }
    UUID ancestor = match.ancestor();
    Stream<StarmapObject> compatible =
        match.exact().isEmpty() && ancestor != null
            ? tree.all().stream().filter(object -> index.compatible(row, ancestor, object))
            : Stream.empty();
    Stream<StarmapObject> proposed =
        Stream.of(
                match.exact().stream().sorted(P4kStarmapReviewIndex.BY_LABEL),
                index.matches(row).stream(),
                index.namesakes(row).stream(),
                compatible.sorted(P4kStarmapReviewIndex.BY_LABEL))
            .flatMap(objects -> objects);
    List<P4kReviewCandidate> candidates =
        proposed
            .filter(object -> placed.isTarget(row, object))
            .distinct()
            .limit(MAX_ALTERNATIVES)
            .map(object ->
                candidate(
                    tree,
                    object,
                    placeObject,
                    placed.joined(row, object),
                    index.evidence(row, ancestor, object)))
            .toList();
    return new P4kReviewOptions(match.readiness(), row.reviewPath(), candidates, storagePlace);
  }

  @Override
  public void apply(
      @NotNull P4kReviewCaseDto review,
      @NotNull P4kReviewCandidate candidate,
      @NotNull UUID adminUserId) {
    StarmapPlaceRow row =
        kind(review)
            .flatMap(kind ->
                placeRows.rows(kind).stream()
                    .filter(source ->
                        P4kStarmapLinker.caseGuid(kind, source.id()).equals(review.guid()))
                    .findFirst())
            .orElseThrow(() -> new BadRequestException("The UEX location is unavailable."));
    if (candidate.action() == P4kReviewAction.MOVE_STORAGE_PLACE) {
      StationStoragePlaceRow place = placed().byStation().get(row.id());
      if (place == null) {
        throw new BusinessConflictException("The storage place of the location changed meanwhile.");
      }
      StarmapObject placeObject =
          Entities.require(
              objectRepository.findById(place.getLocationId()), "Starmap object not found");
      storagePlaceRelinker.relink(
          new StoragePlaceRelinker.Relink(
              row.kind(),
              row.id(),
              seen(candidate),
              new SeenStarmapObject(place.getLocationId(), placeObject.getP4kUuid()),
              row.starmapObjectId(),
              row.manual()));
      return;
    }
    linkChanger.change(
        new StarmapLinkChange(
            row.kind(),
            row.id(),
            StarmapLinkAction.SET,
            seen(candidate),
            null,
            candidate.action() == P4kReviewAction.JOIN_STORAGE_PLACE,
            row.starmapObjectId(),
            row.manual()));
  }

  /**
   * Returns the object a candidate offers, as the admin saw it.
   *
   * @param candidate the candidate
   * @return the object
   */
  @NotNull
  private static SeenStarmapObject seen(@NotNull P4kReviewCandidate candidate) {
    return new SeenStarmapObject(candidate.targetId(), Objects.requireNonNull(candidate.p4kGuid()));
  }

  /**
   * Reads the storage places.
   *
   * @return the places by station and by object
   */
  @NotNull
  private Placed placed() {
    return new Placed(
        uexStoragePlaceRows.storagePlacesByStation(),
        locationRepository.findStationStoragePlaces().stream()
            .collect(
                Collectors.toUnmodifiableMap(
                    StationStoragePlaceRow::getLocationId, StationStoragePlaceRow::getName)));
  }

  /**
   * Whether a case is one of the linker's, about a UEX location row.
   *
   * @param review the case
   * @return {@code true} for an ambiguous or missing starmap link
   */
  private static boolean isLinkCase(@NotNull P4kReviewCaseDto review) {
    return P4kStarmapLinker.REASONS.contains(review.reason());
  }

  /**
   * Recovers the UEX table recorded by the linker.
   *
   * @param review the location case
   * @return the supported source kind, if present
   */
  private static Optional<StarmapPlaceKind> kind(@NotNull P4kReviewCaseDto review) {
    for (StarmapPlaceKind kind : StarmapPlaceKind.values()) {
      if (kind.getTable().equals(review.className())) {
        return Optional.of(kind);
      }
    }
    return Optional.empty();
  }

  /**
   * Computes the readiness and eligible exact matches from the same current parent scope. A row an
   * admin linked is settled, and so is a linked row, unless the case is about its protected link,
   * whose current object is no candidate. When the object of the row's storage place left the game,
   * the import has doubted even a single match (REQ-P4K-116), so the case asks for a check.
   *
   * @param index the current request's UEX and P4K lookup
   * @param review the case
   * @param row the source location, if present
   * @param placed the storage places
   * @return the scope and exact evidence for the case
   */
  private static Match match(
      @NotNull P4kStarmapReviewIndex index,
      @NotNull P4kReviewCaseDto review,
      @Nullable StarmapPlaceRow row,
      @NotNull Placed placed) {
    boolean protectedLink = review.reason() == P4kReviewReason.STARMAP_LINK_PROTECTED;
    if (row == null || row.manual() || (row.starmapObjectId() != null && !protectedLink)) {
      return new Match(P4kReviewReadiness.BLOCKED, null, List.of());
    }
    UUID ancestor = index.ancestor(row);
    if (ancestor == null && row.kind() != StarmapPlaceKind.STAR_SYSTEM) {
      return new Match(P4kReviewReadiness.BLOCKED, null, List.of());
    }
    List<StarmapObject> exact =
        index.exact(row, ancestor).stream().filter(object -> placed.isTarget(row, object)).toList();
    boolean doubted = protectedLink && placed.hasLostObject(row, index);
    return new Match(
        exact.size() == 1 && !doubted
            ? P4kReviewReadiness.ACTIONABLE
            : P4kReviewReadiness.CHECK_REQUIRED,
        ancestor,
        exact);
  }

  /**
   * Builds the link action towards a target.
   *
   * @param tree the tree supplying the target path
   * @param object the target
   * @param placeObject the object the source's storage place stands for, or {@code null}
   * @param joined the name of the target's storage place that can take the source, or {@code null}
   * @param evidence what speaks for the target
   * @return the link proposal
   */
  private static P4kReviewCandidate candidate(
      @NotNull P4kStarmapTree tree,
      @NotNull StarmapObject object,
      @Nullable StarmapObject placeObject,
      @Nullable String joined,
      @NotNull List<P4kReviewEvidence> evidence) {
    StarmapObject left =
        placeObject == null || Objects.equals(placeObject.getId(), object.getId())
            ? null
            : placeObject;
    P4kReviewAction linkAction =
        joined == null ? P4kReviewAction.LINK_UEX_PLACE : P4kReviewAction.JOIN_STORAGE_PLACE;
    return new P4kReviewCandidate(
        left == null ? linkAction : P4kReviewAction.MOVE_STORAGE_PLACE,
        Objects.requireNonNull(object.getId()),
        object.getVersion(),
        left == null ? null : left.getVersion(),
        tree.path(object.getP4kUuid()),
        object.getClassName(),
        object.getP4kUuid(),
        null,
        List.of(),
        evidence,
        joined);
  }

  /**
   * The storage places a proposal has to respect.
   *
   * @param byStation the storage place of each city and space station that has one
   * @param names the name of each storage place by its starmap object
   */
  private record Placed(
      @NotNull Map<UUID, StationStoragePlaceRow> byStation, @NotNull Map<UUID, String> names) {

    /**
     * Whether a location can be linked to an object: not the one it links to, and for a location
     * with a storage place none that carries another one.
     *
     * @param row the location
     * @param object the object
     * @return {@code true} for a possible target
     */
    private boolean isTarget(@NotNull StarmapPlaceRow row, @NotNull StarmapObject object) {
      if (Objects.equals(object.getId(), row.starmapObjectId())) {
        return false;
      }
      StationStoragePlaceRow place = byStation.get(row.id());
      return place == null
          || place.getLocationId().equals(object.getId())
          || !names.containsKey(object.getId());
    }

    /**
     * Whether the object of a location's storage place left the game, marked as gone or not, or is
     * hidden.
     *
     * @param row the location
     * @param index the current request's UEX and P4K lookup
     * @return {@code false} also for a location without a storage place
     */
    private boolean hasLostObject(
        @NotNull StarmapPlaceRow row, @NotNull P4kStarmapReviewIndex index) {
      StationStoragePlaceRow place = byStation.get(row.id());
      return place != null && !index.isInGame(place.getLocationId());
    }

    /**
     * Names the storage place on an object that can take a location without one (REQ-P4K-036).
     *
     * @param row the location
     * @param object the object
     * @return the place's name, or {@code null} when the link touches no storage place
     */
    @Nullable
    private String joined(@NotNull StarmapPlaceRow row, @NotNull StarmapObject object) {
      return row.kind().isOnStoragePlaces() && !byStation.containsKey(row.id())
          ? names.get(Objects.requireNonNull(object.getId()))
          : null;
    }
  }

  /**
   * The evidence available for a UEX location in its current parent scope.
   *
   * @param readiness the category shown to the reviewer
   * @param ancestor the active parent scope when present
   * @param exact the eligible name and type matches in that scope
   */
  private record Match(
      @NotNull P4kReviewReadiness readiness,
      @Nullable UUID ancestor,
      @NotNull List<StarmapObject> exact) {}
}
