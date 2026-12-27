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

package de.greluc.krt.profit.basetool.frontend.kernel.web;

import de.greluc.krt.profit.basetool.frontend.kernel.backend.BackendServiceException;
import de.greluc.krt.profit.basetool.frontend.kernel.backend.ReauthenticationRequiredException;
import de.greluc.krt.profit.basetool.frontend.kernel.backend.SessionGateRefusalException;
import de.greluc.krt.profit.basetool.frontend.kernel.security.GatePageRequest;
import java.util.Optional;
import java.util.function.Supplier;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.event.Level;

/**
 * Runs the backend call behind one section of a page so that a failure leaves the rest of the page
 * rendering (REQ-FE-036).
 *
 * <p>A lost session is never a section failure: a {@link ReauthenticationRequiredException}, or a
 * failure whose cause chain carries the OAuth2 re-authentication signal, propagates to {@link
 * GlobalExceptionHandler}, which sends the browser to the login. Neither is a session gate's
 * refusal: a {@link SessionGateRefusalException}, also inside a cause chain, propagates so the
 * handler hands the browser to the gate (ADR-0385), except while a gate's own page or a legal page
 * renders ({@link GatePageRequest}), where it falls back so the page keeps the browser. Every other
 * runtime failure is logged once and answered with the fallback: a mapped {@link
 * BackendServiceException} at {@code DEBUG}, anything else at {@code WARN} or the level the caller
 * names. A custom fallback guards the same way with {@link #rethrowHandOff(Throwable)}.
 */
public final class SectionFallback {

  /** Upper bound on the cause-chain walk for a wrapped failure that must propagate. */
  private static final int MAX_CAUSE_DEPTH = 25;

  /** The section name a custom fallback's propagated session loss carries in its message. */
  private static final String CUSTOM_FALLBACK = "backend-fallback";

  private SectionFallback() {}

  /**
   * Propagates a direct or wrapped session-loss signal before a local fallback handles a failure,
   * and nothing else.
   *
   * <p>Only for code a session gate's refusal must not leave: a servlet filter, a gate's own status
   * read, the error handler and the layout chrome, which also renders on the pages a gate leaves
   * open, the navigation preferences and the supply, purchasing and trade-route switches included.
   * A handler's fallback uses {@link #rethrowHandOff(Throwable)}.
   *
   * @param failure the caught failure
   * @throws ReauthenticationRequiredException when the failure carries a reauthentication signal
   */
  public static void rethrowIfReauthenticationRequired(@NotNull Throwable failure) {
    rethrowReauthSignal(CUSTOM_FALLBACK, failure);
  }

  /**
   * Propagates what a handler's fallback never answers, before it handles a failure: a direct or
   * wrapped session loss, then a session gate's refusal unless a gate's own page or a legal page is
   * rendering, so {@link GlobalExceptionHandler} sends the browser to the login or to the gate
   * (ADR-0385).
   *
   * @param failure the caught failure
   * @throws ReauthenticationRequiredException when the failure carries a reauthentication signal
   * @throws SessionGateRefusalException when the failure carries a gate's refusal and neither a
   *     gate's page nor a legal page is rendering
   */
  public static void rethrowHandOff(@NotNull Throwable failure) {
    propagateHandOff(CUSTOM_FALLBACK, failure);
  }

  /**
   * Loads the value of one page section, or the fallback when the call fails, logging an unexpected
   * failure at {@code WARN}.
   *
   * @param log the caller's logger
   * @param section a constant name of the section for the log line, never user data
   * @param call the backend call
   * @param fallback the value the section shows when the call fails
   * @param <T> the section's value type
   * @return the call's result, or {@code fallback} when the call threw
   * @throws ReauthenticationRequiredException when the user's session can no longer reach the
   *     backend
   * @throws SessionGateRefusalException when a session gate holds the user, outside a gate's own
   *     page
   */
  public static <T> T load(
      @NotNull Logger log,
      @NotNull String section,
      @NotNull Supplier<? extends T> call,
      T fallback) {
    return load(log, Level.WARN, section, call, fallback);
  }

  /**
   * Loads the value of one page section, or the fallback when the call fails, logging an unexpected
   * failure at the given level.
   *
   * @param log the caller's logger
   * @param unexpectedLevel the level for a failure that is no {@link BackendServiceException}
   * @param section a constant name of the section for the log line, never user data
   * @param call the backend call
   * @param fallback the value the section shows when the call fails
   * @param <T> the section's value type
   * @return the call's result, or {@code fallback} when the call threw
   * @throws ReauthenticationRequiredException when the user's session can no longer reach the
   *     backend
   * @throws SessionGateRefusalException when a session gate holds the user, outside a gate's own
   *     page
   */
  public static <T> T load(
      @NotNull Logger log,
      @NotNull Level unexpectedLevel,
      @NotNull String section,
      @NotNull Supplier<? extends T> call,
      T fallback) {
    try {
      return call.get();
    } catch (ReauthenticationRequiredException e) {
      throw e;
    } catch (RuntimeException e) {
      propagateHandOff(section, e);
      logFailure(log, unexpectedLevel, section, e);
      return fallback;
    }
  }

  /**
   * Runs the work of one page section and reports whether it succeeded, so the caller can mark the
   * section unavailable; an unexpected failure is logged at {@code WARN}.
   *
   * @param log the caller's logger
   * @param section a constant name of the section for the log line, never user data
   * @param work the section's backend calls and model writes
   * @return {@code true} when the work completed, {@code false} when it threw
   * @throws ReauthenticationRequiredException when the user's session can no longer reach the
   *     backend
   * @throws SessionGateRefusalException when a session gate holds the user, outside a gate's own
   *     page
   */
  public static boolean run(@NotNull Logger log, @NotNull String section, @NotNull Runnable work) {
    return run(log, Level.WARN, section, work);
  }

  /**
   * Runs the work of one page section and reports whether it succeeded, logging an unexpected
   * failure at the given level.
   *
   * @param log the caller's logger
   * @param unexpectedLevel the level for a failure that is no {@link BackendServiceException}
   * @param section a constant name of the section for the log line, never user data
   * @param work the section's backend calls and model writes
   * @return {@code true} when the work completed, {@code false} when it threw
   * @throws ReauthenticationRequiredException when the user's session can no longer reach the
   *     backend
   * @throws SessionGateRefusalException when a session gate holds the user, outside a gate's own
   *     page
   */
  public static boolean run(
      @NotNull Logger log,
      @NotNull Level unexpectedLevel,
      @NotNull String section,
      @NotNull Runnable work) {
    try {
      work.run();
      return true;
    } catch (ReauthenticationRequiredException e) {
      throw e;
    } catch (RuntimeException e) {
      propagateHandOff(section, e);
      logFailure(log, unexpectedLevel, section, e);
      return false;
    }
  }

  /**
   * Finds a session gate's refusal in a failure's cause chain, such as the {@code
   * CompletionException} of a joined {@code ParallelPageLoader} future.
   *
   * @param failure the caught failure
   * @return the refusal, or empty when the chain carries none
   */
  static @NotNull Optional<SessionGateRefusalException> sessionGateRefusalIn(
      @NotNull Throwable failure) {
    return Optional.ofNullable(inCauseChain(failure, SessionGateRefusalException.class));
  }

  /**
   * Writes the one log line of a section failure.
   *
   * @param log the caller's logger
   * @param unexpectedLevel the level for a failure that is no {@link BackendServiceException}
   * @param section the section name
   * @param failure the caught failure
   */
  private static void logFailure(
      @NotNull Logger log,
      @NotNull Level unexpectedLevel,
      @NotNull String section,
      @NotNull RuntimeException failure) {
    Level level =
        failure instanceof BackendServiceException || sessionGateRefusalIn(failure).isPresent()
            ? Level.DEBUG
            : unexpectedLevel;
    log.atLevel(level).setCause(failure).log("Page section '{}' unavailable", section);
  }

  /**
   * Turns a failure that carries the OAuth2 re-authentication signal, such as the {@code
   * CompletionException} of a joined {@code ParallelPageLoader} future, into the exception the
   * global handler redirects on.
   *
   * @param section the section name for the exception message
   * @param failure the caught failure
   * @throws ReauthenticationRequiredException when {@code failure}'s cause chain carries the signal
   */
  private static void rethrowReauthSignal(@NotNull String section, @NotNull Throwable failure) {
    ReauthenticationRequiredException reauth =
        inCauseChain(failure, ReauthenticationRequiredException.class);
    if (reauth != null) {
      throw reauth;
    }
    if (ReauthenticationRequiredException.isReauthSignal(failure)) {
      throw new ReauthenticationRequiredException(
          "Page section '" + section + "' lost the OAuth2 session", failure);
    }
  }

  /**
   * Propagates what a section never answers with its fallback: a lost session first, then a session
   * gate's refusal outside a gate's own page.
   *
   * @param section the section name for the exception message
   * @param failure the caught failure
   * @throws ReauthenticationRequiredException when {@code failure}'s cause chain carries the
   *     re-authentication signal
   * @throws SessionGateRefusalException when {@code failure}'s cause chain carries a gate's refusal
   *     and no gate's page is rendering
   */
  private static void propagateHandOff(@NotNull String section, @NotNull Throwable failure) {
    rethrowReauthSignal(section, failure);
    Optional<SessionGateRefusalException> refusal = sessionGateRefusalIn(failure);
    if (refusal.isPresent() && !GatePageRequest.isCurrent()) {
      throw refusal.get();
    }
  }

  /**
   * Walks a failure's cause chain, the failure included, for the first throwable of a type; stops
   * at a self-referential cause and after {@link #MAX_CAUSE_DEPTH} links.
   *
   * @param failure the caught failure
   * @param type the type looked for
   * @param <T> the type looked for
   * @return the first match, or {@code null} when the chain holds none
   */
  private static <T extends Throwable> @Nullable T inCauseChain(
      @NotNull Throwable failure, @NotNull Class<T> type) {
    Throwable current = failure;
    for (int depth = 0; current != null && depth < MAX_CAUSE_DEPTH; depth++) {
      if (type.isInstance(current)) {
        return type.cast(current);
      }
      current = current.getCause() == current ? null : current.getCause();
    }
    return null;
  }
}
