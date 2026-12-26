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

import de.greluc.krt.profit.basetool.backend.livesync.api.LiveSyncPublisher;
import de.greluc.krt.profit.basetool.backend.livesync.api.LiveSyncTopic;
import de.greluc.krt.profit.basetool.backend.livesync.api.LiveSyncTopicClass;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * Tells every frontend instance and the open catalogue pages that the source catalogues changed
 * (REQ-FE-010, REQ-DATA-007, REQ-DATA-011): one frame to the global {@link
 * LiveSyncTopicClass#CATALOGUE} room, on which each frontend evicts its source catalogues. The
 * caller has evicted the backend's caches: an administrator's change through {@link
 * CatalogueChange}, a sync run at the end of its sweep, a P4K write in its own after-commit step.
 */
@Component
@RequiredArgsConstructor
public class CatalogueLiveSync {

  /** The global catalogue room. */
  private static final LiveSyncTopic ROOM = LiveSyncTopic.global(LiveSyncTopicClass.CATALOGUE);

  /** The room's one section. */
  private static final List<String> SECTIONS = List.of("catalogue");

  private final LiveSyncPublisher publisher;

  /**
   * Publishes the catalogue frame once the current transaction commits, at once outside one, and
   * never for a rolled-back transaction.
   */
  public void announceAfterCommit() {
    publisher.publishAfterCommit(ROOM, SECTIONS);
  }

  /** Publishes the catalogue frame at once, for a caller that already runs after its commit. */
  public void announceNow() {
    publisher.publish(ROOM, SECTIONS);
  }
}
