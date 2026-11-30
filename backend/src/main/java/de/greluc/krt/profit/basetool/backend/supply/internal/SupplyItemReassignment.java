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

package de.greluc.krt.profit.basetool.backend.supply.internal;

import de.greluc.krt.profit.basetool.backend.audit.api.AuditRecorder;
import de.greluc.krt.profit.basetool.backend.audit.api.SupplyAuditEventType;
import de.greluc.krt.profit.basetool.backend.catalogue.api.GameItemReassignmentParticipant;
import de.greluc.krt.profit.basetool.backend.catalogue.api.GameItemReferenceParticipant;
import de.greluc.krt.profit.basetool.backend.livesync.api.LiveSyncPublisher;
import de.greluc.krt.profit.basetool.backend.livesync.api.LiveSyncTopic;
import de.greluc.krt.profit.basetool.backend.livesync.api.LiveSyncTopicClass;
import java.util.Collection;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Reports the supply module's catalogue item references (REQ-P4K-056) and preserves them with their
 * audit trail when catalogue items converge.
 */
@Component
@RequiredArgsConstructor
public class SupplyItemReassignment
    implements GameItemReassignmentParticipant, GameItemReferenceParticipant {

  private final SupplyItemReassignmentRepository repository;
  private final AuditRecorder auditRecorder;
  private final LiveSyncPublisher liveSyncPublisher;

  @Override
  @Transactional(propagation = Propagation.MANDATORY)
  public @NotNull Set<UUID> referencedGameItems(@NotNull Collection<UUID> gameItemIds) {
    return gameItemIds.isEmpty() ? Set.of() : Set.copyOf(repository.referenced(gameItemIds));
  }

  @Override
  @Transactional(propagation = Propagation.MANDATORY)
  public int reassignGameItem(@NotNull UUID retiredId, @NotNull UUID survivorId) {
    List<UUID> receivingUnits = repository.receivingUnits(retiredId);
    int changed = 0;
    changed +=
        record(repository.needs(retiredId, survivorId), retiredId, survivorId, "supply_need");
    changed +=
        record(
            repository.donations(retiredId, survivorId), retiredId, survivorId, "supply_donation");
    if (changed > 0) {
      liveSyncPublisher.publishAfterCommit(
          LiveSyncTopic.global(LiveSyncTopicClass.SUPPLY_NEEDS), List.of("needs", "mine", "stats"));
      for (UUID unit : receivingUnits) {
        liveSyncPublisher.publishAfterCommit(
            LiveSyncTopic.of(LiveSyncTopicClass.SUPPLY_DONATIONS, unit), List.of("donations"));
      }
    }
    return changed;
  }

  private int record(List<UUID> rows, UUID retiredId, UUID survivorId, String subject) {
    for (UUID id : rows) {
      auditRecorder.record(
          SupplyAuditEventType.SUPPLY_CATALOGUE_REASSIGNED,
          id,
          null,
          null,
          "retiredItem=" + retiredId + ";survivorItem=" + survivorId + ";subject=" + subject);
    }
    return rows.size();
  }
}
