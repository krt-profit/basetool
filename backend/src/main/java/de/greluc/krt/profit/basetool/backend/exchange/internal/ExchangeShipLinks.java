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

package de.greluc.krt.profit.basetool.backend.exchange.internal;

import java.time.Clock;
import java.util.Optional;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.springframework.stereotype.Component;

/**
 * The calling installation's stored links of its ship ids to the member's ships (REQ-XCH-017): the
 * plan a ship change set decides its ops against, and the writes that point an id at a ship.
 */
@Component
@RequiredArgsConstructor
class ExchangeShipLinks {

  private final ExchangeShipLinkRepository linkRepository;
  private final ExchangeJournalService journalService;
  private final Clock clock;

  /**
   * Starts the plan of one change set from the installation's stored links.
   *
   * @param caller the client, installation and member the change set runs for
   * @return the installation's links as the change set's ops move them
   */
  @NotNull
  ExchangeShipLinkPlan plan(@NotNull ExchangeCaller caller) {
    return new ExchangeShipLinkPlan(linkRepository, caller);
  }

  /**
   * Points the installation's id at a ship and journals the link a {@code link} op makes.
   *
   * @param caller the client, installation and member whose id is linked
   * @param batch the change set's id
   * @param externalId the installation's id
   * @param shipId the ship
   */
  void link(
      @NotNull ExchangeCaller caller,
      @NotNull UUID batch,
      @NotNull String externalId,
      @NotNull UUID shipId) {
    String before = relink(caller, externalId, shipId);
    journalService.record(
        caller,
        batch,
        ExchangeJournalAction.SHIP_LINK,
        shipId.toString(),
        false,
        before == null ? null : ExchangeShipJournal.linkState(before),
        ExchangeShipJournal.linkState(externalId));
  }

  /**
   * Points the installation's id at a ship, moving it off any other ship.
   *
   * @param caller the client, installation and member whose id is moved
   * @param externalId the installation's id
   * @param shipId the ship
   * @return the id the ship was linked to before, or {@code null}
   */
  @Nullable
  String relink(@NotNull ExchangeCaller caller, @NotNull String externalId, @NotNull UUID shipId) {
    Optional<ExchangeShipLink> ofShip =
        linkRepository.findByUserIdAndClientIdAndInstallationKeyAndShipId(
            caller.member(), caller.clientId(), caller.installationKey(), shipId);
    if (ofShip.filter(ship -> ship.getExternalId().equals(externalId)).isPresent()) {
      return externalId;
    }
    ofShip.ifPresent(linkRepository::delete);
    linkRepository
        .findByUserIdAndClientIdAndInstallationKeyAndExternalId(
            caller.member(), caller.clientId(), caller.installationKey(), externalId)
        .ifPresent(linkRepository::delete);
    linkRepository.flush();
    linkRepository.save(
        ExchangeShipLink.builder()
            .id(UUID.randomUUID())
            .userId(caller.member())
            .clientId(caller.clientId())
            .installationKey(caller.installationKey())
            .externalId(externalId)
            .shipId(shipId)
            .createdAt(clock.instant())
            .build());
    return ofShip.map(ExchangeShipLink::getExternalId).orElse(null);
  }
}
