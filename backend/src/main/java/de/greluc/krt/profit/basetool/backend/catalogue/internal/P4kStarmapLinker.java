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
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kLocalisedText;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kRecord;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Stream;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.Unmodifiable;
import org.springframework.stereotype.Component;

/**
 * Links the nine UEX location tables to the starmap tree on APPLY (REQ-P4K-035, REQ-P4K-060,
 * ADR-0345, ADR-0395): each row the import owns links as {@link StarmapLinkRun} decides, parents
 * first. A row left unlinked counts as unmatched and opens a review case unless the case could
 * settle nothing; a row an admin linked or unlinked by hand is left alone. A city or space station
 * with a storage place only ever links to the object the place stands for: a run that would link it
 * elsewhere, or unlink it, opens a review case instead. When that object left the game, the run
 * names the new one the place follows its station to, or opens the case for several candidates
 * (REQ-P4K-116). A run closes the link cases it no longer finds.
 */
@Component
@RequiredArgsConstructor
public class P4kStarmapLinker {

  /** The kind the link cases and report rows belong to. */
  private static final P4kKind KIND = P4kKind.STARMAP_OBJECT;

  /** The reasons this linker owns. */
  static final List<P4kReviewReason> REASONS =
      List.of(
          P4kReviewReason.STARMAP_LINK_AMBIGUOUS,
          P4kReviewReason.STARMAP_LINK_NOT_FOUND,
          P4kReviewReason.STARMAP_LINK_PROTECTED);

  /** Prefixes the row a case GUID is derived from. */
  private static final String CASE_GUID_PREFIX = "starmap-link:";

  private final StarmapPlaceRows placeRows;
  private final LocationRepository locationRepository;
  private final UexStoragePlaceRows uexStoragePlaceRows;
  private final P4kRunResolvedCases runResolvedCases;
  private final StarmapRunHistory runHistory;

  /**
   * The outcome of linking the UEX location rows.
   *
   * @param storagePlaces what the links mean for the storage places
   * @param terminalsByPlace the UEX terminals by the GUID of the object at their place
   */
  record Links(
      @NotNull StoragePlaces storagePlaces,
      @NotNull @Unmodifiable Map<UUID, List<StarmapPlaceRow>> terminalsByPlace) {}

  /**
   * What the run's links mean for the storage places.
   *
   * @param moves the places whose object left the game and that follow their station to a new one
   * @param reviewed the places whose object left the game and that a link case was raised for
   * @param references the cities and space stations the places take as their own
   */
  record StoragePlaces(
      @NotNull @Unmodifiable List<P4kStoragePlaceFollower.Move> moves,
      @NotNull @Unmodifiable Set<UUID> reviewed,
      @NotNull @Unmodifiable List<UexStoragePlaceRows.NewReference> references) {}

  /**
   * What became of the places whose object left the game.
   *
   * @param moves the places that follow their station to a new object
   * @param reviewed the places a link case was raised for
   */
  private record GonePlaces(
      @NotNull @Unmodifiable List<P4kStoragePlaceFollower.Move> moves,
      @NotNull @Unmodifiable Set<UUID> reviewed) {}

  /**
   * Links every UEX location row, parents first.
   *
   * @param tree the starmap tree after the run's reconciliation
   * @param absence the objects that left the game
   * @param context the run
   * @return what the links mean for the storage places and the shops
   */
  @NotNull
  Links link(
      @NotNull P4kStarmapTree tree,
      @NotNull P4kStarmapAbsence absence,
      @NotNull P4kImportContext context) {
    Map<UUID, UUID> guidById = new HashMap<>();
    tree.all().stream()
        .filter(o -> o.getId() != null)
        .forEach(o -> guidById.put(o.getId(), o.getP4kUuid()));
    Map<StarmapPlaceKind, List<StarmapPlaceRow>> rows = new EnumMap<>(StarmapPlaceKind.class);
    for (StarmapPlaceKind kind : StarmapPlaceKind.values()) {
      rows.put(kind, placeRows.rows(kind));
    }
    Map<UUID, UUID> placeByGuid = storagePlaces(guidById);
    Set<UUID> carriers = Set.copyOf(placeByGuid.keySet());
    StarmapLinkRun run =
        new StarmapLinkRun(
            new StarmapCandidates(tree, absence.unlinkable()),
            new StarmapSoleMatch(tree, absence.unlinkable()),
            new StarmapCaseRules(
                tree, rows.getOrDefault(StarmapPlaceKind.TERMINAL, List.of()), carriers),
            rows.getOrDefault(StarmapPlaceKind.PLANET, List.of()));
    Map<UUID, StationStoragePlaceRow> places = uexStoragePlaceRows.storagePlacesByStation();
    LinkPass pass =
        new LinkPass(
            run,
            tree,
            guidById,
            placeGuids(places, guidById),
            absence,
            new EnumMap<>(StarmapPlaceKind.class),
            new HashSet<>(),
            new HashSet<>(),
            context);
    StarmapGonePlaces gone = new StarmapGonePlaces(places, guidById, absence.gone());
    GonePlaces outcome = new GonePlaces(List.of(), Set.of());
    for (StarmapPlaceKind kind : StarmapPlaceKind.values()) {
      for (StarmapPlaceRow row : rows.getOrDefault(kind, List.of())) {
        if (!gone.hold(row, run)) {
          run.record(row, row.manual() ? guidById.get(row.starmapObjectId()) : linkRow(row, pass));
        }
      }
      if (kind == StarmapPlaceKind.SPACE_STATION) {
        outcome = settle(gone, successors(gone, claimants(rows), pass), pass);
      }
    }
    if (context.isApply()) {
      pass.writes().forEach(placeRows::autoLink);
      runResolvedCases.settleWithin(
          KIND, REASONS, pass.found(), guid -> !pass.undecided().contains(guid), context.getNow());
    }
    return new Links(
        new StoragePlaces(
            outcome.moves(),
            outcome.reviewed(),
            uexStoragePlaceRows.newReferences(row -> placeByGuid.get(run.linkOf(row.id())))),
        run.terminalsByPlace(rows.getOrDefault(StarmapPlaceKind.TERMINAL, List.of())));
  }

  /**
   * Finds the new object each place without its object follows its station to.
   *
   * @param gone the places and their rows
   * @param claimants the outposts and points of interest an object may belong to as well
   * @param pass the run's state, with every city and space station decided
   * @return the object's GUID by place, none unless the run marks the vanished objects
   */
  @NotNull
  private Map<UUID, UUID> successors(
      @NotNull StarmapGonePlaces gone,
      @NotNull List<StarmapPlaceRow> claimants,
      @NotNull LinkPass pass) {
    UUID preceding = runHistory.precedingComparison(pass.context().getRunId());
    if (preceding == null || !pass.absence().marked()) {
      return Map.of();
    }
    return gone.successors(
        place -> pass.isLastListedBy(place, preceding),
        pass.tree()::isAdded,
        pass.run(),
        claimants);
  }

  /**
   * Lists the outposts and points of interest the import links, which it decides after the cities
   * and space stations.
   *
   * @param rows the rows by table
   * @return the rows without those an admin linked
   */
  @NotNull
  @Unmodifiable
  private static List<StarmapPlaceRow> claimants(
      @NotNull Map<StarmapPlaceKind, List<StarmapPlaceRow>> rows) {
    return Stream.of(StarmapPlaceKind.OUTPOST, StarmapPlaceKind.POI)
        .flatMap(kind -> rows.getOrDefault(kind, List.of()).stream())
        .filter(row -> !row.manual())
        .toList();
  }

  /**
   * Links the rows of the places whose object left the game to the new object their place follows
   * them to. A place without one keeps its rows' links; when they match objects nonetheless, it
   * raises one link case, else, and when an admin closed that case before, its storage case follows
   * (REQ-P4K-088).
   *
   * @param gone the places and their rows
   * @param successors the GUID of the new object of each place that has one
   * @param pass the run's state
   * @return the moves and the places up for review
   */
  @NotNull
  private static GonePlaces settle(
      @NotNull StarmapGonePlaces gone,
      @NotNull Map<UUID, UUID> successors,
      @NotNull LinkPass pass) {
    List<P4kStoragePlaceFollower.Move> moves = new ArrayList<>();
    Set<UUID> reviewed = new HashSet<>();
    for (StarmapGonePlaces.Held held : gone.places()) {
      UUID place = held.place().getLocationId();
      UUID next = successors.get(place);
      StarmapObject object = pass.tree().object(pass.guidById().get(place));
      StarmapObject successor = pass.tree().object(next);
      if (object == null || successor == null) {
        StarmapPlaceRow matched = held.reviewRow();
        if (matched != null) {
          if (pass.review(new PlaceRecord(matched), P4kReviewReason.STARMAP_LINK_PROTECTED)) {
            reviewed.add(place);
          }
        }
        held.rows()
            .forEach(row -> pass.run().record(row, pass.guidById().get(row.starmapObjectId())));
      } else {
        moves.add(
            new P4kStoragePlaceFollower.Move(place, held.place().getName(), object, successor));
        held.rows()
            .forEach(row -> {
              pass.write(new PlaceRecord(row), next);
              pass.run().record(row, next);
            });
      }
    }
    return new GonePlaces(List.copyOf(moves), Set.copyOf(reviewed));
  }

  /**
   * Derives the stable GUID of a row's link case.
   *
   * @param kind the table
   * @param rowId the row
   * @return a name-based UUID of the row
   */
  @NotNull
  static UUID caseGuid(@NotNull StarmapPlaceKind kind, @NotNull UUID rowId) {
    return P4kRunResolvedCases.caseGuid(CASE_GUID_PREFIX + kind.name() + ":" + rowId);
  }

  /**
   * Links one row the import owns, reporting a changed link, an unmatched row and its case; a row
   * with a storage place links to no object but the place's. While the run cannot tell whether that
   * object left the game, it neither opens nor closes a case of the row.
   *
   * @param row the row
   * @param pass the run's state
   * @return the GUID the row links to after the run, or {@code null}
   */
  @Nullable
  private static UUID linkRow(@NotNull StarmapPlaceRow row, @NotNull LinkPass pass) {
    StarmapLinkRun.Decision decision = pass.run().decide(row);
    UUID target = decision.target();
    UUID current = pass.guidById().get(row.starmapObjectId());
    PlaceRecord record = new PlaceRecord(row);
    if (!Objects.equals(current, target)) {
      if (pass.placeGuids().containsKey(row.id())
          && !Objects.equals(pass.placeGuids().get(row.id()), target)) {
        if (pass.absence().isUndecided(pass.placeGuids().get(row.id()))) {
          pass.undecided().add(record.caseGuid());
        } else {
          pass.review(record, P4kReviewReason.STARMAP_LINK_PROTECTED);
        }
        return current;
      }
      pass.write(record, target);
    }
    if (target == null) {
      pass.report().unmatched(KIND, record);
      P4kReviewReason reason = decision.caseReason();
      if (reason != null) {
        pass.review(record, reason);
      }
    }
    return target;
  }

  /**
   * Returns the storage places by the starmap object they sit on.
   *
   * @param guidById the GUIDs of the stored objects by id
   * @return the places by the GUID of their object, for the objects the tree holds
   */
  @NotNull
  private Map<UUID, UUID> storagePlaces(@NotNull Map<UUID, UUID> guidById) {
    Map<UUID, UUID> places = new HashMap<>();
    for (UUID placeId : locationRepository.findAllIds()) {
      UUID guid = guidById.get(placeId);
      if (guid != null) {
        places.put(guid, placeId);
      }
    }
    return places;
  }

  /**
   * Returns the starmap object each city and space station with a storage place belongs to.
   *
   * @param places the storage places by their city and space-station rows
   * @param guidById the GUIDs of the stored objects by id
   * @return the GUID of the place's object by the id of the city or space station row
   */
  @NotNull
  private static Map<UUID, UUID> placeGuids(
      @NotNull Map<UUID, StationStoragePlaceRow> places, @NotNull Map<UUID, UUID> guidById) {
    Map<UUID, UUID> guids = new HashMap<>();
    places.forEach((station, place) -> guids.put(station, guidById.get(place.getLocationId())));
    return guids;
  }

  /**
   * The state of one linking run.
   *
   * @param run the run's decisions
   * @param tree the starmap tree
   * @param guidById the GUIDs of the stored objects by id
   * @param placeGuids the starmap object of the storage place of each city and space station row
   *     that has one
   * @param absence the objects that left the game
   * @param writes the links the APPLY writes by table and row, extended while it links
   * @param found the cases the run found, extended while it links
   * @param undecided the GUIDs of the cases the run could not judge, extended while it links
   * @param context the import run
   */
  private record LinkPass(
      @NotNull StarmapLinkRun run,
      @NotNull P4kStarmapTree tree,
      @NotNull Map<UUID, UUID> guidById,
      @NotNull Map<UUID, UUID> placeGuids,
      @NotNull P4kStarmapAbsence absence,
      @NotNull Map<StarmapPlaceKind, Map<UUID, UUID>> writes,
      @NotNull Set<P4kRunResolvedCases.Found> found,
      @NotNull Set<UUID> undecided,
      @NotNull P4kImportContext context) {

    /**
     * Whether a run is the last one that listed the object of a storage place.
     *
     * @param place the place
     * @param runId the run
     * @return {@code true} when no later run listed it
     */
    boolean isLastListedBy(@NotNull UUID place, @NotNull UUID runId) {
      StarmapObject object = tree.object(guidById.get(place));
      return object != null && runId.equals(object.getP4kSeenRunId());
    }

    /**
     * Returns the change report of the run.
     *
     * @return the report
     */
    @NotNull
    P4kImportReport report() {
      return context.getReport();
    }

    /**
     * Reports a row's new link and keeps it for the APPLY to write.
     *
     * @param record the row
     * @param target the GUID of the object it links to, or {@code null} to unlink it
     */
    void write(@NotNull PlaceRecord record, @Nullable UUID target) {
      StarmapPlaceRow row = record.row();
      UUID current = guidById.get(row.starmapObjectId());
      report()
          .changed(
              KIND,
              record,
              row.kind().getTable() + ".starmap_object_id",
              current == null ? null : current.toString(),
              target == null ? null : target.toString());
      StarmapObject object = tree.object(target);
      writes
          .computeIfAbsent(row.kind(), _ -> new LinkedHashMap<>())
          .put(row.id(), object == null ? null : object.getId());
    }

    /**
     * Raises a row's review case.
     *
     * @param record the row
     * @param reason why it is up for review
     * @return {@code false} when an admin closed the case, so it stays closed
     */
    boolean review(@NotNull PlaceRecord record, @NotNull P4kReviewReason reason) {
      found.add(new P4kRunResolvedCases.Found(record.caseGuid(), reason));
      return report().review(KIND, record, record.caseGuid(), reason, null);
    }
  }

  /**
   * A UEX location row as its report rows and review case name it: its table as class name, its UEX
   * name as name, which is no game text.
   *
   * @param row the row
   */
  private record PlaceRecord(@NotNull StarmapPlaceRow row) implements P4kRecord {

    /**
     * Returns the case GUID of the row.
     *
     * @return the GUID
     */
    @NotNull
    UUID caseGuid() {
      return P4kStarmapLinker.caseGuid(row.kind(), row.id());
    }

    @Override
    public @NotNull String guid() {
      return caseGuid().toString();
    }

    @Override
    public @NotNull String className() {
      return row.kind().getTable();
    }

    @Override
    public @Nullable String recordPath() {
      return null;
    }

    @Override
    public @NotNull P4kLocalisedText name() {
      return P4kLocalisedText.unattested(null, row.name(), null);
    }
  }
}
