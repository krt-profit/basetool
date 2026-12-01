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

package de.greluc.krt.profit.basetool.backend.blueprint.internal;

import de.greluc.krt.profit.basetool.backend.audit.api.AuditDetails;
import de.greluc.krt.profit.basetool.backend.audit.api.AuditEventType;
import de.greluc.krt.profit.basetool.backend.audit.api.AuditRecorder;
import de.greluc.krt.profit.basetool.backend.blueprint.api.ResolvedProduct;
import de.greluc.krt.profit.basetool.backend.kernel.BadRequestException;
import de.greluc.krt.profit.basetool.backend.kernel.NotFoundException;
import de.greluc.krt.profit.basetool.backend.kernel.OptimisticLock;
import de.greluc.krt.profit.basetool.backend.livesync.api.LiveSyncPublisher;
import de.greluc.krt.profit.basetool.backend.livesync.api.LiveSyncTopic;
import de.greluc.krt.profit.basetool.backend.livesync.api.LiveSyncTopicClass;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Publishes reviewer-approved import names and preserves each proposing member's own choice. */
@Service
@RequiredArgsConstructor
public class BlueprintAliasReviews {

  private final BlueprintAliasReviewRepository reviews;
  private final BlueprintProductService products;
  private final AuditRecorder auditRecorder;
  private final LiveSyncPublisher liveSync;

  /**
   * Lists the pending name choices visible to reviewers.
   *
   * @param page requested window
   * @return the pending mappings, their proposers and the number of members using each choice
   */
  @Transactional(readOnly = true)
  public Page<BlueprintAliasReviewRow> pending(Pageable page) {
    return reviews.pending(page);
  }

  /**
   * Records a review and, on approval or retargeting, publishes the catalogue-checked target.
   *
   * @param id selected proposal
   * @param request decision and displayed version
   */
  @Transactional
  public void decide(UUID id, @NotNull BlueprintAliasDecisionRequest request) {
    BlueprintExternalAlias proposal =
        reviews.lockCandidates(id).stream()
            .filter(row ->
                row.getId().equals(id)
                    && row.getReviewStatus() == BlueprintAliasReviewStatus.PENDING)
            .findFirst()
            .orElseThrow(() ->
                new ObjectOptimisticLockingFailureException(BlueprintExternalAlias.class, id));
    OptimisticLock.checkRequired(
        proposal.getVersion(), request.version(), BlueprintExternalAlias.class, id);
    if ((request.decision() == BlueprintAliasDecision.RETARGET)
        != (request.productKey() != null && !request.productKey().isBlank())) {
      throw new BadRequestException("error.personalBlueprint.aliasReview.target");
    }
    boolean published = request.decision() != BlueprintAliasDecision.REJECT;
    AuditDetails details = AuditDetails.of("proposedProduct", proposal.getProductKey());
    if (published) {
      String key =
          request.decision() == BlueprintAliasDecision.RETARGET
              ? request.productKey()
              : proposal.getProductKey();
      ResolvedProduct target =
          products
              .resolveByProductKey(key)
              .orElseThrow(
                  () -> new NotFoundException("error.personalBlueprint.aliasReview.product"));
      reviews.publish(id, target.productKey(), target.productName(), target.outputItemId());
      details.with("product", target.productKey());
    }
    int affected = reviews.closeCandidate(id, published);
    AuditEventType event =
        switch (request.decision()) {
          case APPROVE -> AuditEventType.BLUEPRINT_ALIAS_APPROVED;
          case REJECT -> AuditEventType.BLUEPRINT_ALIAS_REJECTED;
          case RETARGET -> AuditEventType.BLUEPRINT_ALIAS_RETARGETED;
        };
    auditRecorder.record(event, id, null, null, details.with("affectedProposals", affected));
    changed();
  }

  /** Refreshes the administrative queue after the enclosing transaction commits. */
  void changed() {
    liveSync.publishAfterCommit(
        LiveSyncTopic.global(LiveSyncTopicClass.CATALOGUE_ADMIN), List.of("blueprint-aliases"));
  }
}
