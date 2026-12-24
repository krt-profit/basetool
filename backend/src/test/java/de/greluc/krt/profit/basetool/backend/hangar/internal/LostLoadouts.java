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

package de.greluc.krt.profit.basetool.backend.hangar.internal;

import de.greluc.krt.profit.basetool.backend.notification.api.NotificationEventType;
import de.greluc.krt.profit.basetool.backend.notification.api.events.NoticeEvent;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.stream.IntStream;
import org.jetbrains.annotations.NotNull;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.event.ApplicationEvents;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/**
 * Stores loadouts for a ship and plays the commit of a rolled-back test transaction for the notice
 * of lost loadouts alone (REQ-LOADOUT-055).
 */
public final class LostLoadouts {

  private LostLoadouts() {}

  /**
   * Gives a ship loadouts.
   *
   * @param jdbc the database
   * @param ship the ship
   * @param count how many
   */
  public static void give(@NotNull JdbcTemplate jdbc, @NotNull UUID ship, int count) {
    IntStream.rangeClosed(1, count)
        .forEach(place ->
            jdbc.update(
                "INSERT INTO ship_loadout (id, ship_id, place, name) VALUES (?, ?, ?, ?)",
                UUID.randomUUID(),
                ship,
                place,
                "Secret name " + place));
  }

  /**
   * Runs a change and then sends the notices it would send at its commit.
   *
   * @param change the change, run inside the test's transaction
   */
  public static void announcedAtCommit(@NotNull Runnable change) {
    List<TransactionSynchronization> before =
        TransactionSynchronizationManager.getSynchronizations();
    change.run();
    TransactionSynchronizationManager.getSynchronizations().stream()
        .filter(sync -> sync instanceof LostLoadoutNotices.Batch)
        .filter(sync -> before.stream().noneMatch(earlier -> earlier == sync))
        .forEach(sync -> sync.beforeCommit(false));
  }

  /**
   * Lists what the published notices of lost loadouts say.
   *
   * @param events the published events
   * @return the parameters of each notice by its recipient
   */
  public static @NotNull List<Map.Entry<UUID, Map<String, String>>> told(
      @NotNull ApplicationEvents events) {
    return events.stream(NoticeEvent.class)
        .filter(notice -> notice.eventType() == NotificationEventType.HANGAR_LOADOUTS_LOST)
        .map(notice ->
            Map.entry(
                Objects.requireNonNull(notice.contextRecipientUserId()),
                Objects.requireNonNull(notice.renderParams())))
        .toList();
  }

  /**
   * Builds the notice a member is expected to get.
   *
   * @param member the recipient
   * @param ships the ship types it names
   * @param loadouts the number of loadouts it names
   * @return the notice as {@link #told} lists it
   */
  public static @NotNull Map.Entry<UUID, Map<String, String>> notice(
      @NotNull UUID member, @NotNull String ships, int loadouts) {
    return Map.entry(
        member,
        Map.of(
            "markCode",
            loadouts == 1 ? "ONE" : "SEVERAL",
            "ships",
            ships,
            "loadouts",
            Integer.toString(loadouts)));
  }
}
