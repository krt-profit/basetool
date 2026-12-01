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

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * The calling installation's ship links as the planned ops of one ship change set leave them
 * (REQ-XCH-017): it starts from the stored links and records what each earlier op links, frees or
 * creates a ship for, so a later op is decided as if the earlier ones had run.
 */
final class ExchangeShipLinkPlan {

  /** The ship an id points at while an earlier op of the batch still creates it. */
  static final UUID PENDING = new UUID(0, 0);

  private final ExchangeShipLinkRepository linkRepository;

  /** The caller. */
  private final ExchangeCaller caller;

  /** The ship each id points at after the earlier ops, {@code null} for an id they freed. */
  private final Map<String, UUID> shipByExternal = new HashMap<>();

  /** The id each ship is linked to after the earlier ops, {@code null} for a ship they freed. */
  private final Map<UUID, String> externalByShip = new HashMap<>();

  /** The ids an earlier op creates a ship for. */
  private final Set<String> claimed = new HashSet<>();

  /**
   * Starts from the stored links.
   *
   * @param linkRepository the stored links, inside the caller's transaction
   * @param caller the client, installation and member whose links are planned
   */
  ExchangeShipLinkPlan(
      @NotNull ExchangeShipLinkRepository linkRepository, @NotNull ExchangeCaller caller) {
    this.linkRepository = linkRepository;
    this.caller = caller;
  }

  /**
   * Returns the ship an id points at.
   *
   * @param externalId the installation's id
   * @return the ship, {@link #PENDING} while an earlier op creates it, or {@code null} when the id
   *     is free
   */
  @Nullable
  UUID shipOf(@NotNull String externalId) {
    if (claimed.contains(externalId)) {
      return PENDING;
    }
    if (shipByExternal.containsKey(externalId)) {
      return shipByExternal.get(externalId);
    }
    return linkRepository
        .findByUserIdAndClientIdAndInstallationKeyAndExternalId(
            caller.member(), caller.clientId(), caller.installationKey(), externalId)
        .map(ExchangeShipLink::getShipId)
        .orElse(null);
  }

  /**
   * Returns the id a ship is linked to.
   *
   * @param shipId the ship
   * @return the id, or {@code null} when the ship is not linked
   */
  @Nullable
  String externalOf(@NotNull UUID shipId) {
    if (externalByShip.containsKey(shipId)) {
      return externalByShip.get(shipId);
    }
    return linkRepository
        .findByUserIdAndClientIdAndInstallationKeyAndShipId(
            caller.member(), caller.clientId(), caller.installationKey(), shipId)
        .map(ExchangeShipLink::getExternalId)
        .orElse(null);
  }

  /**
   * Records a link an earlier op makes, freeing what it replaces.
   *
   * @param externalId the installation's id
   * @param shipId the ship
   */
  void link(@NotNull String externalId, @NotNull UUID shipId) {
    UUID previousShip = shipOf(externalId);
    if (previousShip != null) {
      externalByShip.put(previousShip, null);
    }
    String previousId = externalOf(shipId);
    if (previousId != null) {
      shipByExternal.put(previousId, null);
    }
    shipByExternal.put(externalId, shipId);
    externalByShip.put(shipId, externalId);
  }

  /**
   * Records an id an earlier op creates a ship for.
   *
   * @param externalId the installation's id
   */
  void claim(@NotNull String externalId) {
    claimed.add(externalId);
  }
}
