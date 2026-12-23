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

import static de.greluc.krt.profit.basetool.backend.service.UexFetchResults.fetched;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

import de.greluc.krt.profit.basetool.backend.catalogue.api.Material;
import de.greluc.krt.profit.basetool.backend.catalogue.api.MaterialRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.api.MaterialSourceSystem;
import de.greluc.krt.profit.basetool.backend.catalogue.api.MaterialType;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.MaterialRedirectRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.SyncChunkWriter;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.SyncReportService;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.SyncRunProgress;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.SyncSourceSystem;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.UexClient;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.UexCommodityOccurrenceSync;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.UexCommodityService;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.UexCommodityTwinMerger;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.uex.UexCommodityDto;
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

@ExtendWith(MockitoExtension.class)
class UexCommodityServiceTest {

  @Mock private UexClient uexClient;

  @Mock private MaterialRepository materialRepository;

  @Mock private UexCommodityOccurrenceSync occurrenceSync;

  @Mock private SyncReportService syncReportService;

  @Mock private MaterialRedirectRepository redirects;

  @Mock private UexCommodityTwinMerger twinMerger;

  /** A real chunk writer, so the rows are actually written through its callbacks (BE-PERF-09). */
  @Spy
  private SyncChunkWriter chunkWriter =
      new SyncChunkWriter(new RecordingTransactionManager(), new SyncRunProgress());

  @InjectMocks private UexCommodityService uexCommodityService;

  @Test
  void rejectedCommodityRow_preservesExistingOccurrenceSets() {
    when(uexClient.getCommodities())
        .thenReturn(fetched(List.of(UexCommodityDto.builder().id(1).build())));

    uexCommodityService.fetchAndProcessCommodities();

    verify(occurrenceSync, never()).replaceAll(any());
    verify(chunkWriter, atLeastOnce()).recordSweep(false);
    verify(materialRepository, never()).save(any());
  }

  @Test
  void commoditySync_savesRefinedMaterialWithCorrectType() {
    UexCommodityDto refined = commodity(1, "Titanium", 1, 0);
    when(uexClient.getCommodities()).thenReturn(fetched(List.of(refined)));
    when(materialRepository.findByIdCommodity(1)).thenReturn(Optional.empty());
    when(materialRepository.findByName("Titanium")).thenReturn(Optional.empty());

    uexCommodityService.fetchAndProcessCommodities();

    ArgumentCaptor<Material> cap = ArgumentCaptor.forClass(Material.class);
    verify(materialRepository).save(cap.capture());
    assertEquals(1, cap.getValue().getIdCommodity());
    assertEquals("Titanium", cap.getValue().getName());
    assertEquals(MaterialType.REFINED, cap.getValue().getType());
  }

  @Test
  void commoditySync_savesRefinableMaterialAsRawType() {
    UexCommodityDto raw = commodity(2, "Quantanium", 0, 1);
    when(uexClient.getCommodities()).thenReturn(fetched(List.of(raw)));
    when(materialRepository.findByIdCommodity(2)).thenReturn(Optional.empty());
    when(materialRepository.findByName("Quantanium")).thenReturn(Optional.empty());

    uexCommodityService.fetchAndProcessCommodities();

    ArgumentCaptor<Material> cap = ArgumentCaptor.forClass(Material.class);
    verify(materialRepository).save(cap.capture());
    assertEquals(MaterialType.RAW, cap.getValue().getType());
  }

  @Test
  void commoditySync_savesNonRefinableAsNoRefineType() {
    UexCommodityDto inert = commodity(3, "Stims", 0, 0);
    when(uexClient.getCommodities()).thenReturn(fetched(List.of(inert)));
    when(materialRepository.findByIdCommodity(3)).thenReturn(Optional.empty());
    when(materialRepository.findByName("Stims")).thenReturn(Optional.empty());

    uexCommodityService.fetchAndProcessCommodities();

    ArgumentCaptor<Material> cap = ArgumentCaptor.forClass(Material.class);
    verify(materialRepository).save(cap.capture());
    assertEquals(MaterialType.NO_REFINE, cap.getValue().getType());
  }

  @Test
  void commoditySync_reusesExistingMaterial_whenIdCommodityMatches() {
    UUID existingId = UUID.randomUUID();
    Material existing = new Material();
    existing.setId(existingId);
    existing.setIdCommodity(4);
    existing.setName("Old Name");
    existing.setVersion(7L);

    UexCommodityDto updated = commodity(4, "New Name", 1, 0);
    when(uexClient.getCommodities()).thenReturn(fetched(List.of(updated)));
    when(materialRepository.findByIdCommodity(4)).thenReturn(Optional.of(existing));

    uexCommodityService.fetchAndProcessCommodities();

    ArgumentCaptor<Material> cap = ArgumentCaptor.forClass(Material.class);
    verify(materialRepository).save(cap.capture());
    assertSame(existing, cap.getValue(), "Existing entity must be mutated in place");
    assertEquals(existingId, cap.getValue().getId());
    assertEquals(7L, cap.getValue().getVersion());
    verify(materialRepository, never()).findByName(any());
  }

  @Test
  void commoditySync_keepsTheP4kName_andReportsTheDifferentUexName() {
    UUID runId = UUID.randomUUID();
    UUID p4kGuid = UUID.randomUUID();
    Material p4kKnown = new Material();
    p4kKnown.setIdCommodity(5);
    p4kKnown.setName("Borase");
    p4kKnown.setP4kUuid(p4kGuid);
    p4kKnown.setDensityGramPerCc(1.0);
    when(syncReportService.beginRun()).thenReturn(runId);
    when(uexClient.getCommodities())
        .thenReturn(fetched(List.of(commodity(5, "Borase (Ore)", 0, 1))));
    when(materialRepository.findByIdCommodity(5)).thenReturn(Optional.of(p4kKnown));

    uexCommodityService.fetchAndProcessCommodities();

    assertEquals("Borase", p4kKnown.getName());
    assertEquals(1.0, p4kKnown.getDensityGramPerCc());
    verify(syncReportService)
        .logP4kDisagreement(
            SyncSourceSystem.UEX, runId, "commodity", p4kGuid, "name", "Borase", "Borase (Ore)");
  }

  @Test
  void commoditySync_linksByName_whenIdCommodityIsNewButNameMatches() {
    Material existingByName = new Material();
    existingByName.setName("Diamond");
    existingByName.setIdCommodity(null);

    UexCommodityDto fresh = commodity(5, "Diamond", 0, 0);
    when(uexClient.getCommodities()).thenReturn(fetched(List.of(fresh)));
    when(materialRepository.findByIdCommodity(5)).thenReturn(Optional.empty());
    when(materialRepository.findByName("Diamond")).thenReturn(Optional.of(existingByName));

    uexCommodityService.fetchAndProcessCommodities();

    ArgumentCaptor<Material> cap = ArgumentCaptor.forClass(Material.class);
    verify(materialRepository).save(cap.capture());
    assertSame(existingByName, cap.getValue());
    assertEquals(
        5, cap.getValue().getIdCommodity(), "id_commodity must be backfilled from the UEX payload");
  }

  @Test
  void commoditySync_flipsManualToUexOnly_whenNameMatchAdoptsManualMaterial() {
    Material manual = new Material();
    manual.setName("Raw Ouratite");
    manual.setIdCommodity(null);
    manual.setSourceSystems(MaterialSourceSystem.MANUAL);
    manual.setIsManualRawMaterial(true);

    UexCommodityDto upstream = commodity(42, "Raw Ouratite", 0, 1);
    when(uexClient.getCommodities()).thenReturn(fetched(List.of(upstream)));
    when(materialRepository.findByIdCommodity(42)).thenReturn(Optional.empty());
    when(materialRepository.findByName("Raw Ouratite")).thenReturn(Optional.of(manual));

    uexCommodityService.fetchAndProcessCommodities();

    ArgumentCaptor<Material> cap = ArgumentCaptor.forClass(Material.class);
    verify(materialRepository).save(cap.capture());
    assertSame(manual, cap.getValue());
    assertEquals(42, cap.getValue().getIdCommodity());
    assertEquals(
        MaterialSourceSystem.UEX_ONLY,
        cap.getValue().getSourceSystems(),
        "MANUAL provenance flips to UEX_ONLY once UEX adopts the commodity");
    assertEquals(
        Boolean.TRUE,
        cap.getValue().getIsManualRawMaterial(),
        "Admin-set isManualRawMaterial override must remain untouched");
  }

  @Test
  void commoditySync_leavesUexOnlyProvenanceUntouched_whenAdoptedByNameMatchOnNonManualRow() {
    Material existing = new Material();
    existing.setName("Bexalite");
    existing.setIdCommodity(null);
    existing.setSourceSystems(MaterialSourceSystem.UEX_ONLY);

    UexCommodityDto fresh = commodity(77, "Bexalite", 0, 1);
    when(uexClient.getCommodities()).thenReturn(fetched(List.of(fresh)));
    when(materialRepository.findByIdCommodity(77)).thenReturn(Optional.empty());
    when(materialRepository.findByName("Bexalite")).thenReturn(Optional.of(existing));

    uexCommodityService.fetchAndProcessCommodities();

    ArgumentCaptor<Material> cap = ArgumentCaptor.forClass(Material.class);
    verify(materialRepository).save(cap.capture());
    assertEquals(MaterialSourceSystem.UEX_ONLY, cap.getValue().getSourceSystems());
  }

  @Test
  void commoditySync_promotesWikiOnlyMaterialToBothAndVisible_whenAdoptedByName() {
    Material wikiOnly = new Material();
    wikiOnly.setName("Bluemoon Fungus");
    wikiOnly.setIdCommodity(null);
    wikiOnly.setSourceSystems(MaterialSourceSystem.WIKI_ONLY);
    wikiOnly.setIsVisible(false);

    UexCommodityDto upstream = commodity(314, "Bluemoon Fungus", 0, 1);
    when(uexClient.getCommodities()).thenReturn(fetched(List.of(upstream)));
    when(materialRepository.findByIdCommodity(314)).thenReturn(Optional.empty());
    when(materialRepository.findByName("Bluemoon Fungus")).thenReturn(Optional.of(wikiOnly));

    uexCommodityService.fetchAndProcessCommodities();

    ArgumentCaptor<Material> cap = ArgumentCaptor.forClass(Material.class);
    verify(materialRepository).save(cap.capture());
    assertSame(wikiOnly, cap.getValue());
    assertEquals(
        MaterialSourceSystem.BOTH,
        cap.getValue().getSourceSystems(),
        "UEX adoption of a Wiki-only commodity flips provenance to BOTH");
    assertEquals(
        Boolean.TRUE,
        cap.getValue().getIsVisible(),
        "UEX validates the commodity — it becomes visible in trading flows");
  }

  @Test
  void commoditySync_flipsManualToUexOnly_whenAdoptedByName() {
    Material manual = new Material();
    manual.setName("Admin Special");
    manual.setIdCommodity(null);
    manual.setSourceSystems(MaterialSourceSystem.MANUAL);
    manual.setIsVisible(true);

    UexCommodityDto upstream = commodity(315, "Admin Special", 0, 0);
    when(uexClient.getCommodities()).thenReturn(fetched(List.of(upstream)));
    when(materialRepository.findByIdCommodity(315)).thenReturn(Optional.empty());
    when(materialRepository.findByName("Admin Special")).thenReturn(Optional.of(manual));

    uexCommodityService.fetchAndProcessCommodities();

    ArgumentCaptor<Material> cap = ArgumentCaptor.forClass(Material.class);
    verify(materialRepository).save(cap.capture());
    assertEquals(MaterialSourceSystem.UEX_ONLY, cap.getValue().getSourceSystems());
  }

  @Test
  void commoditySync_skipsDtoWithoutIdOrName() {
    UexCommodityDto noId = commodity(null, "Has Name", 0, 0);
    UexCommodityDto noName = commodity(99, null, 0, 0);
    when(uexClient.getCommodities()).thenReturn(fetched(List.of(noId, noName)));

    uexCommodityService.fetchAndProcessCommodities();

    verify(materialRepository, never()).save(any());
  }

  @Test
  void commoditySync_swallowsExceptionPerRow_andContinuesBatch() {
    UexCommodityDto bad = commodity(10, "Bad", 0, 0);
    UexCommodityDto good = commodity(11, "Good", 0, 0);
    when(uexClient.getCommodities()).thenReturn(fetched(List.of(bad, good)));
    when(materialRepository.findByIdCommodity(10)).thenReturn(Optional.empty());
    when(materialRepository.findByName("Bad")).thenReturn(Optional.empty());
    when(materialRepository.findByIdCommodity(11)).thenReturn(Optional.empty());
    when(materialRepository.findByName("Good")).thenReturn(Optional.empty());

    when(materialRepository.save(any()))
        .thenAnswer(invocation -> {
          Material m = invocation.getArgument(0);
          if ("Bad".equals(m.getName())) {
            throw new RuntimeException("DB hiccup");
          }
          return m;
        });

    assertDoesNotThrow(() -> uexCommodityService.fetchAndProcessCommodities());

    ArgumentCaptor<Material> saved = ArgumentCaptor.forClass(Material.class);
    verify(materialRepository, times(3)).save(saved.capture());
    assertEquals("Good", saved.getAllValues().getLast().getName());
  }

  @Test
  void commoditySync_emptyResponse_writesNothing() {
    when(uexClient.getCommodities()).thenReturn(fetched(List.of()));

    uexCommodityService.fetchAndProcessCommodities();

    verify(materialRepository, never()).save(any());
    verifyNoInteractions(occurrenceSync);
  }

  @Test
  void commoditySync_replacesTheLocationsOfTheFetchedCatalogue() {
    List<UexCommodityDto> catalogue = List.of(commodity(1, "Agricium (Ore)", 0, 1));
    when(uexClient.getCommodities()).thenReturn(fetched(catalogue));
    when(materialRepository.findByIdCommodity(1)).thenReturn(Optional.empty());
    when(materialRepository.findByName("Agricium (Ore)")).thenReturn(Optional.empty());

    uexCommodityService.fetchAndProcessCommodities();

    verify(occurrenceSync).replaceAll(catalogue);
  }

  @Test
  void aCompleteCatalogue_handsItsListingsToTheTwinMergeBeforeTheLocations() {
    List<UexCommodityDto> catalogue = List.of(commodity(30, "Fireworks", 0, 0));
    UUID run = UUID.randomUUID();
    when(syncReportService.beginRun()).thenReturn(run);
    when(uexClient.getCommodities()).thenReturn(fetched(catalogue));
    when(materialRepository.findByIdCommodity(30)).thenReturn(Optional.empty());
    when(materialRepository.findByName("Fireworks")).thenReturn(Optional.empty());

    uexCommodityService.fetchAndProcessCommodities();

    var order = inOrder(twinMerger, occurrenceSync);
    order.verify(twinMerger).mergeTwins(catalogue, run);
    order.verify(occurrenceSync).replaceAll(catalogue);
  }

  @Test
  void aListingAMaterialMergeLeftBehind_writesNothingAndKeepsTheCatalogueComplete() {
    List<UexCommodityDto> catalogue = List.of(commodity(54, "Party Favors", 0, 0));
    UUID run = UUID.randomUUID();
    when(syncReportService.beginRun()).thenReturn(run);
    when(uexClient.getCommodities()).thenReturn(fetched(catalogue));
    when(materialRepository.findByIdCommodity(54)).thenReturn(Optional.empty());
    when(redirects.isMergedUexCommodityId(54)).thenReturn(true);

    uexCommodityService.fetchAndProcessCommodities();

    verify(materialRepository, never()).findByName(any());
    verify(materialRepository, never()).save(any());
    verify(twinMerger).mergeTwins(catalogue, run);
    verify(occurrenceSync).replaceAll(catalogue);
  }

  @Test
  void nonemptyPartialCommodityFeed_doesNotReplaceStoredOccurrences() {
    UexCommodityDto resource = commodity(1, "Titanium", 1, 0);
    when(uexClient.getCommodities()).thenReturn(UexClient.FetchResult.partial(List.of(resource)));
    when(materialRepository.findByIdCommodity(1)).thenReturn(Optional.empty());
    when(materialRepository.findByName("Titanium")).thenReturn(Optional.empty());

    uexCommodityService.fetchAndProcessCommodities();

    verify(materialRepository).save(any());
    verify(occurrenceSync, never()).replaceAll(any());
  }

  private static UexCommodityDto commodity(
      Integer id, String name, Integer isRefined, Integer isRefinable) {
    return new UexCommodityDto(
        id,
        name,
        "C",
        "k",
        1.0,
        1.0,
        1.0,
        1,
        1,
        0,
        0,
        0,
        0,
        isRefinable,
        isRefined,
        0,
        1,
        1,
        0,
        0,
        0,
        0,
        0,
        0,
        0,
        0,
        null,
        null,
        null,
        null,
        null);
  }
}
