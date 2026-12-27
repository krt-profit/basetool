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

import static de.greluc.krt.profit.basetool.backend.catalogue.api.ConceptOverrideFixtures.withOverride;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import de.greluc.krt.profit.basetool.backend.audit.api.AuditRecorder;
import de.greluc.krt.profit.basetool.backend.audit.api.CatalogueAuditEventType;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ConceptMarkShipCounts;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ConceptOverride;
import de.greluc.krt.profit.basetool.backend.catalogue.api.LoanerGrantOutcome;
import de.greluc.krt.profit.basetool.backend.catalogue.api.LoanerGrantTrigger;
import de.greluc.krt.profit.basetool.backend.catalogue.api.LoanerGrantsObserver;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipType;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipTypeMapper;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipTypeRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipTypeStatus;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipTypeStatusChange;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipTypeStatusObserver;
import de.greluc.krt.profit.basetool.backend.livesync.api.LiveSyncPublisher;
import de.greluc.krt.profit.basetool.backend.livesync.api.LiveSyncTopic;
import de.greluc.krt.profit.basetool.backend.livesync.api.LiveSyncTopicClass;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.cache.concurrent.ConcurrentMapCacheManager;
import org.springframework.orm.ObjectOptimisticLockingFailureException;

/**
 * An override that moves a ship type's concept mark tells every {@link ShipTypeStatusObserver} in
 * its transaction and records the ships they changed, and one that leaves the mark alone tells none
 * (REQ-P4K-081).
 */
@ExtendWith(MockitoExtension.class)
class ShipTypeConceptOverrideServiceTest {

  private static final UUID ID = UUID.fromString("7c0e0000-0000-4000-8000-0000000c0001");

  private static final LiveSyncTopic CATALOGUE_ROOM =
      LiveSyncTopic.global(LiveSyncTopicClass.CATALOGUE);

  @Mock private ShipTypeRepository shipTypeRepository;
  @Mock private ShipTypeMapper shipTypeMapper;
  @Mock private AuditRecorder auditRecorder;
  @Mock private LiveSyncPublisher liveSyncPublisher;
  @Mock private ShipTypeStatusObserver hangarObserver;
  @Mock private ShipTypeStatusObserver missionObserver;
  @Mock private LoanerGrantsObserver loanerObserver;
  @Mock private CatalogueAdminLiveSync adminLiveSync;
  @Mock private LoanerGrantsLock grantsLock;

  private ShipTypeConceptOverrideService service;

  @BeforeEach
  void setUp() {
    service =
        new ShipTypeConceptOverrideService(
            shipTypeRepository,
            grantsLock,
            shipTypeMapper,
            auditRecorder,
            new CatalogueTriggerEffects(
                new ConceptMarkRecorder(List.of(hangarObserver, missionObserver), auditRecorder),
                List.of(loanerObserver),
                grantsLock,
                adminLiveSync,
                new CatalogueLoanersLiveSync(liveSyncPublisher)),
            new CatalogueChange(
                new ConcurrentMapCacheManager(),
                new CatalogueLiveSync(liveSyncPublisher),
                adminLiveSync,
                mock()));
    lenient()
        .when(loanerObserver.loanerGrantsChanged(any(), any(), any()))
        .thenReturn(LoanerGrantOutcome.NONE);
  }

  @Test
  void aMarkTheOverrideSetsTellsEveryStatusObserver_andRecordsTheShipsTheyChanged() {
    stored(ConceptOverride.AUTOMATIC, ConceptOverride.CONCEPT_SHIP);
    when(shipTypeRepository.changeConceptOverrideIfVersionMatches(
            ID, ConceptOverride.CONCEPT_SHIP, 0L))
        .thenReturn(1);
    List<ShipTypeStatusChange> marked =
        changes(ShipTypeStatus.FLIGHT_READY, ShipTypeStatus.CONCEPT_SHIP);
    when(hangarObserver.typeStatusesChanged(marked))
        .thenReturn(Map.of(ID, new ConceptMarkShipCounts(2, 1)));
    when(missionObserver.typeStatusesChanged(marked)).thenReturn(Map.of());
    when(grantsLock.compareWithStart()).thenReturn(new LoanerCatalogueChange(Set.of(ID), true));

    service.change(ID, ConceptOverride.CONCEPT_SHIP, 0L);

    verify(auditRecorder)
        .record(
            eq(CatalogueAuditEventType.CATALOGUE_SHIP_TYPE_CONCEPT_MARK_CHANGED),
            eq(ID),
            eq("Javelin"),
            isNull(),
            argThat(details ->
                details != null
                    && ("cause=OVERRIDE from=FLIGHT_READY to=CONCEPT_SHIP"
                            + " shipsSetToPledge=2 fittedCleared=1")
                        .contentEquals(details)));
  }

  @Test
  void aMarkTheOverrideMovesReconcilesTheLoaners_andTheOverrideEventCarriesTheTotals() {
    stored(ConceptOverride.AUTOMATIC, ConceptOverride.CONCEPT_SHIP);
    when(shipTypeRepository.changeConceptOverrideIfVersionMatches(
            ID, ConceptOverride.CONCEPT_SHIP, 0L))
        .thenReturn(1);
    List<ShipTypeStatusChange> marked =
        changes(ShipTypeStatus.FLIGHT_READY, ShipTypeStatus.CONCEPT_SHIP);
    when(hangarObserver.typeStatusesChanged(marked)).thenReturn(Map.of());
    when(missionObserver.typeStatusesChanged(marked)).thenReturn(Map.of());
    when(grantsLock.compareWithStart()).thenReturn(new LoanerCatalogueChange(Set.of(ID), true));
    when(loanerObserver.loanerGrantsChanged(LoanerGrantTrigger.OVERRIDE, marked, Set.of(ID)))
        .thenReturn(new LoanerGrantOutcome(3, 4, 1, 0));

    service.change(ID, ConceptOverride.CONCEPT_SHIP, 0L);

    verify(auditRecorder)
        .record(
            eq(CatalogueAuditEventType.CATALOGUE_SHIP_TYPE_CONCEPT_OVERRIDE_CHANGED),
            eq(ID),
            eq("Javelin"),
            isNull(),
            argThat(details ->
                details != null
                    && ("from=AUTOMATIC to=CONCEPT_SHIP members=3 loanersAdded=4"
                            + " loanersRemoved=1")
                        .contentEquals(details)));
  }

  @Test
  void aMarkTheOverrideLiftsTellsEveryStatusObserver() {
    stored(ConceptOverride.CONCEPT_SHIP, ConceptOverride.AUTOMATIC);
    when(shipTypeRepository.changeConceptOverrideIfVersionMatches(
            ID, ConceptOverride.AUTOMATIC, 1L))
        .thenReturn(1);
    List<ShipTypeStatusChange> lifted =
        changes(ShipTypeStatus.CONCEPT_SHIP, ShipTypeStatus.FLIGHT_READY);
    when(hangarObserver.typeStatusesChanged(lifted)).thenReturn(Map.of());
    when(missionObserver.typeStatusesChanged(lifted)).thenReturn(Map.of());
    when(grantsLock.compareWithStart()).thenReturn(new LoanerCatalogueChange(Set.of(ID), true));

    service.change(ID, ConceptOverride.AUTOMATIC, 1L);

    verify(hangarObserver).typeStatusesChanged(lifted);
    verify(missionObserver).typeStatusesChanged(lifted);
  }

  @Test
  void aMarkTheOverrideMovesRefreshesTheLoanerColumnOfEveryOpenShipDataPage() {
    stored(ConceptOverride.AUTOMATIC, ConceptOverride.CONCEPT_SHIP);
    when(shipTypeRepository.changeConceptOverrideIfVersionMatches(
            ID, ConceptOverride.CONCEPT_SHIP, 0L))
        .thenReturn(1);
    List<ShipTypeStatusChange> marked =
        changes(ShipTypeStatus.FLIGHT_READY, ShipTypeStatus.CONCEPT_SHIP);
    when(hangarObserver.typeStatusesChanged(marked)).thenReturn(Map.of());
    when(missionObserver.typeStatusesChanged(marked)).thenReturn(Map.of());
    when(grantsLock.compareWithStart()).thenReturn(new LoanerCatalogueChange(Set.of(ID), true));

    service.change(ID, ConceptOverride.CONCEPT_SHIP, 0L);

    verify(liveSyncPublisher).publishAfterCommit(CATALOGUE_ROOM, List.of("loaners"));
    verify(liveSyncPublisher).publishAfterCommit(CATALOGUE_ROOM, List.of("catalogue"));
    verify(adminLiveSync).loanerMatrixChanged();
  }

  @Test
  void anOverrideThatLeavesTheMarkAloneTellsNoObserver() {
    stored(ConceptOverride.AUTOMATIC, ConceptOverride.FLIGHT_READY);
    when(shipTypeRepository.changeConceptOverrideIfVersionMatches(
            ID, ConceptOverride.FLIGHT_READY, 0L))
        .thenReturn(1);

    service.change(ID, ConceptOverride.FLIGHT_READY, 0L);

    verifyNoInteractions(hangarObserver, missionObserver, loanerObserver, adminLiveSync);
    verify(liveSyncPublisher, never()).publishAfterCommit(CATALOGUE_ROOM, List.of("loaners"));
  }

  @Test
  void aStaleCounterTellsNoObserver() {
    when(shipTypeRepository.findById(ID)).thenReturn(Optional.of(type(ConceptOverride.AUTOMATIC)));
    when(shipTypeRepository.changeConceptOverrideIfVersionMatches(
            ID, ConceptOverride.CONCEPT_SHIP, 0L))
        .thenReturn(0);

    assertThatThrownBy(() -> service.change(ID, ConceptOverride.CONCEPT_SHIP, 0L))
        .isInstanceOf(ObjectOptimisticLockingFailureException.class);

    verifyNoInteractions(hangarObserver, missionObserver);
  }

  /**
   * Builds the one change an override of the test's type hands the observers.
   *
   * @param from the status before
   * @param to the status after
   * @return the changes of the trigger
   */
  private static @NotNull List<ShipTypeStatusChange> changes(
      @NotNull ShipTypeStatus from, @NotNull ShipTypeStatus to) {
    return List.of(new ShipTypeStatusChange(ID, from, to));
  }

  /**
   * Answers the two reads of the change: the row before and the row after the override.
   *
   * @param before the stored override before the change
   * @param after the stored override after the change
   */
  private void stored(@NotNull ConceptOverride before, @NotNull ConceptOverride after) {
    when(shipTypeRepository.findById(ID))
        .thenReturn(Optional.of(type(before)))
        .thenReturn(Optional.of(type(after)));
  }

  /**
   * Builds the ship type the game files list, with the given override.
   *
   * @param override the concept-ship override it carries
   * @return the ship type with the test's id and a P4K GUID
   */
  private static @NotNull ShipType type(@NotNull ConceptOverride override) {
    ShipType type = new ShipType();
    type.setId(ID);
    type.setName("Javelin");
    type.setP4kUuid(UUID.fromString("7c0e0000-0000-4000-8000-0000000c0002"));
    return withOverride(type, override);
  }
}
