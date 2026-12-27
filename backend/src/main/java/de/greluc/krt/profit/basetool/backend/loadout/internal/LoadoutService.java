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
import de.greluc.krt.profit.basetool.backend.hangar.api.Ship;
import de.greluc.krt.profit.basetool.backend.kernel.Entities;
import de.greluc.krt.profit.basetool.backend.kernel.NotFoundException;
import de.greluc.krt.profit.basetool.backend.kernel.OptimisticLock;
import de.greluc.krt.profit.basetool.backend.loadout.api.ChosenLoadoutObserver;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutCopied;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutCopyRequest;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutCreateRequest;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutDto;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutLabelRequest;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutProblemCode;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutRefusedException;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutSeen;
import de.greluc.krt.profit.basetool.backend.loadout.api.NotesAccess;
import java.time.Instant;
import java.util.List;
import java.util.Objects;
import java.util.OptionalInt;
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
 * writes. Another member's ship and its loadouts read as missing.
 *
 * <p>The writes run in the transaction of {@link LoadoutCommandService} or {@link
 * LoadoutBatchService}, which has checked the limits. They decide everything before they write.
 */
@Service
@RequiredArgsConstructor
public class LoadoutService {

  /** How many loadouts a ship holds at most. */
  static final int MAX_PER_SHIP = 10;

  static final String LOADOUT_NOT_FOUND = "Loadout not found";

  private final LoadoutRepository loadouts;
  private final LoadoutShips ships;
  private final ActiveLoadoutService activeLoadouts;
  private final LoadoutEquipmentStore equipment;
  private final LoadoutItemHold itemHold;
  private final LoadoutNoteStore notes;
  private final LoadoutConditions conditions;
  private final LoadoutShares shares;
  private final ChosenLoadoutObserver chosenLoadouts;
  private final AuditRecorder auditRecorder;

  /**
   * Lists the loadouts of one of the member's ships, dormant ones included.
   *
   * @param userId the member's {@code app_user.id}
   * @param shipId the ship
   * @return the ship's loadouts, which of them is active, which need attention, which are shared,
   *     which are chosen for a mission and whether its type carries any
   * @throws NotFoundException when the member has no such ship
   */
  @Transactional(readOnly = true)
  public @NotNull ShipLoadoutsDto view(@NotNull UUID userId, @NotNull UUID shipId) {
    Ship ship = ships.held(userId, shipId);
    List<LoadoutDto> listed =
        loadouts.findByShipIdOrderByCreatedAtAscIdAsc(shipId).stream()
            .map(LoadoutDtos::loadout)
            .toList();
    Set<UUID> flagged =
        conditions.ofShips(List.of(shipId)).stream()
            .filter(LoadoutCondition::needsAttention)
            .map(LoadoutCondition::loadoutId)
            .collect(Collectors.toUnmodifiableSet());
    List<UUID> listedIds = listed.stream().map(LoadoutDto::id).toList();
    return new ShipLoadoutsDto(
        shipId,
        ship.getName(),
        ship.getShipType().getName(),
        ships.carriesLoadouts(ship),
        activeLoadouts.of(shipId),
        listed,
        listedIds.stream().filter(flagged::contains).toList(),
        shares.of(userId, listedIds),
        listedIds.isEmpty() ? List.of() : chosenLoadouts.unfinishedMissions(listedIds));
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
  public @NotNull LoadoutDto create(
      @NotNull UUID userId, @NotNull UUID shipId, @NotNull LoadoutCreateRequest request) {
    Ship ship = ships.lockCarrying(userId, shipId);
    return add(ship, request.name(), request.erkulUrl(), LoadoutContent.EMPTY);
  }

  /**
   * Copies a loadout with everything it sets onto the same ship under a new name; the copy is not
   * active.
   *
   * @param userId the member's {@code app_user.id}
   * @param loadoutId the loadout to copy
   * @param request the copy's name
   * @param access whether the answer tells of the notes
   * @return the stored copy, with the number of copied notes when the caller may know it
   * @throws NotFoundException when no ship of the member has such a loadout
   * @throws LoadoutRefusedException when the loadout is dormant, the ship holds ten or the name is
   *     taken
   * @throws ObjectOptimisticLockingFailureException when a merge retired an item of the loadout
   *     while it was copied
   */
  public @NotNull LoadoutCopied copy(
      @NotNull UUID userId,
      @NotNull UUID loadoutId,
      @NotNull LoadoutCopyRequest request,
      @NotNull NotesAccess access) {
    Ship ship = ships.lockCarryingOf(userId, loadoutId);
    Loadout source = loadout(loadoutId);
    LoadoutContent content =
        new LoadoutContent(equipment.of(source), source.getBuildVersion(), LoadoutOrigin.COPIED);
    itemHold.holdAll(content.sets().itemIds(), loadoutId);
    LoadoutDto copy = add(ship, request.name(), source.getErkulUrl(), content);
    int copiedNotes = notes.copy(loadoutId, copy.id());
    return new LoadoutCopied(copy, access == NotesAccess.GRANTED ? copiedNotes : null);
  }

  /**
   * Stores what a member took over from a share as an own loadout; a taken name gets a number.
   *
   * @param ship the member's ship, locked by the caller
   * @param name the name the member wants
   * @param content what the share sets, its items held by the caller
   * @return the new loadout, which is not active
   * @throws LoadoutRefusedException when the ship already holds ten loadouts
   */
  @NotNull
  LoadoutDto takeOver(@NotNull Ship ship, @NotNull String name, @NotNull LoadoutContent content) {
    String free =
        LoadoutNames.free(
            name, wished -> loadouts.findIdByShipIdAndName(ship.getId(), wished).isPresent());
    return add(ship, free, null, content);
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
  public @NotNull LoadoutDto changeLabel(
      @NotNull UUID userId, @NotNull UUID loadoutId, @NotNull LoadoutLabelRequest request) {
    Ship ship = ships.lockCarryingOf(userId, loadoutId);
    Loadout loadout = loadout(loadoutId);
    long seen = request.labelVersion();
    OptimisticLock.checkRequired(loadout.getLabelVersion(), seen, Loadout.class, loadoutId);
    return relabel(ship, loadout, request.name(), request.erkulUrl());
  }

  /**
   * Puts an earlier name and Erkul link back, on a dormant loadout as well.
   *
   * @param userId the member's {@code app_user.id}
   * @param loadoutId the loadout
   * @param name the earlier name
   * @param erkulUrl the earlier link, or {@code null} for none
   * @throws NotFoundException when no ship of the member has such a loadout
   * @throws LoadoutRefusedException when another loadout of the ship has the name
   */
  void restoreLabel(
      @NotNull UUID userId,
      @NotNull UUID loadoutId,
      @NotNull String name,
      @Nullable String erkulUrl) {
    relabel(ships.lockOf(userId, loadoutId), loadout(loadoutId), name, erkulUrl);
  }

  private @NotNull LoadoutDto relabel(
      @NotNull Ship ship,
      @NotNull Loadout loadout,
      @NotNull String name,
      @Nullable String erkulUrl) {
    UUID loadoutId = loadout.getId();
    boolean nameChanged = !loadout.getName().equals(name);
    boolean erkulUrlChanged = !Objects.equals(loadout.getErkulUrl(), erkulUrl);
    if (!nameChanged && !erkulUrlChanged) {
      return LoadoutDtos.loadout(loadout);
    }
    requireFreeName(ship.getId(), name, loadoutId);
    final UUID userId = ship.getOwner().getId();
    String shipTypeName = ship.getShipType().getName();
    if (loadouts.changeLabelIfVersionMatches(
            loadoutId, name, erkulUrl, loadout.getLabelVersion(), Instant.now())
        == 0) {
      throw new ObjectOptimisticLockingFailureException(Loadout.class, loadoutId);
    }
    auditRecorder.record(
        LoadoutAuditEventType.LOADOUT_LABEL_CHANGED,
        loadoutId,
        shipTypeName,
        userId,
        AuditDetails.of("nameChanged", nameChanged).with("erkulLinkChanged", erkulUrlChanged));
    if (nameChanged) {
      shares.changed(List.of(loadoutId));
      shares.reportedChanged(List.of(loadoutId));
    }
    return LoadoutDtos.loadout(loadout(loadoutId));
  }

  /**
   * Deletes a loadout, a dormant one included; none is active when it was the active one, its share
   * ends, and the missions it was chosen for take the active one again.
   *
   * @param userId the member's {@code app_user.id}
   * @param loadoutId the loadout
   * @param seen both counters the caller last saw, or {@code null} to delete whatever changed since
   * @throws NotFoundException when no ship of the member has such a loadout
   * @throws ObjectOptimisticLockingFailureException when a counter is stale
   */
  public void delete(@NotNull UUID userId, @NotNull UUID loadoutId, @Nullable LoadoutSeen seen) {
    Ship ship = ships.lockOf(userId, loadoutId);
    Loadout loadout = loadout(loadoutId);
    if (seen != null) {
      OptimisticLock.checkRequired(
          loadout.getLabelVersion(), seen.labelVersion(), Loadout.class, loadoutId);
      OptimisticLock.checkRequired(
          loadout.getEquipmentVersion(), seen.equipmentVersion(), Loadout.class, loadoutId);
    }
    long entries = equipment.count(loadoutId);
    activeLoadouts.release(ship.getId(), loadoutId);
    boolean shared = shares.end(loadoutId);
    int choices = chosenLoadouts.beforeLoadoutDeleted(loadoutId);
    loadouts.delete(loadout);
    auditRecorder.record(
        LoadoutAuditEventType.LOADOUT_DELETED,
        loadoutId,
        ship.getShipType().getName(),
        userId,
        AuditDetails.of(LoadoutOrigin.ENTRIES, entries)
            .with("shared", shared)
            .with("missionChoices", choices));
  }

  /**
   * Stores a new loadout in the ship's first free place and audits it.
   *
   * @param ship the locked ship
   * @param name the name
   * @param erkulUrl the Erkul link, or {@code null}
   * @param content what it starts with
   * @return the stored loadout
   */
  private @NotNull LoadoutDto add(
      @NotNull Ship ship,
      @NotNull String name,
      @Nullable String erkulUrl,
      @NotNull LoadoutContent content) {
    int place =
        freePlace(ship.getId())
            .orElseThrow(
                () -> new LoadoutRefusedException(LoadoutProblemCode.LOADOUT_LIMIT_REACHED));
    requireFreeName(ship.getId(), name, null);
    Loadout loadout = new Loadout();
    loadout.setShipId(ship.getId());
    loadout.setPlace(place);
    loadout.setName(name);
    loadout.setErkulUrl(erkulUrl);
    LoadoutEquipment sets = content.sets();
    loadout.setPaintItemId(sets.paintItemId());
    loadout.setBuildVersion(content.buildVersion());
    Loadout saved = loadouts.saveAndFlush(loadout);
    equipment.write(saved.getId(), LoadoutEquipmentChange.between(LoadoutEquipment.NONE, sets));
    auditRecorder.record(
        LoadoutAuditEventType.LOADOUT_CREATED,
        saved.getId(),
        ship.getShipType().getName(),
        ship.getOwner().getId(),
        content.origin().details(sets.entries().size()));
    return LoadoutDtos.loadout(saved);
  }

  /**
   * Finds the lowest place no loadout of a ship takes.
   *
   * @param shipId the locked ship
   * @return the place, from 1, or empty when every place is taken
   */
  @NotNull
  OptionalInt freePlace(@NotNull UUID shipId) {
    Set<Integer> taken =
        loadouts.findByShipIdOrderByCreatedAtAscIdAsc(shipId).stream()
            .map(Loadout::getPlace)
            .collect(Collectors.toSet());
    return IntStream.rangeClosed(1, MAX_PER_SHIP)
        .filter(place -> !taken.contains(place))
        .findFirst();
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
   * Reads a loadout.
   *
   * @param loadoutId the loadout
   * @return the loadout
   */
  private @NotNull Loadout loadout(@NotNull UUID loadoutId) {
    return Entities.require(loadouts.findById(loadoutId), LOADOUT_NOT_FOUND);
  }
}
