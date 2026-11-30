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
 * Tells every open {@code /ship-data} page that the effective loaner pairs may have changed
 * (REQ-ADMIN-001, REQ-FE-010): after the commit, one frame naming the section {@link #LOANERS} to
 * the global {@link LiveSyncTopicClass#CATALOGUE} room, which members hear too; never for a
 * rolled-back write.
 */
@Component
@RequiredArgsConstructor
public class CatalogueLoanersLiveSync {

  /** Section of the global catalogue room: the column „Loaner" of {@code /ship-data}. */
  public static final String LOANERS = "loaners";

  private final LiveSyncPublisher publisher;

  /** Announces that a catalogue trigger ran that can change what grants what. */
  public void loanersChanged() {
    publisher.publishAfterCommit(
        LiveSyncTopic.global(LiveSyncTopicClass.CATALOGUE), List.of(LOANERS));
  }
}
