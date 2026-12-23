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

package de.greluc.krt.profit.basetool.backend.loadout.internal;

import de.greluc.krt.profit.basetool.backend.audit.api.AuditDetails;
import de.greluc.krt.profit.basetool.backend.audit.api.AuditRecorder;
import de.greluc.krt.profit.basetool.backend.audit.api.LoadoutAuditEventType;
import de.greluc.krt.profit.basetool.backend.catalogue.api.LoadoutShipTypes;
import de.greluc.krt.profit.basetool.backend.hangar.api.Ship;
import de.greluc.krt.profit.basetool.backend.hangar.api.ShipRepository;
import de.greluc.krt.profit.basetool.backend.kernel.Entities;
import de.greluc.krt.profit.basetool.backend.kernel.NotFoundException;
import de.greluc.krt.profit.basetool.backend.kernel.OptimisticLock;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutProblemCode;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutRefusedException;
import java.time.Instant;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Lists, creates, copies, relabels and deletes the loadouts of a member's own ships
 * (REQ-LOADOUT-001, REQ-LOADOUT-012, REQ-LOADOUT-014, REQ-LOADOUT-015).
 *
 * <p>Every write locks the ship's row first, so the limit and the unique name hold under concurrent
 * writes, and a write waits for a deletion of the ship instead of deadlocking with it. Another
 * member's ship and its loadouts read as missing.
 */
@Service
@RequiredArgsConstructor
public class LoadoutService {

  /** How many loadouts a ship holds at most. */
  static final int MAX_PER_SHIP = 10;

  private static final String SHIP_NOT_FOUND = "Ship not found";
  private static final String LOADOUT_NOT_FOUND = "Loadout not found";
  private static final String ORIGIN = "origin";

  private final LoadoutRepository loadouts;
  private final ShipRepository ships;
  private final LoadoutShipTypes shipTypes;
  private final AuditRecorder auditRecorder;

  /**
   * Lists the loadouts of one of the member's ships, dormant ones included.
   *
   * @param userId the member's {@code app_user.id}
   * @param shipId the ship
   * @return the ship's loadouts and whether its type carries any
   * @throws NotFoundException when the member has no such ship
   */
  @Transactional(readOnly = true)
  public @NotNull ShipLoadoutsDto view(@NotNull UUID userId, @NotNull UUID shipId) {
    Ship ship = Entities.require(ships.findHeldBy(shipId, userId), SHIP_NOT_FOUND);
    return new ShipLoadoutsDto(
        shipId,
        shipTypes.carriesLoadouts(ship.getShipType()),
        loadouts.findByShipIdOrderByCreatedAtAscIdAsc(shipId).stream()
            .map(LoadoutDto::of)
            .toList());
  }

  /**
   * Creates an empty loadout on one of the member's ships; it is not active.
   *
   * @param userId the member's {@code app_user.id}
   * @param shipId the ship
   * @param request the name and the optional Erkul link
   * @return the stored loadout
   * @throws NotFoundException when the member has no such ship
   * @throws LoadoutRefusedException when the ship's type carries no loadouts, the ship holds ten or
   *     the name is taken
   */
  @Transactional
  public @NotNull LoadoutDto create(
      @NotNull UUID userId, @NotNull UUID shipId, @NotNull LoadoutCreateRequest request) {
    Ship ship = writableShip(userId, shipId);
    return add(ship, request.name(), request.erkulUrl(), Origin.CREATED);
  }

  /**
   * Copies a loadout onto the same ship under a new name; the copy is not active.
   *
   * @param userId the member's {@code app_user.id}
   * @param loadoutId the loadout to copy
   * @param request the copy's name
   * @return the stored copy
   * @throws NotFoundException when no ship of the member has such a loadout
   * @throws LoadoutRefusedException when the loadout is dormant, the ship holds ten or the name is
   *     taken
   */
  @Transactional
  public @NotNull LoadoutDto copy(
      @NotNull UUID userId, @NotNull UUID loadoutId, @NotNull LoadoutCopyRequest request) {
    Ship ship = writableShip(userId, shipOf(loadoutId));
    Loadout source = loadout(loadoutId);
    return add(ship, request.name(), source.getErkulUrl(), Origin.COPIED);
  }

  /**
   * Changes a loadout's name and Erkul link behind their own counter; a write that keeps both
   * changes and records nothing.
   *
   * @param userId the member's {@code app_user.id}
   * @param loadoutId the loadout
   * @param request the name, the link and the counter the caller last saw
   * @return the loadout as it is after the change
   * @throws NotFoundException when no ship of the member has such a loadout
   * @throws LoadoutRefusedException when the loadout is dormant or the name is taken
   * @throws ObjectOptimisticLockingFailureException when the counter is stale
   */
  @Transactional
  public @NotNull LoadoutDto changeLabel(
      @NotNull UUID userId, @NotNull UUID loadoutId, @NotNull LoadoutLabelRequest request) {
    Ship ship = writableShip(userId, shipOf(loadoutId));
    Loadout loadout = loadout(loadoutId);
    long seen = request.labelVersion();
    OptimisticLock.checkRequired(loadout.getLabelVersion(), seen, Loadout.class, loadoutId);
    boolean nameChanged = !loadout.getName().equals(request.name());
    boolean erkulUrlChanged = !Objects.equals(loadout.getErkulUrl(), request.erkulUrl());
    if (!nameChanged && !erkulUrlChanged) {
      return LoadoutDto.of(loadout);
    }
    requireFreeName(ship.getId(), request.name(), loadoutId);
    String shipTypeName = ship.getShipType().getName();
    if (loadouts.changeLabelIfVersionMatches(
            loadoutId, request.name(), request.erkulUrl(), seen, Instant.now())
        == 0) {
      throw new ObjectOptimisticLockingFailureException(Loadout.class, loadoutId);
    }
    auditRecorder.record(
        LoadoutAuditEventType.LOADOUT_LABEL_CHANGED,
        loadoutId,
        shipTypeName,
        userId,
        AuditDetails.of("nameChanged", nameChanged).with("erkulLinkChanged", erkulUrlChanged));
    return LoadoutDto.of(loadout(loadoutId));
  }

  /**
   * Deletes a loadout, a dormant one included.
   *
   * @param userId the member's {@code app_user.id}
   * @param loadoutId the loadout
   * @throws NotFoundException when no ship of the member has such a loadout
   */
  @Transactional
  public void delete(@NotNull UUID userId, @NotNull UUID loadoutId) {
    Ship ship = lockedShip(userId, shipOf(loadoutId));
    loadouts.delete(loadout(loadoutId));
    auditRecorder.record(
        LoadoutAuditEventType.LOADOUT_DELETED,
        loadoutId,
        ship.getShipType().getName(),
        userId,
        null);
  }

  /**
   * Stores a new loadout in the ship's first free place and audits it.
   *
   * @param ship the locked ship
   * @param name the name
   * @param erkulUrl the Erkul link, or {@code null}
   * @param origin where the loadout comes from
   * @return the stored loadout
   */
  private @NotNull LoadoutDto add(
      @NotNull Ship ship, @NotNull String name, @Nullable String erkulUrl, @NotNull Origin origin) {
    int place = freePlace(ship.getId());
    requireFreeName(ship.getId(), name, null);
    Loadout loadout = new Loadout();
    loadout.setShipId(ship.getId());
    loadout.setPlace(place);
    loadout.setName(name);
    loadout.setErkulUrl(erkulUrl);
    Loadout saved = loadouts.saveAndFlush(loadout);
    auditRecorder.record(
        LoadoutAuditEventType.LOADOUT_CREATED,
        saved.getId(),
        ship.getShipType().getName(),
        ship.getOwner().getId(),
        AuditDetails.of(ORIGIN, origin));
    return LoadoutDto.of(saved);
  }

  /**
   * Finds the lowest place no loadout of a ship takes.
   *
   * @param shipId the locked ship
   * @return the place, from 1
   * @throws LoadoutRefusedException when every place is taken
   */
  private int freePlace(@NotNull UUID shipId) {
    Set<Integer> taken =
        loadouts.findByShipIdOrderByCreatedAtAscIdAsc(shipId).stream()
            .map(Loadout::getPlace)
            .collect(Collectors.toSet());
    return IntStream.rangeClosed(1, MAX_PER_SHIP)
        .filter(place -> !taken.contains(place))
        .findFirst()
        .orElseThrow(() -> new LoadoutRefusedException(LoadoutProblemCode.LOADOUT_LIMIT_REACHED));
  }

  /**
   * Refuses a name another loadout of the ship has, ignoring case.
   *
   * @param shipId the locked ship
   * @param name the name
   * @param self the loadout that takes the name, or {@code null} for a new one
   * @throws LoadoutRefusedException when the name is taken
   */
  private void requireFreeName(@NotNull UUID shipId, @NotNull String name, @Nullable UUID self) {
    if (loadouts.findIdByShipIdAndName(shipId, name).filter(id -> !id.equals(self)).isPresent()) {
      throw new LoadoutRefusedException(LoadoutProblemCode.LOADOUT_NAME_TAKEN);
    }
  }

  /**
   * Locks a ship of the member for a write other than a deletion.
   *
   * @param userId the member
   * @param shipId the ship
   * @return the locked ship
   * @throws LoadoutRefusedException when the ship's type carries no loadouts
   */
  private @NotNull Ship writableShip(@NotNull UUID userId, @NotNull UUID shipId) {
    Ship ship = lockedShip(userId, shipId);
    if (!shipTypes.carriesLoadouts(ship.getShipType())) {
      throw new LoadoutRefusedException(LoadoutProblemCode.LOADOUT_SHIP_TYPE_CARRIES_NONE);
    }
    return ship;
  }

  /**
   * Locks a ship of the member.
   *
   * @param userId the member
   * @param shipId the ship
   * @return the locked ship
   */
  private @NotNull Ship lockedShip(@NotNull UUID userId, @NotNull UUID shipId) {
    return Entities.require(ships.lockHeldBy(shipId, userId), SHIP_NOT_FOUND);
  }

  /**
   * Finds the ship of a loadout, before that ship is locked.
   *
   * @param loadoutId the loadout
   * @return the ship's id
   */
  private @NotNull UUID shipOf(@NotNull UUID loadoutId) {
    return Entities.require(loadouts.findShipIdById(loadoutId), LOADOUT_NOT_FOUND);
  }

  /**
   * Reads a loadout.
   *
   * @param loadoutId the loadout
   * @return the loadout
   */
  private @NotNull Loadout loadout(@NotNull UUID loadoutId) {
    return Entities.require(loadouts.findById(loadoutId), LOADOUT_NOT_FOUND);
  }

  /** Where a new loadout comes from, as its audit row names it. */
  private enum Origin {

    /** The member created it empty. */
    CREATED,

    /** The member copied another loadout of the ship. */
    COPIED
  }
}
