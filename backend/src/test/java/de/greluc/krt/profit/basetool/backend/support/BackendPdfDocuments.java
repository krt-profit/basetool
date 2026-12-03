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

package de.greluc.krt.profit.basetool.backend.support;

import de.greluc.krt.profit.basetool.backend.platform.api.pdf.KrtPdfDocuments;
import de.greluc.krt.profit.basetool.backend.platform.internal.pdf.TaggedKrtPdfDocuments;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import org.jetbrains.annotations.NotNull;

/**
 * The backend PDF factory over the backend message bundle with a fixed generation instant, for
 * tests that render a PDF without a Spring context: the footer and the metadata dates never depend
 * on when the test runs.
 */
public final class BackendPdfDocuments {

  /** The generation instant of every pinned document; its footer reads 31.12.2030 23:59 UTC. */
  public static final Instant GENERATED_AT = Instant.parse("2030-12-31T23:59:30Z");

  private BackendPdfDocuments() {}

  /**
   * Creates the production PDF factory with its clock fixed at {@link #GENERATED_AT}.
   *
   * @return a new factory over a new backend message bundle
   */
  public static @NotNull KrtPdfDocuments pinned() {
    return new TaggedKrtPdfDocuments(
        BackendMessages.bundle(), Clock.fixed(GENERATED_AT, ZoneOffset.UTC));
  }
}
