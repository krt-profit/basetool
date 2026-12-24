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

package de.greluc.krt.profit.basetool.backend.traderoute.internal.job;

import java.util.Comparator;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;

/**
 * A job among those a member keeps. The oldest comes first.
 *
 * @param createdAt when it was asked for, in milliseconds since the epoch
 * @param jobId the job
 */
record KeptJob(long createdAt, @NotNull UUID jobId) implements Comparable<KeptJob> {

  private static final char SEPARATOR = '|';

  private static final Comparator<KeptJob> BY_AGE =
      Comparator.comparingLong(KeptJob::createdAt).thenComparing(KeptJob::jobId);

  @NotNull
  static KeptJob of(@NotNull JobTicket ticket) {
    return new KeptJob(ticket.createdAt().toEpochMilli(), ticket.id());
  }

  /**
   * Reads a job back.
   *
   * @param text what {@link #text} wrote
   * @return the job
   */
  @NotNull
  static KeptJob parse(@NotNull String text) {
    int separator = text.indexOf(SEPARATOR);
    return new KeptJob(
        Long.parseLong(text.substring(0, separator)),
        UUID.fromString(text.substring(separator + 1)));
  }

  /**
   * Writes the job as text.
   *
   * @return the text
   */
  @NotNull
  String text() {
    return createdAt + String.valueOf(SEPARATOR) + jobId;
  }

  @Override
  public int compareTo(@NotNull KeptJob other) {
    return BY_AGE.compare(this, other);
  }
}
