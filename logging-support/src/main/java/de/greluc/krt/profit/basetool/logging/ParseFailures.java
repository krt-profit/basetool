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

package de.greluc.krt.profit.basetool.logging;

import java.util.List;
import java.util.regex.Pattern;
import org.jetbrains.annotations.Contract;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import tools.jackson.core.JacksonException;
import tools.jackson.core.TokenStreamLocation;
import tools.jackson.databind.exc.PropertyBindingException;

/**
 * Describes a parse failure for a log line by its class, its position in the input and the property
 * path it failed at, never by its message, which quotes the input it could not read (REQ-OBS-004).
 *
 * <p>A property name is rendered only when it is an identifier, and the unknown name a {@link
 * PropertyBindingException} reports never is: both can be text a client chose.
 */
public final class ParseFailures {

  /** Rendered in place of a property name that may be client-chosen text. */
  static final String UNNAMED = "?";

  /** How many links of a cause chain are searched for a Jackson failure. */
  private static final int MAX_CAUSE_DEPTH = 10;

  /** A property name a schema declares: a Java identifier or a snake-case JSON name. */
  private static final Pattern IDENTIFIER = Pattern.compile("[A-Za-z_$][A-Za-z0-9_$]{0,63}");

  private ParseFailures() {}

  /**
   * Whether {@code failure} or one of its causes is a Jackson read, bind or write failure.
   *
   * @param failure the caught failure; {@code null} yields {@code false}
   * @return {@code true} when a {@link JacksonException} is in the cause chain
   */
  @Contract(pure = true)
  public static boolean isJacksonFailure(@Nullable Throwable failure) {
    return jacksonCause(failure) != null;
  }

  /**
   * Renders {@code failure} as {@code exception=<class>}, followed for a Jackson failure in its
   * cause chain by {@code cause=<class>} when that failure is a cause of {@code failure}, {@code
   * line=<n> column=<n>} when its position is known and {@code path=<path>} when its property path
   * is.
   *
   * @param failure the caught failure
   * @return a single-line description that carries no part of the input
   */
  @Contract(pure = true)
  public static @NotNull String describe(@NotNull Throwable failure) {
    StringBuilder line = new StringBuilder("exception=").append(failure.getClass().getSimpleName());
    JacksonException jackson = jacksonCause(failure);
    if (jackson == null) {
      return line.toString();
    }
    if (jackson != failure) {
      line.append(" cause=").append(jackson.getClass().getSimpleName());
    }
    TokenStreamLocation location = jackson.getLocation();
    if (location != null && location.getLineNr() > 0) {
      line.append(" line=").append(location.getLineNr());
      line.append(" column=").append(location.getColumnNr());
    }
    String path = path(jackson);
    if (!path.isEmpty()) {
      line.append(" path=").append(path);
    }
    return line.toString();
  }

  /**
   * Finds the first Jackson failure in a cause chain; stops at a self-referential cause.
   *
   * @param failure the failure as caught; may be {@code null}
   * @return the Jackson failure, or {@code null} when the chain holds none
   */
  private static @Nullable JacksonException jacksonCause(@Nullable Throwable failure) {
    Throwable current = failure;
    for (int depth = 0; current != null && depth < MAX_CAUSE_DEPTH; depth++) {
      if (current instanceof JacksonException jackson) {
        return jackson;
      }
      Throwable cause = current.getCause();
      current = cause == current ? null : cause;
    }
    return null;
  }

  /**
   * Renders the property path of a Jackson failure as {@code a.b[2].c}.
   *
   * @param failure the Jackson failure
   * @return the path, or an empty string when Jackson recorded none
   */
  private static @NotNull String path(@NotNull JacksonException failure) {
    List<JacksonException.Reference> references = failure.getPath();
    if (references == null || references.isEmpty()) {
      return "";
    }
    int unknown = failure instanceof PropertyBindingException ? references.size() - 1 : -1;
    StringBuilder path = new StringBuilder();
    for (int i = 0; i < references.size(); i++) {
      JacksonException.Reference reference = references.get(i);
      String name = reference.getPropertyName();
      if (name != null) {
        if (!path.isEmpty()) {
          path.append('.');
        }
        path.append(i != unknown && IDENTIFIER.matcher(name).matches() ? name : UNNAMED);
      } else if (reference.getIndex() >= 0) {
        path.append('[').append(reference.getIndex()).append(']');
      }
    }
    return path.toString();
  }
}
