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
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.springframework.stereotype.Component;

/** Reads and writes an installation's own ids for the member's loadouts (REQ-LXCH-006). */
@Component
@RequiredArgsConstructor
class ExchangeLoadoutLinks {

  private final ExchangeLoadoutLinkRepository links;
  private final Clock clock;

  /**
   * Finds the loadout an id of the calling installation names.
   *
   * @param caller the client, installation and member
   * @param externalId the installation's id
   * @return the loadout, or {@code null} when the id is not linked
   */
  @Nullable
  UUID loadoutOf(@NotNull ExchangeCaller caller, @NotNull String externalId) {
    return links
        .findByUserIdAndClientIdAndInstallationKeyAndExternalId(
            caller.member(), caller.clientId(), caller.installationKey(), externalId)
        .map(ExchangeLoadoutLink::getLoadoutId)
        .orElse(null);
  }

  /**
   * Finds the calling installation's id for a loadout.
   *
   * @param caller the client, installation and member
   * @param loadoutId the loadout
   * @return the installation's id, or {@code null} when it has none
   */
  @Nullable
  String externalOf(@NotNull ExchangeCaller caller, @NotNull UUID loadoutId) {
    return links
        .findByUserIdAndClientIdAndInstallationKeyAndLoadoutId(
            caller.member(), caller.clientId(), caller.installationKey(), loadoutId)
        .map(ExchangeLoadoutLink::getExternalId)
        .orElse(null);
  }

  /**
   * Attaches an id of the calling installation to a loadout without one, taking it from the loadout
   * that had it.
   *
   * @param caller the client, installation and member
   * @param externalId the installation's id
   * @param loadoutId the loadout
   */
  void attach(@NotNull ExchangeCaller caller, @NotNull String externalId, @NotNull UUID loadoutId) {
    links
        .findByUserIdAndClientIdAndInstallationKeyAndExternalId(
            caller.member(), caller.clientId(), caller.installationKey(), externalId)
        .ifPresent(links::delete);
    links.flush();
    links.saveAndFlush(
        ExchangeLoadoutLink.builder()
            .id(UUID.randomUUID())
            .userId(caller.member())
            .clientId(caller.clientId())
            .installationKey(caller.installationKey())
            .externalId(externalId)
            .loadoutId(loadoutId)
            .createdAt(clock.instant())
            .build());
  }

  /**
   * Takes an id of an installation off a loadout, if it still is there.
   *
   * @param caller the client, installation and member
   * @param externalId the installation's id
   * @param loadoutId the loadout
   */
  void detach(@NotNull ExchangeCaller caller, @NotNull String externalId, @NotNull UUID loadoutId) {
    links
        .findByUserIdAndClientIdAndInstallationKeyAndLoadoutId(
            caller.member(), caller.clientId(), caller.installationKey(), loadoutId)
        .filter(link -> link.getExternalId().equals(externalId))
        .ifPresent(links::delete);
    links.flush();
  }
}
