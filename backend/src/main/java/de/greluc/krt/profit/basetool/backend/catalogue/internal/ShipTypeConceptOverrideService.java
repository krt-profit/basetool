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

package de.greluc.krt.profit.basetool.backend.catalogue.internal;

import de.greluc.krt.profit.basetool.backend.audit.api.AuditDetails;
import de.greluc.krt.profit.basetool.backend.audit.api.AuditEventType;
import de.greluc.krt.profit.basetool.backend.audit.api.AuditRecorder;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ConceptOverride;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ConceptShips;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipType;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipTypeDto;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipTypeMapper;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipTypeRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipTypeStatus;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipTypeStatusObserver;
import de.greluc.krt.profit.basetool.backend.kernel.Entities;
import de.greluc.krt.profit.basetool.backend.livesync.api.LiveSyncPublisher;
import de.greluc.krt.profit.basetool.backend.livesync.api.LiveSyncTopic;
import de.greluc.krt.profit.basetool.backend.livesync.api.LiveSyncTopicClass;
import de.greluc.krt.profit.basetool.backend.platform.api.CacheConfig;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.springframework.cache.annotation.CacheEvict;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * An administrator's concept-ship override of a ship type (REQ-P4K-081, ADR-0418): it changes the
 * override under its own counter, records the override's change and, when the type's concept mark
 * moves with it, the mark's change, which it also hands to every {@link ShipTypeStatusObserver}
 * inside the transaction, and tells every open catalogue reader once the change commits.
 */
@Service
@RequiredArgsConstructor
public class ShipTypeConceptOverrideService {

  /** The {@code cause} detail of a mark change an override made. */
  static final String CAUSE_OVERRIDE = "OVERRIDE";

  private final ShipTypeRepository shipTypeRepository;
  private final ShipTypeMapper shipTypeMapper;
  private final AuditRecorder auditRecorder;
  private final LiveSyncPublisher liveSyncPublisher;

  /** The modules told in the same transaction when the override moves the concept mark. */
  private final List<ShipTypeStatusObserver> statusObservers;

  /**
   * Sets a ship type's concept-ship override. The request names the override it wants, so a request
   * for the current one changes and records nothing, whatever counter it carries.
   *
   * @param id the ship type
   * @param state the override wanted
   * @param expectedVersion the override counter the caller last saw
   * @return the ship type after the change
   * @throws de.greluc.krt.profit.basetool.backend.kernel.NotFoundException when no ship type has
   *     the id
   * @throws ObjectOptimisticLockingFailureException when the counter is stale
   */
  @Transactional
  @CacheEvict(cacheNames = CacheConfig.SHIP_TYPES_CACHE, allEntries = true)
  @NotNull
  public ShipTypeDto change(
      @NotNull UUID id, @NotNull ConceptOverride state, long expectedVersion) {
    ShipType before = requireShipType(id);
    ConceptOverride from = before.getConceptOverride();
    if (from == state) {
      return shipTypeMapper.toDto(before);
    }
    boolean wasConceptShip = ConceptShips.isConceptShip(before);
    ShipTypeStatus fromStatus = ConceptShips.typeStatus(before);
    if (shipTypeRepository.changeConceptOverrideIfVersionMatches(id, state, expectedVersion) == 0) {
      throw new ObjectOptimisticLockingFailureException(ShipType.class, id);
    }
    ShipType after = requireShipType(id);
    auditRecorder.record(
        AuditEventType.CATALOGUE_SHIP_TYPE_CONCEPT_OVERRIDE_CHANGED,
        id,
        after.getName(),
        null,
        AuditDetails.of("from", from.name()).with("to", state.name()));
    if (ConceptShips.isConceptShip(after) != wasConceptShip) {
      ShipTypeStatus toStatus = ConceptShips.typeStatus(after);
      auditRecorder.record(
          AuditEventType.CATALOGUE_SHIP_TYPE_CONCEPT_MARK_CHANGED,
          id,
          after.getName(),
          null,
          AuditDetails.of("cause", CAUSE_OVERRIDE)
              .with("from", fromStatus.name())
              .with("to", toStatus.name()));
      statusObservers.forEach(observer -> observer.typeStatusChanged(id, fromStatus, toStatus));
    }
    liveSyncPublisher.publishAfterCommit(
        LiveSyncTopic.global(LiveSyncTopicClass.CATALOGUE),
        List.of(P4kCatalogueChange.CATALOGUE_SECTION));
    return shipTypeMapper.toDto(after);
  }

  /**
   * Loads the ship type a change edits.
   *
   * @param id the ship type
   * @return the managed entity
   */
  @NotNull
  private ShipType requireShipType(@NotNull UUID id) {
    return Entities.require(shipTypeRepository.findById(id), "ShipType not found");
  }
}
