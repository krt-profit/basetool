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

import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kLocalisedText;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kSourced;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kStarmapObjectDto;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.stream.IntStream;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.Unmodifiable;

/**
 * What a UEX location row matches a starmap object by (REQ-P4K-035), as the object holds it after
 * the run. A preview writes nothing onto the stored rows, so it reads the values here to decide
 * like the APPLY.
 *
 * @param guid the object's GUID
 * @param name the English name
 * @param type the type
 * @param placed whether the object has a position
 * @param retired whether the object left the game or is hidden, so nothing links to it
 * @param unread the facts the object lacks although the catalogue may state them
 */
record StarmapMatchFacts(
    @NotNull UUID guid,
    @Nullable String name,
    @Nullable String type,
    boolean placed,
    boolean retired,
    @NotNull @Unmodifiable Set<Fact> unread) {

  /** A fact a row is matched by. */
  enum Fact {
    /** The English name. */
    NAME,
    /** The type. */
    TYPE,
    /** The position. */
    POSITION,
    /** The parent object, also one the catalogue names but does not list. */
    PARENT
  }

  /**
   * Copies the set.
   *
   * @param guid the object's GUID
   * @param name the English name
   * @param type the type
   * @param placed whether the object has a position
   * @param retired whether nothing links to the object
   * @param unread the facts the object lacks although the catalogue may state them
   */
  StarmapMatchFacts {
    unread = Set.copyOf(unread);
  }

  /**
   * Reads the facts of an object the run does not list.
   *
   * @param object the stored object
   * @return its facts as stored
   */
  @NotNull
  static StarmapMatchFacts stored(@NotNull StarmapObject object) {
    return new StarmapMatchFacts(
        object.getP4kUuid(),
        object.getName(),
        object.getType(),
        object.hasPosition(),
        object.isP4kRetired(),
        Set.of());
  }

  /**
   * Reads the facts of an object after a run that lists it. The result is the same before and after
   * the run's writes.
   *
   * @param object the stored or added object
   * @param record its catalogue record
   * @param parented whether the object has a parent after the run
   * @return its facts
   */
  @NotNull
  static StarmapMatchFacts after(
      @NotNull StarmapObject object, @NotNull P4kStarmapObjectDto record, boolean parented) {
    String stated = P4kLocalisedText.enOf(record.name());
    String name = P4kFields.leads(object.getName(), stated) ? stated : object.getName();
    String type = record.type().after(object.getType());
    List<Integer> missingAxes = missingAxes(object, record);
    Set<Fact> unread = EnumSet.noneOf(Fact.class);
    if (name == null && record.isNameUnread()) {
      unread.add(Fact.NAME);
    }
    if (type == null && record.type().keepsStored()) {
      unread.add(Fact.TYPE);
    }
    if (missingAxes.stream().anyMatch(axis -> record.coordinate(axis).keepsStored())) {
      unread.add(Fact.POSITION);
    }
    if (!parented && !P4kSourced.absent().equals(record.parentGuid())) {
      unread.add(Fact.PARENT);
    }
    return new StarmapMatchFacts(
        object.getP4kUuid(),
        name,
        type,
        missingAxes.isEmpty(),
        object.getP4kHiddenAt() != null,
        unread);
  }

  /**
   * Whether the object lacks a fact although the catalogue may state it.
   *
   * @param fact the fact
   * @return {@code true} when the fact is open
   */
  boolean lacks(@NotNull Fact fact) {
    return unread.contains(fact);
  }

  /**
   * Lists the axes an object has no coordinate on after the run.
   *
   * @param object the stored or added object
   * @param record its catalogue record
   * @return the axes, empty for a placed object
   */
  @NotNull
  @Unmodifiable
  private static List<Integer> missingAxes(
      @NotNull StarmapObject object, @NotNull P4kStarmapObjectDto record) {
    Double[] stored = {object.getPositionX(), object.getPositionY(), object.getPositionZ()};
    return IntStream.range(0, stored.length)
        .filter(axis -> record.coordinate(axis).after(stored[axis]) == null)
        .boxed()
        .toList();
  }
}
