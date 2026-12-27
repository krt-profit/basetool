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

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.Unmodifiable;

/**
 * Decides the links of one run's UEX location rows, parents first (REQ-P4K-035, REQ-P4K-060). A
 * terminal is never name-matched: its place is its nearest linked parent. A row of a star system
 * that links to no object links nothing. An orbit that shares its UEX id with a planet takes that
 * planet's link, and any other orbit links nothing. None of these opens a case. Every other row
 * links to its one candidate ({@link StarmapCandidates}); without one it opens a case unless {@link
 * StarmapCaseRules} says the case could settle nothing.
 */
final class StarmapLinkRun {

  private final StarmapCandidates candidates;
  private final StarmapSoleMatch soleMatch;
  private final StarmapCaseRules caseRules;

  /** The planet rows by UEX id, the twins of the orbits that share it. */
  private final Map<Integer, UUID> planetRowsByUexId = new HashMap<>();

  /** The links of the rows decided so far, by star system and name, for their children. */
  private final StarmapParentLinks<UUID> linked = new StarmapParentLinks<>();

  /** The links of the rows decided so far, by row. */
  private final Map<UUID, UUID> linkByRow = new HashMap<>();

  /**
   * The rows decided so far by the objects that may be theirs, whether they link to them or not:
   * those the import finds for them and the only one of their names.
   */
  private final Map<UUID, Set<UUID>> rowsByMatch = new HashMap<>();

  /**
   * Starts a run.
   *
   * @param candidates the candidate finder over the run's tree
   * @param soleMatch the finder of an object beyond doubt over the run's tree
   * @param caseRules the rules for a row left unlinked
   * @param planets the UEX planet rows
   */
  StarmapLinkRun(
      @NotNull StarmapCandidates candidates,
      @NotNull StarmapSoleMatch soleMatch,
      @NotNull StarmapCaseRules caseRules,
      @NotNull List<StarmapPlaceRow> planets) {
    this.candidates = candidates;
    this.soleMatch = soleMatch;
    this.caseRules = caseRules;
    for (StarmapPlaceRow planet : planets) {
      Integer uexId = planet.uexId();
      if (uexId != null) {
        planetRowsByUexId.put(uexId, planet.id());
      }
    }
  }

  /**
   * Decides the link of a row the import owns and notes what the row matches; the rows of the kinds
   * before it must be recorded.
   *
   * @param row the row
   * @return the object it links to and the case it opens without one
   */
  @NotNull
  Decision decide(@NotNull StarmapPlaceRow row) {
    Map<StarmapPlaceKind, Map<String, UUID>> links = linked.byKind();
    if (row.kind() == StarmapPlaceKind.TERMINAL
        || (row.kind() != StarmapPlaceKind.STAR_SYSTEM && row.starSystemLink(links) == null)) {
      return new Decision(null, List.of(), null);
    }
    if (row.kind() == StarmapPlaceKind.ORBIT) {
      UUID twin = planetTwin(row);
      return new Decision(twin == null ? null : linkByRow.get(twin), List.of(), null);
    }
    List<UUID> found = candidates.find(row, row.linkedParents(links));
    found.forEach(guid -> claim(row, guid));
    UUID certain = certain(row);
    if (certain != null) {
      claim(row, certain);
    }
    if (found.size() == 1) {
      return new Decision(found.getFirst(), found, null);
    }
    if (!caseRules.opensCase(row, found)) {
      return new Decision(null, found, null);
    }
    return new Decision(
        null,
        found,
        found.isEmpty()
            ? P4kReviewReason.STARMAP_LINK_NOT_FOUND
            : P4kReviewReason.STARMAP_LINK_AMBIGUOUS);
  }

  /**
   * Notes that an object may be a row's.
   *
   * @param row the row
   * @param guid the object
   */
  private void claim(@NotNull StarmapPlaceRow row, @NotNull UUID guid) {
    rowsByMatch.computeIfAbsent(guid, _ -> new HashSet<>()).add(row.id());
  }

  /**
   * Finds the only object that may be a row's by its names ({@link StarmapSoleMatch}).
   *
   * @param row the row; the rows of the kinds before it must be recorded
   * @return the object's GUID, or {@code null} for none and for a row whose star system links to no
   *     object
   */
  @Nullable
  UUID certain(@NotNull StarmapPlaceRow row) {
    UUID system = row.starSystemLink(linked.byKind());
    return system == null ? null : soleMatch.find(row, system);
  }

  /**
   * Whether an object that left the game or is hidden may have been a row's as well ({@link
   * StarmapSoleMatch#hasUnsettledNamesake}).
   *
   * @param row the row; the rows of the kinds before it must be recorded
   * @param own the GUID of the object the row's storage place stands for
   * @return {@code true} for a doubt, also for a row whose star system links to no object
   */
  boolean isRivalled(@NotNull StarmapPlaceRow row, @NotNull UUID own) {
    UUID system = row.starSystemLink(linked.byKind());
    return system == null || soleMatch.hasUnsettledNamesake(row, system, own);
  }

  /**
   * Whether an object may be a row's by its names, its type and its star system, also for a row
   * that is not decided yet.
   *
   * @param row the row; the star systems must be recorded
   * @param guid the object
   * @return {@code false} also for a row whose star system links to no object
   */
  boolean mayMatch(@NotNull StarmapPlaceRow row, @NotNull UUID guid) {
    UUID system = row.starSystemLink(linked.byKind());
    return system != null && soleMatch.mayBe(row, system, guid);
  }

  /**
   * Records a row's link after the run, so the rows of later kinds find it as their parent.
   *
   * @param row the row
   * @param link the GUID it links to, or {@code null}
   */
  void record(@NotNull StarmapPlaceRow row, @Nullable UUID link) {
    if (link != null) {
      linked.put(row, link);
      linkByRow.put(row.id(), link);
    }
  }

  /**
   * Groups terminals by the object of their place after the run: the one a terminal links to, else
   * that of its nearest linked UEX parent (REQ-P4K-043).
   *
   * @param terminals the terminals; every row must be recorded
   * @return the terminals by the object's GUID; a terminal without a linked place is left out
   */
  @NotNull
  @Unmodifiable
  Map<UUID, List<StarmapPlaceRow>> terminalsByPlace(@NotNull List<StarmapPlaceRow> terminals) {
    Map<StarmapPlaceKind, Map<String, UUID>> links = linked.byKind();
    Map<UUID, List<StarmapPlaceRow>> byPlace = new HashMap<>();
    for (StarmapPlaceRow terminal : terminals) {
      UUID own = linkOf(terminal.id());
      UUID place = own == null ? terminal.nearestLinkedParent(links) : own;
      if (place != null) {
        byPlace.computeIfAbsent(place, _ -> new ArrayList<>()).add(terminal);
      }
    }
    return Map.copyOf(byPlace);
  }

  /**
   * Whether an object may be that of a row decided so far other than the given ones, whatever that
   * row links to.
   *
   * @param guid the object
   * @param rows the ids of the rows to leave out
   * @return {@code true} when another row may belong to the object
   */
  boolean isMatchedBeside(@NotNull UUID guid, @NotNull Set<UUID> rows) {
    return !rows.containsAll(rowsByMatch.getOrDefault(guid, Set.of()));
  }

  /**
   * Returns the link a row has after the run.
   *
   * @param rowId the row
   * @return the GUID of the object it links to, or {@code null}
   */
  @Nullable
  UUID linkOf(@NotNull UUID rowId) {
    return linkByRow.get(rowId);
  }

  /**
   * Returns the planet row an orbit shares its UEX id with.
   *
   * @param orbit the orbit row
   * @return the planet row's id, or {@code null} when the orbit is no planet
   */
  @Nullable
  private UUID planetTwin(@NotNull StarmapPlaceRow orbit) {
    Integer uexId = orbit.uexId();
    return uexId == null ? null : planetRowsByUexId.get(uexId);
  }

  /**
   * A row's decided link.
   *
   * @param target the GUID of the object the row links to, or {@code null}
   * @param found the GUIDs of the objects its names match; empty for a row that is not matched by
   *     name
   * @param caseReason the review case an unlinked row opens, or {@code null} for none
   */
  record Decision(
      @Nullable UUID target,
      @NotNull @Unmodifiable List<UUID> found,
      @Nullable P4kReviewReason caseReason) {}
}
