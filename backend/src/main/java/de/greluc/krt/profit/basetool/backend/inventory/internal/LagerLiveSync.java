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

package de.greluc.krt.profit.basetool.backend.inventory.internal;

import de.greluc.krt.profit.basetool.backend.livesync.api.LiveSyncPublisher;
import de.greluc.krt.profit.basetool.backend.livesync.api.LiveSyncTopic;
import de.greluc.krt.profit.basetool.backend.livesync.api.LiveSyncTopicClass;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * Tells the open Lager pages and starmaps that Lager entries changed owner or org unit or left with
 * an account, which no page writes (REQ-FE-015, REQ-MAP-014).
 */
@Component
@RequiredArgsConstructor
class LagerLiveSync {

  private static final List<String> SECTIONS = List.of("stock", "stock-levels");

  private final LiveSyncPublisher publisher;

  /** Announces the Lager once the current transaction commits, never for a rolled-back one. */
  void stockChanged() {
    publisher.publishAfterCommit(LiveSyncTopic.global(LiveSyncTopicClass.INVENTORY_ALL), SECTIONS);
  }
}
