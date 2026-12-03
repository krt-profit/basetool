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

package de.greluc.krt.profit.basetool.backend.bank.internal;

import de.greluc.krt.profit.basetool.backend.identity.api.UserRepository;
import de.greluc.krt.profit.basetool.backend.kernel.BadRequestException;
import de.greluc.krt.profit.basetool.backend.kernel.NotFoundException;
import de.greluc.krt.profit.basetool.backend.kernel.StringNormalization;
import de.greluc.krt.profit.basetool.backend.orgunit.api.OrgUnitMembershipOptionDto;
import de.greluc.krt.profit.basetool.backend.orgunit.api.OrgUnitMembershipQueryService;
import java.util.Objects;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.Nullable;
import org.springframework.stereotype.Component;

/**
 * Resolves the counterparty a deposit or withdrawal names into the snapshot its transaction header
 * keeps (REQ-BANK-044).
 */
@Component
@RequiredArgsConstructor
class BankCounterparties {

  /** Looks up a registered counterparty. */
  private final UserRepository userRepository;

  /** Lists a registered counterparty's memberships and the active org units. */
  private final OrgUnitMembershipQueryService orgUnitMembershipQueryService;

  /**
   * Resolves an optional counterparty: either a registered user, whose org unit must be one of
   * their memberships, or an external free-text name, whose org unit may be any active one.
   *
   * @param userId the registered counterparty user id, or {@code null}
   * @param externalName the external free-text counterparty name, or {@code null}/blank
   * @param orgUnitId the counterparty's chosen org unit, or {@code null}
   * @return the resolved snapshot, or {@code null} when no counterparty was chosen
   * @throws BadRequestException when both a user and an external name are given, when an org unit
   *     is named without a counterparty, when a registered user's org unit is not one of their
   *     memberships, or when an external counterparty's org unit does not exist / is inactive
   * @throws NotFoundException when the named registered counterparty user does not exist
   */
  @Nullable
  CounterpartySnapshot resolve(
      @Nullable UUID userId, @Nullable String externalName, @Nullable UUID orgUnitId) {
    String external = StringNormalization.trimToNull(externalName);
    if (userId != null && external != null) {
      throw new BadRequestException(
          "A counterparty is either a registered user or an external free-text name, not both");
    }
    if (userId == null && external == null) {
      if (orgUnitId != null) {
        throw new BadRequestException("A counterparty org unit requires a counterparty");
      }
      return null;
    }
    if (userId != null) {
      return RegisteredCounterpartyResolver.resolve(
          userRepository, orgUnitMembershipQueryService, userId, orgUnitId);
    }
    String externalHandle = Objects.requireNonNull(external);
    if (orgUnitId == null) {
      return new CounterpartySnapshot(null, externalHandle, null, null);
    }
    OrgUnitMembershipOptionDto orgUnit =
        orgUnitMembershipQueryService.listAllActiveOrgUnitOptionsAllKinds().stream()
            .filter(option -> option.orgUnitId().equals(orgUnitId))
            .findFirst()
            .orElseThrow(() ->
                new BadRequestException(
                    "The selected counterparty org unit does not exist or is inactive"));
    return new CounterpartySnapshot(
        null, externalHandle, orgUnit.orgUnitId(), orgUnit.orgUnitName());
  }
}
