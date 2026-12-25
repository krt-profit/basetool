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

import de.greluc.krt.profit.basetool.backend.catalogue.internal.StarmapMatchFacts.Fact;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.Unmodifiable;

/**
 * Finds the starmap objects a UEX location row may link to (REQ-P4K-035). Each name of {@link
 * StarmapNameKeys#names} is tried in turn, by its normalised form, else by its compact form; its
 * objects of the row's type families are looked for below the row's nearest linked parent, else
 * below each further linked parent up to the star system, else the one object of the name in the
 * star system of any type is taken. A row still without a candidate takes the one object of its
 * type families in the star system whose name equals its own with {@code o} read as {@code 0}, else
 * the one below its nearest linked parent whose name is its own plus whole trailing words, or the
 * other way round. Of several candidates the only placed one wins. A stamped or hidden object is
 * never a candidate. The objects are read as they are after the run ({@link StarmapMatchFacts}).
 */
final class StarmapCandidates {

  private final P4kStarmapTree tree;
  private final Map<String, List<StarmapMatchFacts>> byName = new HashMap<>();
  private final Map<String, List<StarmapMatchFacts>> byCompact = new HashMap<>();
  private final Map<String, List<StarmapMatchFacts>> byFolded = new HashMap<>();

  /** The objects whose name the catalogue may state but does not give. */
  private final List<StarmapMatchFacts> unnamed = new ArrayList<>();

  /**
   * Indexes the objects of a tree a row can link to by their name forms.
   *
   * @param tree the starmap tree after the run's reconciliation
   * @param gone the GUIDs of the objects the run marks as gone, which nothing links to
   */
  StarmapCandidates(@NotNull P4kStarmapTree tree, @NotNull Set<UUID> gone) {
    this.tree = tree;
    for (StarmapMatchFacts object : tree.facts().values()) {
      if (!object.retired() && !gone.contains(object.guid())) {
        index(byName, StarmapNames.normalise(object.name()), object);
        index(byCompact, StarmapNames.compact(object.name()), object);
        index(byFolded, StarmapNameKeys.folded(object.name()), object);
        if (object.lacks(Fact.NAME)) {
          unnamed.add(object);
        }
      }
    }
  }

  /**
   * Finds the candidates of a row.
   *
   * @param row the row
   * @param scopes the GUIDs of the row's linked parents, nearest first and its star system last;
   *     empty for a star system row, whose candidates are every object of its name and type
   * @return the GUIDs of the candidates: one links, several are ambiguous, none is no hit
   */
  @NotNull
  @Unmodifiable
  List<UUID> find(@NotNull StarmapPlaceRow row, @NotNull List<UUID> scopes) {
    List<StarmapMatchFacts> found = byNames(row, scopes);
    return guids(
        !found.isEmpty() || scopes.isEmpty()
            ? found
            : spelledApart(row, scopes.getFirst(), scopes.getLast()));
  }

  /**
   * Finds the objects that may be further candidates of a row, or the row's real one, but lack a
   * fact the catalogue may state: those of the row's names, those of another spelling of its name
   * when only such a spelling can match, and those without a name of the row's type families.
   *
   * @param row the row
   * @param scopes the GUIDs of the row's linked parents, nearest first and its star system last
   * @return the GUIDs of the objects, none for a row without a scope
   */
  @NotNull
  @Unmodifiable
  Set<UUID> doubtful(@NotNull StarmapPlaceRow row, @NotNull List<UUID> scopes) {
    if (scopes.isEmpty()) {
      return Set.of();
    }
    UUID system = scopes.getLast();
    List<StarmapMatchFacts> found = byNames(row, scopes);
    boolean typed = !found.isEmpty() && typed(row, found).size() == found.size();
    Stream<StarmapMatchFacts> named =
        StarmapNameKeys.names(row).stream()
            .flatMap(name -> named(name).stream())
            .filter(object -> !typed || mayBeOfType(row, object));
    Stream<StarmapMatchFacts> spelled =
        found.isEmpty()
            ? Stream.concat(
                    folded(row).stream(),
                    extensions(row.name()).stream()
                        .filter(object -> mayLieBelow(object, scopes.getFirst(), system)))
                .filter(object -> mayBeOfType(row, object))
            : Stream.empty();
    return Stream.of(named, spelled, unnamed.stream().filter(object -> mayBeOfType(row, object)))
        .flatMap(Function.identity())
        .filter(object -> !object.unread().isEmpty() || tree.isDetached(object.guid()))
        .filter(object -> mayLieBelow(object, system, system))
        .map(StarmapMatchFacts::guid)
        .collect(Collectors.toUnmodifiableSet());
  }

  /**
   * Finds the candidates of a row by its names.
   *
   * @param row the row
   * @param scopes the GUIDs of the row's linked parents, empty for a star system row
   * @return the candidates of the first name that has any
   */
  @NotNull
  private List<StarmapMatchFacts> byNames(
      @NotNull StarmapPlaceRow row, @NotNull List<UUID> scopes) {
    UUID system = scopes.isEmpty() ? null : scopes.getLast();
    for (String name : StarmapNameKeys.names(row)) {
      List<StarmapMatchFacts> named = named(name);
      List<StarmapMatchFacts> typed = typed(row, named);
      List<StarmapMatchFacts> found = system == null ? placed(typed) : nearestScope(typed, scopes);
      if (!found.isEmpty()) {
        return found;
      }
      List<StarmapMatchFacts> anyType = system == null ? List.of() : placed(below(named, system));
      if (anyType.size() == 1) {
        return anyType;
      }
    }
    return List.of();
  }

  /**
   * Finds a row's one candidate by a spelling of its name: with {@code o} read as {@code 0} in the
   * star system, else by whole trailing words below the nearest linked parent.
   *
   * @param row the row
   * @param nearest the GUID of the row's nearest linked parent
   * @param system the GUID of the row's star system
   * @return the one candidate, or nothing
   */
  @NotNull
  private List<StarmapMatchFacts> spelledApart(
      @NotNull StarmapPlaceRow row, @NotNull UUID nearest, @NotNull UUID system) {
    List<StarmapMatchFacts> byDigits = placed(below(typed(row, folded(row)), system));
    if (byDigits.size() == 1) {
      return byDigits;
    }
    List<StarmapMatchFacts> byWords = placed(below(typed(row, extensions(row.name())), nearest));
    return byWords.size() == 1 ? byWords : List.of();
  }

  /**
   * Returns the objects whose name is a row's with {@code o} read as {@code 0}.
   *
   * @param row the row
   * @return the objects, empty for a name without a digit
   */
  @NotNull
  private List<StarmapMatchFacts> folded(@NotNull StarmapPlaceRow row) {
    String folded = StarmapNameKeys.folded(row.name());
    return folded == null ? List.of() : byFolded.getOrDefault(folded, List.of());
  }

  /**
   * Returns the objects of a name: by its normalised form, else by its compact form.
   *
   * @param name the name
   * @return the objects, empty when neither form names one
   */
  @NotNull
  private List<StarmapMatchFacts> named(@NotNull String name) {
    String normalised = StarmapNames.normalise(name);
    List<StarmapMatchFacts> exact =
        normalised == null ? List.of() : byName.getOrDefault(normalised, List.of());
    if (!exact.isEmpty()) {
      return exact;
    }
    String compact = StarmapNames.compact(name);
    return compact == null ? List.of() : byCompact.getOrDefault(compact, List.of());
  }

  /**
   * Returns the objects whose normalised name is a row's plus whole trailing words, or the other
   * way round.
   *
   * @param name the row's name, or {@code null}
   * @return the objects
   */
  @NotNull
  private List<StarmapMatchFacts> extensions(@Nullable String name) {
    String normalised = StarmapNames.normalise(name);
    if (normalised == null) {
      return new ArrayList<>();
    }
    List<StarmapMatchFacts> objects = new ArrayList<>();
    byName.forEach((other, named) -> {
      if (StarmapNameKeys.extendsByWords(normalised, other)) {
        objects.addAll(named);
      }
    });
    return objects;
  }

  /**
   * Returns the objects below the nearest scope that holds any.
   *
   * @param objects the objects
   * @param scopes the scopes, nearest first
   * @return the placed-first objects below the first scope holding one, or nothing
   */
  @NotNull
  private List<StarmapMatchFacts> nearestScope(
      @NotNull List<StarmapMatchFacts> objects, @NotNull List<UUID> scopes) {
    for (UUID scope : scopes) {
      List<StarmapMatchFacts> found = placed(below(objects, scope));
      if (!found.isEmpty()) {
        return found;
      }
    }
    return List.of();
  }

  /**
   * Keeps the objects of a row's type families.
   *
   * @param row the row
   * @param objects the objects
   * @return the objects the row's table accepts
   */
  @NotNull
  private static List<StarmapMatchFacts> typed(
      @NotNull StarmapPlaceRow row, @NotNull List<StarmapMatchFacts> objects) {
    return objects.stream().filter(o -> row.kind().accepts(o.type())).toList();
  }

  /**
   * Whether a row's table accepts an object's type, or would accept the type the object lacks.
   *
   * @param row the row
   * @param object the object
   * @return {@code false} for a known type of another table
   */
  private static boolean mayBeOfType(
      @NotNull StarmapPlaceRow row, @NotNull StarmapMatchFacts object) {
    return object.lacks(Fact.TYPE) || row.kind().accepts(object.type());
  }

  /**
   * Whether an object lies below a scope, or may because its parent chain has an open end that is
   * not known to lie within the star system.
   *
   * @param object the object
   * @param scope the scope's GUID
   * @param system the GUID of the star system the scope lies in
   * @return {@code false} for an object known to lie elsewhere
   */
  private boolean mayLieBelow(
      @NotNull StarmapMatchFacts object, @NotNull UUID scope, @NotNull UUID system) {
    return tree.isBelow(object.guid(), scope)
        || (tree.isDetached(object.guid()) && !tree.isBelow(object.guid(), system));
  }

  /**
   * Keeps the objects below a scope, at any depth.
   *
   * @param objects the objects
   * @param scope the scope's GUID
   * @return the objects below it
   */
  @NotNull
  private List<StarmapMatchFacts> below(
      @NotNull List<StarmapMatchFacts> objects, @NotNull UUID scope) {
    return objects.stream().filter(o -> tree.isBelow(o.guid(), scope)).toList();
  }

  /**
   * Narrows several objects to the only one the catalogue placed, as an unplaced record is a
   * duplicate of the placed one.
   *
   * @param objects the objects
   * @return the one placed object when exactly one of several is placed, else the objects
   */
  @NotNull
  private static List<StarmapMatchFacts> placed(@NotNull List<StarmapMatchFacts> objects) {
    if (objects.size() < 2) {
      return objects;
    }
    List<StarmapMatchFacts> placed = objects.stream().filter(StarmapMatchFacts::placed).toList();
    return placed.size() == 1 ? placed : objects;
  }

  /**
   * Returns the GUIDs of objects.
   *
   * @param objects the objects
   * @return their GUIDs
   */
  @NotNull
  @Unmodifiable
  private static List<UUID> guids(@NotNull List<StarmapMatchFacts> objects) {
    return objects.stream().map(StarmapMatchFacts::guid).toList();
  }

  /**
   * Adds an object to an index under a key.
   *
   * @param index the index
   * @param key the key, or {@code null} to leave the object out
   * @param object the object
   */
  private static void index(
      @NotNull Map<String, List<StarmapMatchFacts>> index,
      @Nullable String key,
      @NotNull StarmapMatchFacts object) {
    if (key != null) {
      index.computeIfAbsent(key, _ -> new ArrayList<>()).add(object);
    }
  }
}
