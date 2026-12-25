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
import java.time.Instant;
import java.util.EnumSet;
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
 * @param stampedAt when a sweep marked the object as gone before the run, or {@code null}
 * @param unread the facts the catalogue does not confirm, whether the object keeps a stored value
 *     or has none
 */
record StarmapMatchFacts(
    @NotNull UUID guid,
    @Nullable String name,
    @Nullable String type,
    boolean placed,
    boolean retired,
    @Nullable Instant stampedAt,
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
   * @param stampedAt when a sweep marked the object as gone before the run
   * @param unread the facts the catalogue does not confirm
   */
  StarmapMatchFacts {
    unread = Set.copyOf(unread);
  }

  /**
   * Reads the facts of an object the run does not list, so nothing confirms its place in the tree.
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
        object.getP4kDeletedAt(),
        Set.of(Fact.PARENT));
  }

  /**
   * Reads the facts of an object after a run that lists it. The run's writes do not change the
   * result, but the object must still carry the stamp of an earlier sweep.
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
    Set<Fact> unread = EnumSet.noneOf(Fact.class);
    if (stated == null && (name != null || record.isNameUnread())) {
      unread.add(Fact.NAME);
    }
    if (!record.type().isConfirmed()) {
      unread.add(Fact.TYPE);
    }
    if (axes().anyMatch(axis -> !record.coordinate(axis).isConfirmed())) {
      unread.add(Fact.POSITION);
    }
    P4kSourced<String> parent = record.parentGuid();
    if (!parent.isConfirmed() || (parent.value() != null && !parented)) {
      unread.add(Fact.PARENT);
    }
    return new StarmapMatchFacts(
        object.getP4kUuid(),
        name,
        type,
        isPlaced(object, record),
        object.getP4kHiddenAt() != null,
        object.getP4kDeletedAt(),
        unread);
  }

  /**
   * Whether the catalogue does not confirm a fact.
   *
   * @param fact the fact
   * @return {@code true} when the fact is open
   */
  boolean lacks(@NotNull Fact fact) {
    return unread.contains(fact);
  }

  /**
   * Whether an object has a coordinate on every axis after the run.
   *
   * @param object the stored or added object
   * @param record its catalogue record
   * @return {@code true} for a placed object
   */
  private static boolean isPlaced(
      @NotNull StarmapObject object, @NotNull P4kStarmapObjectDto record) {
    Double[] stored = {object.getPositionX(), object.getPositionY(), object.getPositionZ()};
    return axes().allMatch(axis -> record.coordinate(axis).after(stored[axis]) != null);
  }

  /**
   * Lists the axes of a position.
   *
   * @return the axes as {@link P4kStarmapObjectDto#coordinate} counts them
   */
  @NotNull
  private static IntStream axes() {
    return IntStream.range(0, P4kStarmapObjectDto.AXES);
  }
}
