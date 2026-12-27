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

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

import de.greluc.krt.profit.basetool.backend.audit.api.AuditRecorder;
import de.greluc.krt.profit.basetool.backend.catalogue.api.Manufacturer;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ManufacturerMapper;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipType;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipTypeMapper;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipTypeRepository;
import de.greluc.krt.profit.basetool.backend.livesync.api.LiveSyncFanout;
import de.greluc.krt.profit.basetool.backend.livesync.api.LiveSyncPublisher;
import de.greluc.krt.profit.basetool.backend.livesync.api.LiveSyncTopic;
import de.greluc.krt.profit.basetool.backend.livesync.api.LiveSyncTopicClass;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.cache.concurrent.ConcurrentMapCacheManager;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/**
 * A ship-type or manufacturer visibility change announces the global catalogue room after its
 * commit, so every frontend instance evicts its ship-type and manufacturer caches and the open
 * catalogue pages re-pull; a rolled-back change announces nothing (REQ-FE-010, REQ-DATA-007).
 */
@ExtendWith(MockitoExtension.class)
class CatalogueVisibilityLiveSyncTest {

  private static final LiveSyncTopic CATALOGUE = LiveSyncTopic.global(LiveSyncTopicClass.CATALOGUE);

  private static final UUID ID = UUID.randomUUID();

  @Mock private LiveSyncFanout fanout;
  @Mock private ShipTypeRepository shipTypeRepository;
  @Mock private ShipTypeMapper shipTypeMapper;
  @Mock private ManufacturerRepository manufacturerRepository;
  @Mock private ManufacturerMapper manufacturerMapper;
  @Mock private AuditRecorder auditRecorder;

  private ShipTypeService shipTypeService;
  private ManufacturerService manufacturerService;

  @BeforeEach
  void setUp() {
    CatalogueChange catalogueChange =
        new CatalogueChange(
            new ConcurrentMapCacheManager(),
            new CatalogueLiveSync(new LiveSyncPublisher(fanout, new SimpleMeterRegistry())),
            mock(),
            mock());
    shipTypeService =
        new ShipTypeService(shipTypeRepository, shipTypeMapper, auditRecorder, catalogueChange);
    manufacturerService =
        new ManufacturerService(
            manufacturerRepository, manufacturerMapper, auditRecorder, catalogueChange);
    TransactionSynchronizationManager.initSynchronization();
  }

  @AfterEach
  void clearTransaction() {
    TransactionSynchronizationManager.clear();
  }

  @Test
  void aShipTypeVisibilityChange_announcesTheCatalogueRoomAfterTheCommit() {
    givenAShipType();

    shipTypeService.updateShipTypeVisibility(ID, true);

    verify(fanout, never()).publish(any(), anyList());
    complete(TransactionSynchronization.STATUS_COMMITTED);
    verify(fanout).publish(CATALOGUE, List.of("catalogue"));
    verifyNoMoreInteractions(fanout);
  }

  @Test
  void aRolledBackShipTypeVisibilityChange_announcesNothing() {
    givenAShipType();

    shipTypeService.updateShipTypeVisibility(ID, false);
    complete(TransactionSynchronization.STATUS_ROLLED_BACK);

    verify(fanout, never()).publish(any(), anyList());
  }

  @Test
  void aManufacturerVisibilityChange_announcesTheCatalogueRoomAfterTheCommit() {
    givenAManufacturer();

    manufacturerService.updateManufacturerVisibility(ID, true);

    verify(fanout, never()).publish(any(), anyList());
    complete(TransactionSynchronization.STATUS_COMMITTED);
    verify(fanout).publish(CATALOGUE, List.of("catalogue"));
    verifyNoMoreInteractions(fanout);
  }

  @Test
  void aRolledBackManufacturerVisibilityChange_announcesNothing() {
    givenAManufacturer();

    manufacturerService.updateManufacturerVisibility(ID, false);
    complete(TransactionSynchronization.STATUS_ROLLED_BACK);

    verify(fanout, never()).publish(any(), anyList());
  }

  /** Stores one ship type under {@link #ID} that a save hands back unchanged. */
  private void givenAShipType() {
    ShipType shipType = new ShipType();
    shipType.setId(ID);
    shipType.setName("Cutlass Black");
    when(shipTypeRepository.findById(ID)).thenReturn(Optional.of(shipType));
    when(shipTypeRepository.save(shipType)).thenReturn(shipType);
  }

  /** Stores one manufacturer under {@link #ID} that a save hands back unchanged. */
  private void givenAManufacturer() {
    Manufacturer manufacturer = new Manufacturer();
    manufacturer.setId(ID);
    manufacturer.setName("Drake Interplanetary");
    when(manufacturerRepository.findById(ID)).thenReturn(Optional.of(manufacturer));
    when(manufacturerRepository.save(manufacturer)).thenReturn(manufacturer);
  }

  /**
   * Runs the registered synchronizations as a transaction manager would at the end.
   *
   * @param status the completion status
   */
  private static void complete(int status) {
    List<TransactionSynchronization> synchronizations =
        TransactionSynchronizationManager.getSynchronizations();
    if (status == TransactionSynchronization.STATUS_COMMITTED) {
      synchronizations.forEach(TransactionSynchronization::afterCommit);
    }
    synchronizations.forEach(s -> s.afterCompletion(status));
  }
}
