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

package de.greluc.krt.profit.basetool.backend.reputation.internal;

import de.greluc.krt.profit.basetool.backend.audit.api.AuditDetails;
import de.greluc.krt.profit.basetool.backend.audit.api.AuditRecorder;
import de.greluc.krt.profit.basetool.backend.audit.api.ReputationAuditEventType;
import de.greluc.krt.profit.basetool.backend.kernel.OptimisticLock;
import java.util.Set;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Reads and writes a member's opt-in to show their standings in the reputation overview of every
 * org unit (REQ-REP-008). A member without a row has not opted in and is read at version 0, the
 * version the first written row starts at.
 */
@Service
@RequiredArgsConstructor
public class MemberReputationSharings {

  private final MemberReputationSharingRepository repository;
  private final AuditRecorder auditRecorder;
  private final ReputationUnitLiveSync unitLiveSync;

  /**
   * Reads a member's opt-in.
   *
   * @param userId the member's {@code app_user.id}
   * @return the stored opt-in and the version to echo back
   */
  @Transactional(readOnly = true)
  public @NotNull MemberReputationSharingDto view(@NotNull UUID userId) {
    return repository
        .findById(userId)
        .map(MemberReputationSharings::dto)
        .orElseGet(() -> new MemberReputationSharingDto(false, 0L));
  }

  /**
   * Returns the ids of every member who shows their standings to every org unit.
   *
   * @return the member ids; never {@code null}, possibly empty
   */
  @Transactional(readOnly = true)
  public @NotNull Set<UUID> userIdsSharingGlobally() {
    return repository.findIdsSharingGlobally();
  }

  /**
   * Sets a member's opt-in. A change is audited as {@link
   * ReputationAuditEventType#REPUTATION_SHARING_CHANGED} and announced to the unit overviews after
   * the commit; a write that keeps the value changes nothing.
   *
   * @param userId the member's {@code app_user.id}
   * @param request the new value and the version the caller last read, 0 for a member without a row
   * @return the stored opt-in and its version
   * @throws org.springframework.orm.ObjectOptimisticLockingFailureException when the version is
   *     stale
   */
  @Transactional
  public @NotNull MemberReputationSharingDto update(
      @NotNull UUID userId, @NotNull MemberReputationSharingRequest request) {
    MemberReputationSharing sharing = repository.findById(userId).orElse(null);
    OptimisticLock.checkOptionalClient(
        sharing == null ? Long.valueOf(0L) : sharing.getVersion(),
        request.version(),
        MemberReputationSharing.class,
        userId);
    boolean shareGlobally = request.shareGlobally();
    if (sharing != null && sharing.isShareGlobally() == shareGlobally) {
      return dto(sharing);
    }
    if (sharing == null) {
      if (!shareGlobally) {
        return new MemberReputationSharingDto(false, 0L);
      }
      sharing = new MemberReputationSharing();
      sharing.setId(userId);
    }
    sharing.setShareGlobally(shareGlobally);
    MemberReputationSharing saved = repository.saveAndFlush(sharing);
    auditRecorder.record(
        ReputationAuditEventType.REPUTATION_SHARING_CHANGED,
        null,
        null,
        userId,
        AuditDetails.of("enabled", shareGlobally));
    unitLiveSync.standingsChanged();
    return dto(saved);
  }

  private static @NotNull MemberReputationSharingDto dto(@NotNull MemberReputationSharing sharing) {
    Long version = sharing.getVersion();
    return new MemberReputationSharingDto(
        sharing.isShareGlobally(), version == null ? 0L : version);
  }
}
