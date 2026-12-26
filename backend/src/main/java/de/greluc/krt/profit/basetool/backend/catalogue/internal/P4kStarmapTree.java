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

import java.util.ArrayDeque;
import java.util.Collection;
import java.util.Deque;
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
 * The starmap tree after a run's reconciliation, keyed by P4K GUID: every stored object plus the
 * ones the run adds, which a preview holds unsaved and without an id. Parents are kept by GUID so a
 * preview can walk the tree it would write.
 *
 * @param objects every object by its GUID
 * @param parents each object's parent GUID, absent for a root
 * @param facts what each object is matched by after the run
 */
record P4kStarmapTree(
    @NotNull @Unmodifiable Map<UUID, StarmapObject> objects,
    @NotNull @Unmodifiable Map<UUID, UUID> parents,
    @NotNull @Unmodifiable Map<UUID, StarmapMatchFacts> facts) {

  /**
   * Copies the maps.
   *
   * @param objects every object by its GUID
   * @param parents each object's parent GUID
   * @param facts what each object is matched by after the run
   */
  P4kStarmapTree {
    objects = Map.copyOf(objects);
    parents = Map.copyOf(parents);
    facts = Map.copyOf(facts);
  }

  /**
   * Builds the tree after a run.
   *
   * @param objects every object by its GUID
   * @param parents each object's parent GUID
   * @param listed what the objects the run lists are matched by
   * @return the tree, whose other objects are matched by what they store
   */
  @NotNull
  static P4kStarmapTree of(
      @NotNull Map<UUID, StarmapObject> objects,
      @NotNull Map<UUID, UUID> parents,
      @NotNull Map<UUID, StarmapMatchFacts> listed) {
    Map<UUID, StarmapMatchFacts> facts = new HashMap<>(listed);
    objects.forEach(
        (guid, object) -> facts.computeIfAbsent(guid, _ -> StarmapMatchFacts.stored(object)));
    return new P4kStarmapTree(objects, parents, facts);
  }

  /**
   * Builds a GUID-keyed tree from objects and their persisted parent ids.
   *
   * @param stored the stored objects
   * @return the stored tree
   */
  static P4kStarmapTree stored(@NotNull List<StarmapObject> stored) {
    Map<UUID, StarmapObject> byGuid = new HashMap<>();
    Map<UUID, UUID> guidsById = new HashMap<>();
    Map<UUID, UUID> parentGuids = new HashMap<>();
    stored.forEach(object -> {
      byGuid.put(object.getP4kUuid(), object);
      guidsById.put(object.getId(), object.getP4kUuid());
    });
    for (StarmapObject object : stored) {
      UUID parentGuid = guidsById.get(object.getParentId());
      if (parentGuid != null) {
        parentGuids.put(object.getP4kUuid(), parentGuid);
      }
    }
    return of(byGuid, parentGuids, Map.of());
  }

  /**
   * Lists an object's named ancestors from the root to the object.
   *
   * @param guid the stored object's P4K GUID
   * @return the display path
   */
  @NotNull
  String path(@NotNull UUID guid) {
    Deque<String> segments = new ArrayDeque<>();
    Set<UUID> visited = new HashSet<>();
    UUID current = guid;
    while (current != null && visited.add(current)) {
      StarmapObject object = objects.get(current);
      if (object != null) {
        segments.addFirst(objectLabel(object));
      }
      current = parents.get(current);
    }
    return String.join(" / ", segments);
  }

  /**
   * Names an object with its English name, class or GUID.
   *
   * @param object the object
   * @return its display label
   */
  @NotNull
  static String objectLabel(@NotNull StarmapObject object) {
    if (object.getName() != null && !object.getName().isBlank()) {
      return object.getName();
    }
    if (object.getClassName() != null && !object.getClassName().isBlank()) {
      return object.getClassName();
    }
    return object.getP4kUuid().toString();
  }

  /**
   * Returns every object.
   *
   * @return the objects
   */
  @NotNull
  @Unmodifiable
  Collection<StarmapObject> all() {
    return objects.values();
  }

  /**
   * Lists the objects a UEX location row may link to.
   *
   * @param gone the GUIDs of the objects the run marks as gone
   * @return the facts of the other objects that neither left the game nor are hidden
   */
  @NotNull
  @Unmodifiable
  List<StarmapMatchFacts> linkable(@NotNull Set<UUID> gone) {
    return facts.values().stream()
        .filter(object -> !object.retired() && !gone.contains(object.guid()))
        .toList();
  }

  /**
   * Returns an object.
   *
   * @param guid the GUID, or {@code null}
   * @return the object, or {@code null} when the tree holds none
   */
  @Nullable
  StarmapObject object(@Nullable UUID guid) {
    return guid == null ? null : objects.get(guid);
  }

  /**
   * Whether the run adds an object, which had no row before it.
   *
   * @param guid the object
   * @return {@code false} also for an object the tree does not hold
   */
  boolean isAdded(@NotNull UUID guid) {
    StarmapMatchFacts object = facts.get(guid);
    return object != null && object.added();
  }

  /**
   * Whether an object lies below another one, at any depth.
   *
   * @param guid the object
   * @param ancestor the presumed ancestor
   * @return {@code true} when the ancestor is on the object's parent chain
   */
  boolean isBelow(@NotNull UUID guid, @NotNull UUID ancestor) {
    Set<UUID> visited = new HashSet<>();
    UUID current = parents.get(guid);
    while (current != null && visited.add(current)) {
      if (current.equals(ancestor)) {
        return true;
      }
      current = parents.get(current);
    }
    return false;
  }

  /**
   * Tells whether an object lies below another one, as far as the run confirms the parents between
   * them.
   *
   * @param guid the object
   * @param ancestor the presumed ancestor
   * @return the object's place; {@link Reach#OPEN} when the parent chain passes an object whose
   *     parent the run does not confirm, or runs in a circle
   */
  @NotNull
  Reach reach(@NotNull UUID guid, @NotNull UUID ancestor) {
    Set<UUID> visited = new HashSet<>();
    UUID current = guid;
    while (!current.equals(ancestor)) {
      StarmapMatchFacts object = facts.get(current);
      if (!visited.add(current) || object == null || object.lacks(StarmapMatchFacts.Fact.PARENT)) {
        return Reach.OPEN;
      }
      UUID parent = parents.get(current);
      if (parent == null) {
        return Reach.ELSEWHERE;
      }
      current = parent;
    }
    return Reach.BELOW;
  }

  /**
   * Whether an object that left the game may have been in a star system by its stored parents. A
   * star system of the same name counts as the same one, as it may have got a new GUID since.
   *
   * @param guid the object
   * @param system the star system
   * @return {@code false} only when its parents lead to star systems of other names alone
   */
  boolean mayHaveBeenIn(@NotNull UUID guid, @NotNull UUID system) {
    StarmapMatchFacts wanted = facts.get(system);
    String name = wanted == null ? null : StarmapNames.compact(wanted.name());
    Set<UUID> visited = new HashSet<>();
    boolean elsewhere = false;
    for (UUID at = guid; at != null && visited.add(at); at = parents.get(at)) {
      if (at.equals(system)) {
        return true;
      }
      StarmapMatchFacts object = facts.get(at);
      if (object != null && StarmapPlaceKind.STAR_SYSTEM.accepts(object.type())) {
        String other = StarmapNames.compact(object.name());
        if (other == null || other.equals(name)) {
          return true;
        }
        elsewhere = true;
      }
    }
    return !elsewhere;
  }

  /** Where an object lies relative to a presumed ancestor. */
  enum Reach {
    /** Below the ancestor, or the ancestor itself. */
    BELOW,
    /** Below another root. */
    ELSEWHERE,
    /** Below the ancestor or elsewhere; the run does not confirm which. */
    OPEN
  }
}
