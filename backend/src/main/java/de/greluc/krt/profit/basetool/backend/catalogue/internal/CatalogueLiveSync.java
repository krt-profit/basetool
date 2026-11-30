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
 * Tells every frontend instance and the open catalogue pages that an admin changed which ship types
 * or manufacturers the pickers offer (REQ-FE-010, REQ-DATA-007): after the commit, one frame to the
 * global {@link LiveSyncTopicClass#CATALOGUE} room, on which each frontend evicts its source
 * catalogues; never for a rolled-back write.
 */
@Component
@RequiredArgsConstructor
public class CatalogueLiveSync {

  private final LiveSyncPublisher publisher;

  /** Announces that a ship type or a manufacturer was hidden or shown again. */
  public void visibilityChanged() {
    publisher.publishAfterCommit(
        LiveSyncTopic.global(LiveSyncTopicClass.CATALOGUE),
        List.of(P4kCatalogueChange.CATALOGUE_SECTION));
  }
}
