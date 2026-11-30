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

package de.greluc.krt.profit.basetool.backend.service;

import static de.greluc.krt.profit.basetool.backend.service.UexRefs.pair;
import static de.greluc.krt.profit.basetool.backend.service.UexRefs.ref;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.*;

import de.greluc.krt.profit.basetool.backend.audit.api.AuditService;
import de.greluc.krt.profit.basetool.backend.audit.api.RefineryAuditEventType;
import de.greluc.krt.profit.basetool.backend.catalogue.api.Material;
import de.greluc.krt.profit.basetool.backend.catalogue.api.MaterialRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.api.RefineryYield;
import de.greluc.krt.profit.basetool.backend.catalogue.api.RefineryYieldRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.api.RefiningMethod;
import de.greluc.krt.profit.basetool.backend.catalogue.api.RefiningMethodRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.api.Terminal;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.SyncChunkWriter;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.SyncRunProgress;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.TerminalRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.UexClient;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.UexRefinerySyncService;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.uex.UexRefineryYieldDto;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.uex.UexRefiningMethodDto;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.Spy;
import org.mockito.junit.jupiter.MockitoExtension;

/**
 * Unit tests for {@link UexRefinerySyncService}:
 *
 * <ul>
 *   <li>an empty UEX response aborts without wiping the local table;
 *   <li>rows missing identifiers are skipped;
 *   <li>existing rows are updated in place, new rows created;
 *   <li>yields referencing an unknown material or terminal are skipped.
 * </ul>
 */
@ExtendWith(MockitoExtension.class)
class UexRefinerySyncServiceTest {

  @Mock private UexClient uexClient;
  @Mock private RefiningMethodRepository refiningMethodRepository;
  @Mock private RefineryYieldRepository refineryYieldRepository;
  @Mock private MaterialRepository materialRepository;
  @Mock private TerminalRepository terminalRepository;

  @Mock private AuditService auditService;

  /** A real chunk writer, so the rows are actually written through its callbacks (BE-PERF-09). */
  @Spy
  private SyncChunkWriter chunkWriter =
      new SyncChunkWriter(new RecordingTransactionManager(), new SyncRunProgress());

  @InjectMocks private UexRefinerySyncService service;

  @Test
  void syncRefiningMethods_emptyResponse_abortsWithoutSaving() {
    when(uexClient.getRefineriesMethods()).thenReturn(List.of());

    service.syncRefiningMethods();

    verify(uexClient).getRefineriesMethods();
    verifyNoInteractions(refiningMethodRepository);
  }

  @Test
  void syncRefiningMethods_createsNewMethod_whenNoneExists() {
    UexRefiningMethodDto cormack =
        new UexRefiningMethodDto(1, "Cormack Method", "CORM", 95, 70, 30);
    when(uexClient.getRefineriesMethods()).thenReturn(List.of(cormack));
    when(refiningMethodRepository.findByName("Cormack Method")).thenReturn(Optional.empty());
    when(refiningMethodRepository.save(any(RefiningMethod.class)))
        .thenAnswer(i -> i.getArgument(0));

    service.syncRefiningMethods();

    ArgumentCaptor<RefiningMethod> cap = ArgumentCaptor.forClass(RefiningMethod.class);
    verify(refiningMethodRepository).save(cap.capture());
    RefiningMethod saved = cap.getValue();
    assertEquals("Cormack Method", saved.getName());
    assertEquals("CORM", saved.getCode());
    assertEquals(95, saved.getRatingYield());
    assertEquals(70, saved.getRatingCost());
    assertEquals(30, saved.getRatingSpeed());
    assertNull(saved.getId(), "new entity must NOT have a pre-set id");
  }

  @Test
  void syncRefiningMethods_updatesExistingMethodInPlace_preservingId() {
    UUID existingId = UUID.randomUUID();
    RefiningMethod existing = new RefiningMethod();
    existing.setId(existingId);
    existing.setName("Cormack Method");
    existing.setCode("OLD");
    existing.setRatingYield(0);
    existing.setVersion(3L);

    UexRefiningMethodDto fresh = new UexRefiningMethodDto(1, "Cormack Method", "CORM", 95, 70, 30);
    when(uexClient.getRefineriesMethods()).thenReturn(List.of(fresh));
    when(refiningMethodRepository.findByName("Cormack Method")).thenReturn(Optional.of(existing));
    when(refiningMethodRepository.save(any(RefiningMethod.class)))
        .thenAnswer(i -> i.getArgument(0));

    service.syncRefiningMethods();

    ArgumentCaptor<RefiningMethod> cap = ArgumentCaptor.forClass(RefiningMethod.class);
    verify(refiningMethodRepository).save(cap.capture());
    assertSame(existing, cap.getValue(), "existing entity must be mutated in place, not replaced");
    assertEquals(existingId, cap.getValue().getId());
    assertEquals(3L, cap.getValue().getVersion(), "JPA owns @Version — service must not touch it");
    assertEquals("CORM", cap.getValue().getCode());
    assertEquals(95, cap.getValue().getRatingYield());
  }

  @Test
  void syncRefiningMethods_skipsRowsWithoutName() {
    UexRefiningMethodDto missingName = new UexRefiningMethodDto(1, null, "X", 1, 1, 1);
    UexRefiningMethodDto blankName = new UexRefiningMethodDto(2, "  ", "Y", 1, 1, 1);
    when(uexClient.getRefineriesMethods()).thenReturn(List.of(missingName, blankName));

    service.syncRefiningMethods();

    verify(refiningMethodRepository, never()).findByName(any());
    verify(refiningMethodRepository, never()).save(any());
  }

  @Test
  void syncRefiningMethods_processesMixedBatch() {
    UexRefiningMethodDto fresh = new UexRefiningMethodDto(1, "Fresh", "F", 1, 1, 1);
    UexRefiningMethodDto existing = new UexRefiningMethodDto(2, "Existing", "E", 2, 2, 2);
    UexRefiningMethodDto skipped = new UexRefiningMethodDto(3, "", null, 0, 0, 0);

    RefiningMethod existingEntity = new RefiningMethod();
    existingEntity.setId(UUID.randomUUID());
    existingEntity.setName("Existing");

    when(uexClient.getRefineriesMethods()).thenReturn(List.of(fresh, existing, skipped));
    when(refiningMethodRepository.findByName("Fresh")).thenReturn(Optional.empty());
    when(refiningMethodRepository.findByName("Existing")).thenReturn(Optional.of(existingEntity));
    when(refiningMethodRepository.save(any(RefiningMethod.class)))
        .thenAnswer(i -> i.getArgument(0));

    service.syncRefiningMethods();

    verify(refiningMethodRepository, times(2)).save(any(RefiningMethod.class));
  }

  @Test
  void syncRefineryYields_emptyResponse_abortsWithoutSaving() {
    when(uexClient.getRefineriesYields()).thenReturn(List.of());

    service.syncRefineryYields();

    verifyNoInteractions(refineryYieldRepository, materialRepository, terminalRepository);
  }

  @Test
  void syncRefineryYields_createsNewYield_whenMaterialAndTerminalKnown() {
    UUID materialId = UUID.randomUUID();
    UUID terminalId = UUID.randomUUID();
    Material material = new Material();
    material.setId(materialId);
    material.setIdCommodity(1);
    Terminal terminal = new Terminal();
    terminal.setId(terminalId);
    terminal.setIdTerminal(42);

    UexRefineryYieldDto payload = new UexRefineryYieldDto(100, 1, 42, 5, null, null);

    when(uexClient.getRefineriesYields()).thenReturn(List.of(payload));
    when(materialRepository.findUexCommodityRefs()).thenReturn(List.of(ref(1, material.getId())));
    lenient().when(materialRepository.getReferenceById(material.getId())).thenReturn(material);
    when(terminalRepository.findUexTerminalRefs()).thenReturn(List.of(ref(42, terminal.getId())));
    lenient().when(terminalRepository.getReferenceById(terminal.getId())).thenReturn(terminal);
    when(refineryYieldRepository.findYieldKeyRefs()).thenReturn(List.of());
    when(refineryYieldRepository.save(any(RefineryYield.class))).thenAnswer(i -> i.getArgument(0));

    service.syncRefineryYields();

    ArgumentCaptor<RefineryYield> cap = ArgumentCaptor.forClass(RefineryYield.class);
    verify(refineryYieldRepository).save(cap.capture());
    RefineryYield saved = cap.getValue();
    assertSame(material, saved.getMaterial());
    assertSame(terminal, saved.getTerminal());
    assertEquals(5, saved.getYieldBonus());
    assertNull(saved.getYieldBonusWeek());
    assertNull(saved.getYieldBonusMonth());
  }

  @Test
  void syncRefineryYields_updatesExistingYieldInPlace_preservingId() {
    UUID materialId = UUID.randomUUID();
    UUID terminalId = UUID.randomUUID();
    Material material = new Material();
    material.setId(materialId);
    material.setIdCommodity(1);
    Terminal terminal = new Terminal();
    terminal.setId(terminalId);
    terminal.setIdTerminal(42);

    UUID existingYieldId = UUID.randomUUID();
    RefineryYield existing = new RefineryYield();
    existing.setId(existingYieldId);
    existing.setMaterial(material);
    existing.setTerminal(terminal);
    existing.setYieldBonus(0);
    existing.setVersion(2L);

    UexRefineryYieldDto fresh = new UexRefineryYieldDto(100, 1, 42, 7, 6, -2);

    when(uexClient.getRefineriesYields()).thenReturn(List.of(fresh));
    when(materialRepository.findUexCommodityRefs()).thenReturn(List.of(ref(1, material.getId())));
    lenient().when(materialRepository.getReferenceById(material.getId())).thenReturn(material);
    when(terminalRepository.findUexTerminalRefs()).thenReturn(List.of(ref(42, terminal.getId())));
    lenient().when(terminalRepository.getReferenceById(terminal.getId())).thenReturn(terminal);
    when(refineryYieldRepository.findYieldKeyRefs())
        .thenReturn(List.of(pair(materialId, terminalId, existing.getId())));
    when(refineryYieldRepository.findAllById(List.of(existing.getId())))
        .thenReturn(List.of(existing));
    when(refineryYieldRepository.save(any(RefineryYield.class))).thenAnswer(i -> i.getArgument(0));

    service.syncRefineryYields();

    ArgumentCaptor<RefineryYield> cap = ArgumentCaptor.forClass(RefineryYield.class);
    verify(refineryYieldRepository).save(cap.capture());
    assertSame(existing, cap.getValue());
    assertEquals(existingYieldId, cap.getValue().getId());
    assertEquals(2L, cap.getValue().getVersion());
    assertEquals(7, cap.getValue().getYieldBonus());
    assertEquals(6, cap.getValue().getYieldBonusWeek());
    assertEquals(-2, cap.getValue().getYieldBonusMonth());
  }

  @Test
  void syncRefineryYields_skipsRowWithMissingIdentifiers() {
    UexRefineryYieldDto noCommodity = new UexRefineryYieldDto(1, null, 42, 5, null, null);
    UexRefineryYieldDto noTerminal = new UexRefineryYieldDto(2, 1, null, 5, null, null);
    UexRefineryYieldDto noValue = new UexRefineryYieldDto(3, 1, 42, null, null, null);

    when(uexClient.getRefineriesYields()).thenReturn(List.of(noCommodity, noTerminal, noValue));

    service.syncRefineryYields();

    verify(materialRepository, never()).findByIdCommodity(any());
    verify(terminalRepository, never()).findByIdTerminal(any());
    verify(refineryYieldRepository, never()).save(any());
  }

  @Test
  void syncRefineryYields_skipsRow_whenMaterialUnknown() {
    UexRefineryYieldDto orphan = new UexRefineryYieldDto(1, 999, 42, 5, null, null);
    when(uexClient.getRefineriesYields()).thenReturn(List.of(orphan));
    when(materialRepository.findUexCommodityRefs()).thenReturn(List.of());
    when(terminalRepository.findUexTerminalRefs()).thenReturn(List.of());
    when(refineryYieldRepository.findYieldKeyRefs()).thenReturn(List.of());

    service.syncRefineryYields();

    verify(refineryYieldRepository, never()).save(any());
  }

  @Test
  void syncRefineryYields_skipsRow_whenTerminalUnknown() {
    Material material = new Material();
    material.setId(UUID.randomUUID());
    material.setIdCommodity(1);

    UexRefineryYieldDto orphan = new UexRefineryYieldDto(1, 1, 9999, 5, null, null);
    when(uexClient.getRefineriesYields()).thenReturn(List.of(orphan));
    when(materialRepository.findUexCommodityRefs()).thenReturn(List.of(ref(1, material.getId())));
    lenient().when(materialRepository.getReferenceById(material.getId())).thenReturn(material);
    when(terminalRepository.findUexTerminalRefs()).thenReturn(List.of());
    when(refineryYieldRepository.findYieldKeyRefs()).thenReturn(List.of());

    service.syncRefineryYields();

    verify(refineryYieldRepository, never()).save(any());
  }

  @Test
  void syncRefineryYields_processesMixedBatch() {
    UUID materialId = UUID.randomUUID();
    UUID terminalId = UUID.randomUUID();
    Material material = new Material();
    material.setId(materialId);
    material.setIdCommodity(1);
    Terminal terminal = new Terminal();
    terminal.setId(terminalId);
    terminal.setIdTerminal(42);

    UexRefineryYieldDto good = new UexRefineryYieldDto(1, 1, 42, 5, null, null);
    UexRefineryYieldDto orphan = new UexRefineryYieldDto(2, 1, 999, 5, null, null);
    UexRefineryYieldDto skipped = new UexRefineryYieldDto(3, 1, 42, null, null, null);

    when(uexClient.getRefineriesYields()).thenReturn(List.of(good, orphan, skipped));
    when(materialRepository.findUexCommodityRefs()).thenReturn(List.of(ref(1, material.getId())));
    lenient().when(materialRepository.getReferenceById(material.getId())).thenReturn(material);
    when(terminalRepository.findUexTerminalRefs()).thenReturn(List.of(ref(42, terminal.getId())));
    lenient().when(terminalRepository.getReferenceById(terminal.getId())).thenReturn(terminal);
    when(refineryYieldRepository.findYieldKeyRefs()).thenReturn(List.of());
    when(refineryYieldRepository.save(any(RefineryYield.class))).thenAnswer(i -> i.getArgument(0));

    service.syncRefineryYields();

    verify(refineryYieldRepository, times(1)).save(any());
  }

  @Test
  void syncRefiningMethods_recordsAuditSummary() {
    UexRefiningMethodDto fresh = new UexRefiningMethodDto(1, "Fresh", "F", 1, 1, 1);
    UexRefiningMethodDto existing = new UexRefiningMethodDto(2, "Existing", "E", 2, 2, 2);
    UexRefiningMethodDto skipped = new UexRefiningMethodDto(3, "", null, 0, 0, 0);

    RefiningMethod existingEntity = new RefiningMethod();
    existingEntity.setId(UUID.randomUUID());
    existingEntity.setName("Existing");

    when(uexClient.getRefineriesMethods()).thenReturn(List.of(fresh, existing, skipped));
    when(refiningMethodRepository.findByName("Fresh")).thenReturn(Optional.empty());
    when(refiningMethodRepository.findByName("Existing")).thenReturn(Optional.of(existingEntity));
    when(refiningMethodRepository.save(any(RefiningMethod.class)))
        .thenAnswer(i -> i.getArgument(0));

    service.syncRefiningMethods();

    verify(auditService)
        .record(
            eq(RefineryAuditEventType.REFINERY_METHODS_SYNCED),
            isNull(),
            isNull(),
            isNull(),
            argThat(details -> "source=UEX added=1 updated=1".equals(details.toString())));
    verifyNoMoreInteractions(auditService);
  }

  @Test
  void syncRefineryYields_recordsAuditSummary() {
    UUID materialId = UUID.randomUUID();
    UUID terminalId = UUID.randomUUID();
    Material material = new Material();
    material.setId(materialId);
    material.setIdCommodity(1);
    Terminal terminal = new Terminal();
    terminal.setId(terminalId);
    terminal.setIdTerminal(42);

    UexRefineryYieldDto payload = new UexRefineryYieldDto(100, 1, 42, 5, null, null);

    when(uexClient.getRefineriesYields()).thenReturn(List.of(payload));
    when(materialRepository.findUexCommodityRefs()).thenReturn(List.of(ref(1, material.getId())));
    lenient().when(materialRepository.getReferenceById(material.getId())).thenReturn(material);
    when(terminalRepository.findUexTerminalRefs()).thenReturn(List.of(ref(42, terminal.getId())));
    lenient().when(terminalRepository.getReferenceById(terminal.getId())).thenReturn(terminal);
    when(refineryYieldRepository.findYieldKeyRefs()).thenReturn(List.of());
    when(refineryYieldRepository.save(any(RefineryYield.class))).thenAnswer(i -> i.getArgument(0));

    service.syncRefineryYields();

    verify(auditService)
        .record(
            eq(RefineryAuditEventType.REFINERY_YIELDS_SYNCED),
            isNull(),
            isNull(),
            isNull(),
            argThat(details -> "source=UEX processed=1".equals(details.toString())));
    verifyNoMoreInteractions(auditService);
  }

  @Test
  void syncRefiningMethods_emptyResponse_recordsNoAudit() {
    when(uexClient.getRefineriesMethods()).thenReturn(List.of());

    service.syncRefiningMethods();

    verifyNoInteractions(auditService);
  }

  @Test
  void syncRefineryYields_emptyResponse_recordsNoAudit() {
    when(uexClient.getRefineriesYields()).thenReturn(List.of());

    service.syncRefineryYields();

    verifyNoInteractions(auditService);
  }
}
