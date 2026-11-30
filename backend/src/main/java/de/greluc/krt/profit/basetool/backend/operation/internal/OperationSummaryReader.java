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

package de.greluc.krt.profit.basetool.backend.operation.internal;

import de.greluc.krt.profit.basetool.backend.mission.api.MissionOperationReferenceDto;
import de.greluc.krt.profit.basetool.backend.mission.api.OperationLinkability;
import de.greluc.krt.profit.basetool.backend.mission.api.OperationSummaryProvider;
import java.util.Collection;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * Tells the mission module the id and name of the operations its missions belong to, and whether
 * the caller may link a mission to an operation, by the operation edit rule.
 */
@Component
@RequiredArgsConstructor
public class OperationSummaryReader implements OperationSummaryProvider {

  private final OperationRepository operationRepository;
  private final OperationAccessPolicy operationAccessPolicy;
  private final OperationPayoutStatusRepository payoutStatusRepository;

  @Override
  @Transactional(readOnly = true)
  public @NotNull Map<UUID, MissionOperationReferenceDto> operations(
      @NotNull Collection<UUID> ids) {
    Map<UUID, MissionOperationReferenceDto> byId = new HashMap<>();
    if (ids.isEmpty()) {
      return byId;
    }
    for (MissionOperationReferenceDto reference : operationRepository.findMissionReferences(ids)) {
      byId.put(reference.id(), reference);
    }
    return byId;
  }

  @Override
  @Transactional(readOnly = true)
  public @NotNull OperationLinkability linkability(@NotNull UUID operationId) {
    var operation = operationRepository.findById(operationId);
    if (operation.isEmpty()) {
      return OperationLinkability.NO_SUCH_OPERATION;
    }
    if (!operationAccessPolicy.canEdit(operation.orElseThrow())) {
      return OperationLinkability.NOT_LINKABLE;
    }
    return hasPaidOutPayouts(operationId)
        ? OperationLinkability.SETTLED
        : OperationLinkability.LINKABLE;
  }

  @Override
  @Transactional(readOnly = true)
  public boolean hasPaidOutPayouts(@NotNull UUID operationId) {
    return payoutStatusRepository.existsByOperationIdAndPaidOutTrue(operationId);
  }
}
