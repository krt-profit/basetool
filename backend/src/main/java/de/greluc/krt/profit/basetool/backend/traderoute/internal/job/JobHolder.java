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

import java.util.List;
import java.util.UUID;
import java.util.regex.Pattern;
import org.jetbrains.annotations.NotNull;

/**
 * A job that waits for a computation.
 *
 * @param jobId the job
 * @param memberId its member
 * @param web whether the member's pages follow it
 */
record JobHolder(@NotNull UUID jobId, @NotNull UUID memberId, boolean web) {

  private static final String SEPARATOR = "|";
  private static final String WEB = "web";
  private static final String EXCHANGE = "exchange";
  private static final int PARTS = 3;

  @NotNull
  static JobHolder of(@NotNull JobTicket ticket) {
    return new JobHolder(
        ticket.id(), ticket.owner().memberId(), !ticket.owner().channel().isExchange());
  }

  /**
   * Reads a holder back.
   *
   * @param text what {@link #text} wrote
   * @return the holder
   */
  @NotNull
  static JobHolder parse(@NotNull String text) {
    List<String> parts = List.of(text.split(Pattern.quote(SEPARATOR), PARTS));
    return new JobHolder(
        UUID.fromString(parts.get(0)), UUID.fromString(parts.get(1)), parts.get(2).equals(WEB));
  }

  /**
   * Writes the holder as text.
   *
   * @return the text
   */
  @NotNull
  String text() {
    return String.join(SEPARATOR, jobId.toString(), memberId.toString(), web ? WEB : EXCHANGE);
  }
}
