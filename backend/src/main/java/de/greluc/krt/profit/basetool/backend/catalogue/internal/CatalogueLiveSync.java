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
 * CatalogueChange}, a sync run at the end of its sweep, a P4K write in its own after-commit step. A
 * write that can change map objects names the section {@link #STARMAP} too, on which an open
 * starmap compares its checksums (REQ-MAP-014).
 */
@Component
@RequiredArgsConstructor
public class CatalogueLiveSync {

  /** Section of the room: the source catalogues. */
  public static final String CATALOGUE = "catalogue";

  /** Section of the room: the map objects of the starmap. */
  public static final String STARMAP = "starmap";

  /** The global catalogue room. */
  private static final LiveSyncTopic ROOM = LiveSyncTopic.global(LiveSyncTopicClass.CATALOGUE);

  private final LiveSyncPublisher publisher;

  /**
   * Publishes the catalogue frame once the current transaction commits, at once outside one, and
   * never for a rolled-back transaction; for a write that leaves the map objects alone.
   */
  public void announceAfterCommit() {
    publisher.publishAfterCommit(ROOM, List.of(CATALOGUE));
  }

  /**
   * Publishes the catalogue frame with the map objects once the current transaction commits, for a
   * source sync that writes places.
   */
  public void announceWithStarmapAfterCommit() {
    publisher.publishAfterCommit(ROOM, List.of(CATALOGUE, STARMAP));
  }

  /**
   * Publishes the catalogue frame with the map objects at once, for a P4K write that already runs
   * after its commit.
   */
  public void announceWithStarmapNow() {
    publisher.publish(ROOM, List.of(CATALOGUE, STARMAP));
  }

  /**
   * Publishes the map objects alone once the current transaction commits, for an admin's change of
   * an object's visibility, a place link, a shop link or a storage place.
   */
  public void starmapChanged() {
    publisher.publishAfterCommit(ROOM, List.of(STARMAP));
  }
}
