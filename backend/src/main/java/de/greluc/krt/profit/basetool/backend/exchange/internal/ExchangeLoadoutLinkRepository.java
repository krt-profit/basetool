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

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

/** The installations' links of their loadout ids to the members' loadouts (REQ-LXCH-003). */
public interface ExchangeLoadoutLinkRepository extends JpaRepository<ExchangeLoadoutLink, UUID> {

  /**
   * Finds the link of an installation's id.
   *
   * @param userId the member
   * @param clientId the client
   * @param installationKey the installation
   * @param externalId the installation's id
   * @return the link, or empty when the id is not linked
   */
  Optional<ExchangeLoadoutLink> findByUserIdAndClientIdAndInstallationKeyAndExternalId(
      UUID userId, String clientId, String installationKey, String externalId);

  /**
   * Finds an installation's link of a loadout.
   *
   * @param userId the member
   * @param clientId the client
   * @param installationKey the installation
   * @param loadoutId the loadout
   * @return the link, or empty when the installation has none
   */
  Optional<ExchangeLoadoutLink> findByUserIdAndClientIdAndInstallationKeyAndLoadoutId(
      UUID userId, String clientId, String installationKey, UUID loadoutId);

  /**
   * Lists an installation's links of the given loadouts.
   *
   * @param userId the member
   * @param clientId the client
   * @param installationKey the installation
   * @param loadoutIds the loadouts
   * @return the links among them
   */
  List<ExchangeLoadoutLink> findByUserIdAndClientIdAndInstallationKeyAndLoadoutIdIn(
      UUID userId, String clientId, String installationKey, Collection<UUID> loadoutIds);
}
