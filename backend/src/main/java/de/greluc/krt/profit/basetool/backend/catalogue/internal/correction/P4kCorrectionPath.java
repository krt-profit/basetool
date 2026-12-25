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

package de.greluc.krt.profit.basetool.backend.catalogue.internal.correction;

import java.util.ArrayList;
import java.util.List;
import java.util.stream.Collectors;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.Unmodifiable;

/**
 * The field path of a correction (REQ-P4K-091, ADR-0454): the components of a parsed P4K record
 * from its root to the corrected value, each optionally narrowed to one list entry by position
 * ({@code tiers[0]}) or by the value of one of the entry's components ({@code
 * modifiers[propertyGuid=…]}). The text form joins the segments with {@code .}, e.g. {@code
 * tiers[0].mandatory.options[slot=FRAME].modifiers[propertyGuid=…].ranges[0].atStart}.
 *
 * @param segments the segments from the record's root, at least one
 */
public record P4kCorrectionPath(@NotNull @Unmodifiable List<Segment> segments) {

  /** The longest text form a path may have, the width of its column. */
  public static final int MAX_LENGTH = 255;

  /** The separator between two segments. */
  static final char SEPARATOR = '.';

  /** Opens a segment's selector. */
  private static final char OPEN = '[';

  /** Closes a segment's selector. */
  private static final char CLOSE = ']';

  /** Separates a selector's component from its value. */
  private static final char EQUALS = '=';

  /**
   * Copies the segments.
   *
   * @param segments the segments, at least one
   * @throws IllegalArgumentException when there are none
   */
  public P4kCorrectionPath {
    if (segments.isEmpty()) {
      throw new IllegalArgumentException("A correction path names at least one component.");
    }
    segments = List.copyOf(segments);
  }

  /**
   * Parses the text form.
   *
   * @param text the text, e.g. {@code tiers[0].craftTimeSeconds}
   * @return the path
   * @throws IllegalArgumentException when the text is blank, longer than {@link #MAX_LENGTH} or not
   *     a sequence of segments
   */
  @NotNull
  public static P4kCorrectionPath parse(@NotNull String text) {
    if (text.isEmpty() || text.length() > MAX_LENGTH) {
      throw new IllegalArgumentException(
          "A correction path has 1 to " + MAX_LENGTH + " characters.");
    }
    List<Segment> segments = new ArrayList<>();
    int position = 0;
    while (true) {
      int end = segmentEnd(text, position);
      segments.add(Segment.parse(text.substring(position, end)));
      if (end == text.length()) {
        return new P4kCorrectionPath(segments);
      }
      position = end + 1;
    }
  }

  /**
   * Finds where the segment starting at a position ends: at the next separator outside a selector,
   * or at the end of the text.
   *
   * @param text the path text
   * @param start the segment's first character
   * @return the index of the separator after it, or the text's length
   */
  private static int segmentEnd(@NotNull String text, int start) {
    boolean inSelector = false;
    for (int i = start; i < text.length(); i++) {
      char c = text.charAt(i);
      if (c == OPEN) {
        inSelector = true;
      } else if (c == CLOSE) {
        inSelector = false;
      } else if (c == SEPARATOR && !inSelector) {
        return i;
      }
    }
    return text.length();
  }

  /**
   * Returns the text form.
   *
   * @return the segments joined by {@code .}
   */
  @NotNull
  public String text() {
    return segments.stream()
        .map(Segment::text)
        .collect(Collectors.joining(String.valueOf(SEPARATOR)));
  }

  /**
   * Returns the place of the value: the components without their selectors.
   *
   * @return the components joined by {@code .}, e.g. {@code tiers.craftTimeSeconds}
   */
  @NotNull
  public String place() {
    return place(segments.size());
  }

  /**
   * Returns the place the first segments lead to.
   *
   * @param length the number of segments
   * @return their components joined by {@code .}
   */
  @NotNull
  String place(int length) {
    return segments.subList(0, length).stream()
        .map(Segment::component)
        .collect(Collectors.joining(String.valueOf(SEPARATOR)));
  }

  /**
   * Returns the last segment.
   *
   * @return the segment that names the corrected value
   */
  @NotNull
  public Segment last() {
    return segments.getLast();
  }

  /**
   * Tells whether the path ends at a list entry its last segment selects.
   *
   * @return {@code true} when the corrected value is the entry itself
   */
  boolean endsAtEntry() {
    return last().selector() != null;
  }

  /**
   * One segment: a record component, optionally narrowed to one entry of the list it holds.
   *
   * @param component the record component's name
   * @param selector the entry of the list the component holds, or {@code null} for the component's
   *     value itself
   */
  public record Segment(@NotNull String component, @Nullable Selector selector) {

    /**
     * Checks the component's name.
     *
     * @param component the record component's name
     * @param selector the list entry, or {@code null}
     * @throws IllegalArgumentException when the name is not a Java identifier of letters and digits
     */
    public Segment {
      requireName(component);
    }

    /**
     * Parses one segment's text.
     *
     * @param text e.g. {@code options[slot=FRAME]}
     * @return the segment
     * @throws IllegalArgumentException when the text is no component with an optional selector
     */
    @NotNull
    static Segment parse(@NotNull String text) {
      int open = text.indexOf(OPEN);
      if (open < 0) {
        return new Segment(text, null);
      }
      if (text.charAt(text.length() - 1) != CLOSE || open == text.length() - 2) {
        throw new IllegalArgumentException("A selector is closed by ']' and not empty: " + text);
      }
      return new Segment(
          text.substring(0, open), Selector.parse(text.substring(open + 1, text.length() - 1)));
    }

    /**
     * Returns the text form.
     *
     * @return the component with its selector in brackets
     */
    @NotNull
    String text() {
      return selector == null ? component : component + OPEN + selector.text() + CLOSE;
    }
  }

  /** The entry of a list a segment narrows to. */
  public sealed interface Selector permits At, Where {

    /**
     * Parses a selector's text: digits for a position, {@code component=value} for a match.
     *
     * @param text the text between the brackets
     * @return the selector
     * @throws IllegalArgumentException when the text is neither
     */
    @NotNull
    static Selector parse(@NotNull String text) {
      int equals = text.indexOf(EQUALS);
      if (equals < 0) {
        try {
          return new At(Integer.parseInt(text));
        } catch (NumberFormatException e) {
          throw new IllegalArgumentException("A list position is a number: " + text, e);
        }
      }
      return new Where(text.substring(0, equals), text.substring(equals + 1));
    }

    /**
     * Returns the text between the brackets.
     *
     * @return the selector's text form
     */
    @NotNull
    String text();
  }

  /**
   * The entry at a position of the list.
   *
   * @param index the zero-based position
   */
  public record At(int index) implements Selector {

    /**
     * Checks the position.
     *
     * @param index the zero-based position
     * @throws IllegalArgumentException when the position is negative
     */
    public At {
      if (index < 0) {
        throw new IllegalArgumentException("A list position is not negative.");
      }
    }

    @NotNull
    @Override
    public String text() {
      return Integer.toString(index);
    }
  }

  /**
   * The one entry of the list whose component holds a value; a path that matches no entry or
   * several reaches nothing.
   *
   * @param component the entry's component
   * @param value the value it holds, compared as text
   */
  public record Where(@NotNull String component, @NotNull String value) implements Selector {

    /**
     * Checks the component and the value.
     *
     * @param component the entry's component
     * @param value the value it holds
     * @throws IllegalArgumentException when the component is no name or the value is empty or holds
     *     a bracket
     */
    public Where {
      requireName(component);
      if (value.isEmpty() || value.indexOf(OPEN) >= 0 || value.indexOf(CLOSE) >= 0) {
        throw new IllegalArgumentException("A selector's value is not empty and holds no bracket.");
      }
    }

    @NotNull
    @Override
    public String text() {
      return component + EQUALS + value;
    }
  }

  /**
   * Checks that a name is a letter followed by letters and digits.
   *
   * @param name the name
   * @throws IllegalArgumentException when it is not
   */
  private static void requireName(@NotNull String name) {
    boolean valid = !name.isEmpty() && Character.isLetter(name.charAt(0));
    for (int i = 1; valid && i < name.length(); i++) {
      valid = Character.isLetterOrDigit(name.charAt(i));
    }
    if (!valid) {
      throw new IllegalArgumentException(
          "A component name is a letter followed by letters and digits: " + name);
    }
  }
}
