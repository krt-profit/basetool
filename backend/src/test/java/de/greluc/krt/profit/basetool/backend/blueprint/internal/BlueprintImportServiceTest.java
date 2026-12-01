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

package de.greluc.krt.profit.basetool.backend.blueprint.internal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.ArgumentMatchers.anyDouble;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import de.greluc.krt.profit.basetool.backend.audit.api.AuditService;
import de.greluc.krt.profit.basetool.backend.audit.api.BlueprintAuditEventType;
import de.greluc.krt.profit.basetool.backend.blueprint.api.BlueprintImportEntryDto;
import de.greluc.krt.profit.basetool.backend.blueprint.api.BlueprintImportPreviewDto;
import de.greluc.krt.profit.basetool.backend.blueprint.api.BlueprintImportStatus;
import de.greluc.krt.profit.basetool.backend.blueprint.api.BlueprintImportSuggestionDto;
import de.greluc.krt.profit.basetool.backend.blueprint.api.BlueprintMetricNames;
import de.greluc.krt.profit.basetool.backend.blueprint.api.PersonalBlueprint;
import de.greluc.krt.profit.basetool.backend.blueprint.api.PersonalBlueprintRepository;
import de.greluc.krt.profit.basetool.backend.blueprint.api.ProductKeys;
import de.greluc.krt.profit.basetool.backend.blueprint.api.ResolvedProduct;
import de.greluc.krt.profit.basetool.backend.catalogue.api.BlueprintNameNormalizer;
import de.greluc.krt.profit.basetool.backend.catalogue.api.GameItemRepository;
import de.greluc.krt.profit.basetool.backend.kernel.BadRequestException;
import de.greluc.krt.profit.basetool.backend.kernel.FuzzyNameMatcher;
import de.greluc.krt.profit.basetool.testsupport.logging.LogLines;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.slf4j.LoggerFactory;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.web.multipart.MultipartFile;
import tools.jackson.databind.json.JsonMapper;

/** Unit tests for {@link BlueprintImportService}. */
@ExtendWith(MockitoExtension.class)
class BlueprintImportServiceTest {

  private static final UUID SUB = UUID.fromString("0e000001-0000-4000-8000-000000000001");
  private static final BlueprintExternalAliasSource SCMDB = BlueprintExternalAliasSource.SCMDB;
  private static final String LIGHT_GUID = "de20695c-eb2f-4b68-be6f-9806cbd205a7";
  private static final String HEAVY_GUID = "bef9cd69-24f0-434a-ba7a-2bf751228093";
  private static final String LOG_MARKER = "SECRETMARKER06";

  @Mock private BlueprintProductService blueprintProductService;
  @Mock private BlueprintExternalAliasRepository aliasRepository;
  @Mock private PersonalBlueprintRepository personalBlueprintRepository;
  @Mock private GameItemRepository gameItemRepository;
  @Mock private AuditService auditService;

  private FuzzyNameMatcher fuzzyMatcher;
  private SimpleMeterRegistry meterRegistry;
  private BlueprintImportService service;

  @BeforeEach
  void setUp() {
    fuzzyMatcher = spy(new FuzzyNameMatcher());
    meterRegistry = new SimpleMeterRegistry();
    service =
        new BlueprintImportService(
            JsonMapper.builder().build(),
            blueprintProductService,
            new ProductKeys(new BlueprintNameNormalizer()),
            fuzzyMatcher,
            aliasRepository,
            personalBlueprintRepository,
            gameItemRepository,
            auditService,
            meterRegistry,
            mock(BlueprintAliasReviews.class));
    org.mockito.Mockito.lenient()
        .when(
            aliasRepository.propose(
                anyString(),
                anyString(),
                eq(SUB.toString()),
                eq(SUB),
                anyString(),
                anyString(),
                any()))
        .thenReturn(1);
    service.registerCounters();
  }

  private static ResolvedProduct product(String key, String name) {
    return new ResolvedProduct(key, name, null);
  }

  private static Map<String, List<ResolvedProduct>> byName(List<ResolvedProduct> products) {
    Map<String, List<ResolvedProduct>> index = new LinkedHashMap<>();
    for (ResolvedProduct p : products) {
      index
          .computeIfAbsent(
              new BlueprintNameNormalizer().normalize(p.productName()), _ -> new ArrayList<>())
          .add(p);
    }
    return index;
  }

  private static MultipartFile upload(String json) {
    return new MockMultipartFile("file", "scmdb.json", "application/json", json.getBytes());
  }

  @Test
  void previewImport_fileExceedingSizeCap_rejectedBeforeParsing() {
    MultipartFile file = mock(MultipartFile.class);
    when(file.getSize()).thenReturn(9L * 1024 * 1024);

    assertThrows(BadRequestException.class, () -> service.previewImport(SUB, file));
  }

  @Test
  void preview_exactNameMatches() {
    when(blueprintProductService.productsByNameKey())
        .thenReturn(byName(List.of(product("arclight pistol", "Arclight Pistol"))));

    BlueprintImportPreviewDto preview =
        service.previewImport(
            SUB, upload("{\"blueprints\":[{\"productName\":\"Arclight Pistol\"}]}"));

    assertEquals(1, preview.total());
    assertEquals(1, preview.matched());
    BlueprintImportEntryDto entry = preview.entries().get(0);
    assertEquals(BlueprintImportStatus.MATCHED, entry.status());
    assertEquals("arclight pistol", entry.productKey());
  }

  @Test
  void preview_aliasMatches_whenNoExactButAliasExists() {
    when(blueprintProductService.productsByNameKey())
        .thenReturn(byName(List.of(product("arclight pistol", "Arclight Pistol"))));
    BlueprintExternalAlias alias = new BlueprintExternalAlias();
    alias.setSourceSystem(SCMDB);
    alias.setExternalName("Arc-Light Pistol");
    alias.setProductKey("arclight pistol");
    alias.setProductName("Arclight Pistol");
    when(aliasRepository.findVisible(SCMDB, "Arc-Light Pistol", SUB.toString()))
        .thenReturn(Optional.of(alias));

    BlueprintImportPreviewDto preview =
        service.previewImport(
            SUB, upload("{\"blueprints\":[{\"productName\":\"Arc-Light Pistol\"}]}"));

    assertEquals(1, preview.matchedByAlias());
    BlueprintImportEntryDto entry = preview.entries().get(0);
    assertEquals(BlueprintImportStatus.MATCHED_BY_ALIAS, entry.status());
    assertEquals("arclight pistol", entry.productKey());
  }

  @Test
  void preview_aliasFallsBackToSnapshotWhenProductGoneFromMaster() {
    when(blueprintProductService.productsByNameKey())
        .thenReturn(byName(List.of(product("arclight pistol", "Arclight Pistol"))));
    BlueprintExternalAlias alias = new BlueprintExternalAlias();
    alias.setSourceSystem(SCMDB);
    alias.setExternalName("Gone Product");
    alias.setProductKey("gone-key");
    alias.setProductName("Gone Product");
    when(aliasRepository.findVisible(SCMDB, "Gone Product", SUB.toString()))
        .thenReturn(Optional.of(alias));

    BlueprintImportPreviewDto preview =
        service.previewImport(SUB, upload("{\"blueprints\":[{\"productName\":\"Gone Product\"}]}"));

    assertEquals(1, preview.total());
    assertEquals(1, preview.matchedByAlias());
    BlueprintImportEntryDto entry = preview.entries().get(0);
    assertEquals(BlueprintImportStatus.MATCHED_BY_ALIAS, entry.status());
    assertEquals("gone-key", entry.productKey());
    assertEquals("Gone Product", entry.productName());
    assertNull(entry.outputItemId());
  }

  @Test
  void preview_matchesAPackTaggedNameByItsUntaggedName() {
    when(blueprintProductService.productsByNameKey())
        .thenReturn(byName(List.of(product("cirrus", "Cirrus"), product("citadel", "Citadel"))));

    BlueprintImportPreviewDto preview =
        service.previewImport(
            SUB,
            upload(
                "{\"blueprints\":[{\"productName\":\"Sth/2/C Cirrus\"},"
                    + "{\"productName\":\"Citadel (S2 B Industrial)\"}]}"));

    assertEquals(2, preview.matched());
    assertEquals(
        List.of("cirrus", "citadel"),
        preview.entries().stream().map(BlueprintImportEntryDto::productKey).sorted().toList());
    assertEquals(
        List.of("Citadel (S2 B Industrial)", "Sth/2/C Cirrus"),
        preview.entries().stream().map(BlueprintImportEntryDto::externalName).sorted().toList());
  }

  @Test
  void preview_matchesAPackTaggedNameThroughTheAliasOfItsUntaggedName() {
    when(blueprintProductService.productsByNameKey())
        .thenReturn(byName(List.of(product("arclight pistol", "Arclight Pistol"))));
    BlueprintExternalAlias alias = new BlueprintExternalAlias();
    alias.setSourceSystem(SCMDB);
    alias.setExternalName("Arc-Light Pistol");
    alias.setProductKey("arclight pistol");
    alias.setProductName("Arclight Pistol");
    when(aliasRepository.findVisible(SCMDB, "Arc-Light Pistol", SUB.toString()))
        .thenReturn(Optional.of(alias));
    when(aliasRepository.findVisible(SCMDB, "Mil/1/A Arc-Light Pistol", SUB.toString()))
        .thenReturn(Optional.empty());

    BlueprintImportPreviewDto preview =
        service.previewImport(
            SUB, upload("{\"blueprints\":[{\"productName\":\"Mil/1/A Arc-Light Pistol\"}]}"));

    assertEquals(BlueprintImportStatus.MATCHED_BY_ALIAS, preview.entries().get(0).status());
    assertEquals("arclight pistol", preview.entries().get(0).productKey());
  }

  @Test
  void preview_aTaggedNameWithoutAnUntaggedMatchIsSuggestedFromTheUntaggedName() {
    when(blueprintProductService.productsByNameKey())
        .thenReturn(byName(List.of(product("calico legs tactical", "Calico Legs Tactical"))));

    BlueprintImportPreviewDto preview =
        service.previewImport(
            SUB, upload("{\"blueprints\":[{\"productName\":\"Mil/1/A Calico Legs Tacticl\"}]}"));

    BlueprintImportEntryDto entry = preview.entries().get(0);
    assertEquals(BlueprintImportStatus.SUGGESTED, entry.status());
    assertEquals("calico legs tactical", entry.suggestions().get(0).productKey());
  }

  @Test
  void preview_fuzzySuggestsForCloseTypo() {
    when(blueprintProductService.productsByNameKey())
        .thenReturn(byName(List.of(product("calico legs tactical", "Calico Legs Tactical"))));

    BlueprintImportPreviewDto preview =
        service.previewImport(
            SUB, upload("{\"blueprints\":[{\"productName\":\"Calico Legs Tacticl\"}]}"));

    assertEquals(1, preview.suggested());
    BlueprintImportEntryDto entry = preview.entries().get(0);
    assertEquals(BlueprintImportStatus.SUGGESTED, entry.status());
    assertNull(entry.productKey());
    assertEquals("calico legs tactical", entry.suggestions().get(0).productKey());
  }

  @Test
  void preview_unmatchedWhenNothingClose() {
    when(blueprintProductService.productsByNameKey())
        .thenReturn(byName(List.of(product("arclight pistol", "Arclight Pistol"))));

    BlueprintImportPreviewDto preview =
        service.previewImport(
            SUB, upload("{\"blueprints\":[{\"productName\":\"Quantum Drive XL\"}]}"));

    assertEquals(1, preview.unmatched());
    assertEquals(BlueprintImportStatus.UNMATCHED, preview.entries().get(0).status());
  }

  @Test
  void preview_alreadyOwnedOverridesMatched() {
    when(blueprintProductService.productsByNameKey())
        .thenReturn(byName(List.of(product("arclight pistol", "Arclight Pistol"))));
    PersonalBlueprint owned =
        PersonalBlueprint.builder().ownerUserId(SUB).productKey("arclight pistol").build();
    when(personalBlueprintRepository.findAllByOwnerUserIdAndProductKeyIn(eq(SUB), any()))
        .thenReturn(List.of(owned));

    BlueprintImportPreviewDto preview =
        service.previewImport(
            SUB, upload("{\"blueprints\":[{\"productName\":\"Arclight Pistol\"}]}"));

    assertEquals(0, preview.matched());
    assertEquals(1, preview.alreadyOwned());
    assertEquals(BlueprintImportStatus.ALREADY_OWNED, preview.entries().get(0).status());
  }

  @Test
  void preview_dedupesByNameAndKeepsEarliestTimestamp() {
    when(blueprintProductService.productsByNameKey())
        .thenReturn(byName(List.of(product("arclight pistol", "Arclight Pistol"))));

    String json =
        "{\"blueprints\":["
            + "{\"productName\":\"Arclight Pistol\",\"ts\":1774534484.0},"
            + "{\"productName\":\"Arclight Pistol\",\"ts\":1700000000.0}]}";
    BlueprintImportPreviewDto preview = service.previewImport(SUB, upload(json));

    assertEquals(1, preview.total());
    assertEquals(
        Instant.ofEpochMilli(1700000000000L), preview.entries().get(0).suggestedAcquiredAt());
  }

  @Test
  void preview_acceptsBareArrayForm() {
    when(blueprintProductService.productsByNameKey())
        .thenReturn(byName(List.of(product("arclight pistol", "Arclight Pistol"))));

    BlueprintImportPreviewDto preview =
        service.previewImport(SUB, upload("[{\"productName\":\"Arclight Pistol\"}]"));

    assertEquals(1, preview.matched());
  }

  @Test
  void preview_acceptsFullScmdbWatcherDocumentShape() {
    when(blueprintProductService.productsByNameKey())
        .thenReturn(byName(List.of(product("calico legs tactical", "Calico Legs Tactical"))));

    String json =
        "{\"exportSchemaVersion\":1,\"watcherVersion\":\"0.1.7\",\"channel\":\"LIVE\","
            + "\"exportedAt\":\"2026-03-26T17:00:00+00:00\",\"sourceLogs\":[\"Game Build(1).log\"],"
            + "\"missions\":[],"
            + "\"blueprints\":[{\"productName\":\"Calico Legs Tactical\",\"ts\":1774534484.296,"
            + "\"missionGuid\":\"g\",\"missionDebugName\":\"d\","
            + "\"missionContractDefinitionId\":\"c\",\"missionTrigger\":\"complete\"}]}";
    BlueprintImportPreviewDto preview = service.previewImport(SUB, upload(json));

    assertEquals(1, preview.total());
    assertEquals(1, preview.matched());
    BlueprintImportEntryDto entry = preview.entries().get(0);
    assertEquals("calico legs tactical", entry.productKey());
    assertEquals(Instant.parse("2026-03-26T14:14:44.296Z"), entry.suggestedAcquiredAt());
  }

  @Test
  void preview_acceptsBpExtractorReceivedAtFormat() {
    when(blueprintProductService.productsByNameKey())
        .thenReturn(byName(List.of(product("arclight pistol", "Arclight Pistol"))));

    String json =
        "{\"schemaVersion\":1,\"tool\":\"Basetool Blueprint Extractor\","
            + "\"players\":[{\"handle\":\"greluc\",\"blueprintCount\":1}],"
            + "\"blueprints\":[{\"productName\":\"Arclight Pistol\",\"category\":\"Weapon\","
            + "\"receivedAt\":\"2026-03-26T16:49:31.050Z\",\"player\":\"greluc\"}]}";
    BlueprintImportPreviewDto preview = service.previewImport(SUB, upload(json));

    assertEquals(1, preview.total());
    assertEquals(1, preview.matched());
    BlueprintImportEntryDto entry = preview.entries().get(0);
    assertEquals(BlueprintImportStatus.MATCHED, entry.status());
    assertEquals("arclight pistol", entry.productKey());
    assertEquals(Instant.parse("2026-03-26T16:49:31.050Z"), entry.suggestedAcquiredAt());
  }

  @Test
  void preview_acceptsBpExtractorWithAdditionalSourceFolders() {
    when(blueprintProductService.productsByNameKey())
        .thenReturn(byName(List.of(product("arclight pistol", "Arclight Pistol"))));

    String json =
        "{\"schemaVersion\":1,\"tool\":\"Basetool Blueprint Extractor\","
            + "\"sourceFolder\":\"C:\\\\Games\\\\StarCitizen\\\\LIVE\","
            + "\"additionalSourceFolders\":[\"C:\\\\Games\\\\StarCitizen\\\\HOTFIX\"],"
            + "\"blueprints\":[{\"productName\":\"Arclight Pistol\","
            + "\"receivedAt\":\"2026-03-26T16:49:31.050Z\"}]}";
    BlueprintImportPreviewDto preview = service.previewImport(SUB, upload(json));

    assertEquals(1, preview.total());
    assertEquals(1, preview.matched());
    BlueprintImportEntryDto entry = preview.entries().get(0);
    assertEquals(BlueprintImportStatus.MATCHED, entry.status());
    assertEquals("arclight pistol", entry.productKey());
    assertEquals(Instant.parse("2026-03-26T16:49:31.050Z"), entry.suggestedAcquiredAt());
  }

  @Test
  void preview_acceptsBpExtractorWithNullAdditionalSourceFolders() {
    when(blueprintProductService.productsByNameKey())
        .thenReturn(byName(List.of(product("arclight pistol", "Arclight Pistol"))));

    String json =
        "{\"schemaVersion\":1,\"tool\":\"Basetool Blueprint Extractor\","
            + "\"sourceFolder\":\"C:\\\\Games\\\\StarCitizen\\\\LIVE\","
            + "\"additionalSourceFolders\":null,"
            + "\"blueprints\":[{\"productName\":\"Arclight Pistol\","
            + "\"receivedAt\":\"2026-03-26T16:49:31.050Z\"}]}";
    BlueprintImportPreviewDto preview = service.previewImport(SUB, upload(json));

    assertEquals(1, preview.total());
    assertEquals(1, preview.matched());
    assertEquals("arclight pistol", preview.entries().get(0).productKey());
  }

  @Test
  void preview_acceptsScmdbNetNameAlias() {
    when(blueprintProductService.productsByNameKey())
        .thenReturn(byName(List.of(product("arclight pistol", "Arclight Pistol"))));

    BlueprintImportPreviewDto preview =
        service.previewImport(SUB, upload("{\"blueprints\":[{\"name\":\"Arclight Pistol\"}]}"));

    assertEquals(1, preview.total());
    assertEquals(1, preview.matched());
    BlueprintImportEntryDto entry = preview.entries().get(0);
    assertEquals(BlueprintImportStatus.MATCHED, entry.status());
    assertEquals("arclight pistol", entry.productKey());
    assertNull(entry.suggestedAcquiredAt());
  }

  @Test
  void preview_acceptsFullScmdbNetProfileExportIgnoringMissions() {
    when(blueprintProductService.productsByNameKey())
        .thenReturn(byName(List.of(product("p8-ar rifle", "P8-AR Rifle"))));

    String json =
        "{\"version\":3,\"exportedAt\":\"2026-06-21T17:47:57.354Z\","
            + "\"profile\":{\"displayName\":\"greluc\",\"rsi\":{\"handle\":\"greluc\"}},"
            + "\"missions\":[{\"hash\":\"fvv4mu\",\"name\":\"A Well Deserved Break\","
            + "\"completed\":true,\"favorite\":false}],"
            + "\"blueprints\":[{\"tag\":\"BP_CRAFT_behr_rifle_ballistic_02_civilian\","
            + "\"name\":\"P8-AR Rifle\",\"url\":\"https://scmdb.net/?page=fab&fab=BP_X\","
            + "\"completed\":true,\"favorite\":false}]}";
    BlueprintImportPreviewDto preview = service.previewImport(SUB, upload(json));

    assertEquals(1, preview.total());
    assertEquals(1, preview.matched());
    assertEquals("p8-ar rifle", preview.entries().get(0).productKey());
    assertEquals(
        List.of("P8-AR Rifle"),
        preview.entries().stream().map(BlueprintImportEntryDto::externalName).toList());
  }

  @Test
  void preview_skipsNotCompletedScmdbNetEntries() {
    when(blueprintProductService.productsByNameKey())
        .thenReturn(
            byName(
                List.of(
                    product("arclight pistol", "Arclight Pistol"),
                    product("p8-ar rifle", "P8-AR Rifle"))));

    String json =
        "{\"blueprints\":["
            + "{\"name\":\"Arclight Pistol\",\"completed\":true},"
            + "{\"name\":\"P8-AR Rifle\",\"completed\":false}]}";
    BlueprintImportPreviewDto preview = service.previewImport(SUB, upload(json));

    assertEquals(1, preview.total());
    assertEquals(1, preview.matched());
    assertEquals("arclight pistol", preview.entries().get(0).productKey());
  }

  @Test
  void preview_matchesByTagWhenNameWouldNotMatch() {
    when(blueprintProductService.productsByNameKey())
        .thenReturn(byName(List.of(product("antium arms maroon", "Antium Arms Maroon"))));
    when(blueprintProductService.scwikiKeyToProductKeyIndex())
        .thenReturn(Map.of("bp_craft_qrt_specialist_heavy_arms_01_01_13", "antium arms maroon"));

    String json =
        "{\"blueprints\":[{\"name\":\"Totally Different Name\","
            + "\"tag\":\"BP_CRAFT_qrt_specialist_heavy_arms_01_01_13\",\"completed\":true}]}";
    BlueprintImportPreviewDto preview = service.previewImport(SUB, upload(json));

    assertEquals(1, preview.matched());
    BlueprintImportEntryDto entry = preview.entries().get(0);
    assertEquals(BlueprintImportStatus.MATCHED, entry.status());
    assertEquals("antium arms maroon", entry.productKey());
    assertEquals("Antium Arms Maroon", entry.productName());
    assertEquals("Totally Different Name", entry.externalName());
  }

  @Test
  void preview_tagMatchIsCaseInsensitive() {
    when(blueprintProductService.productsByNameKey())
        .thenReturn(byName(List.of(product("arclight pistol", "Arclight Pistol"))));
    when(blueprintProductService.scwikiKeyToProductKeyIndex())
        .thenReturn(Map.of("bp_craft_amrs_lasercannon_s1", "arclight pistol"));

    String json =
        "{\"blueprints\":[{\"name\":\"Mislabelled\","
            + "\"tag\":\"BP_CRAFT_AMRS_LaserCannon_S1\",\"completed\":true}]}";
    BlueprintImportPreviewDto preview = service.previewImport(SUB, upload(json));

    assertEquals(1, preview.matched());
    assertEquals("arclight pistol", preview.entries().get(0).productKey());
  }

  @Test
  void preview_tagMissFallsBackToNameChain() {
    when(blueprintProductService.productsByNameKey())
        .thenReturn(byName(List.of(product("arclight pistol", "Arclight Pistol"))));
    when(blueprintProductService.scwikiKeyToProductKeyIndex()).thenReturn(Map.of());

    String json =
        "{\"blueprints\":[{\"name\":\"Arclight Pistol\","
            + "\"tag\":\"BP_CRAFT_unknown_key\",\"completed\":true}]}";
    BlueprintImportPreviewDto preview = service.previewImport(SUB, upload(json));

    assertEquals(1, preview.matched());
    assertEquals("arclight pistol", preview.entries().get(0).productKey());
  }

  @Test
  void preview_acceptsBareArrayOfScmdbNetEntries() {
    when(blueprintProductService.productsByNameKey())
        .thenReturn(byName(List.of(product("arclight pistol", "Arclight Pistol"))));

    BlueprintImportPreviewDto preview =
        service.previewImport(
            SUB,
            upload(
                "[{\"tag\":\"BP_X\",\"name\":\"Arclight Pistol\",\"completed\":true,"
                    + "\"favorite\":false}]"));

    assertEquals(1, preview.matched());
    assertEquals("arclight pistol", preview.entries().get(0).productKey());
  }

  @Test
  void preview_keepsDistinctTagsUnderSameName() {
    when(blueprintProductService.productsByNameKey())
        .thenReturn(
            byName(
                List.of(
                    product("antium core jet", "Antium Core Jet"),
                    product("antium helmet jet", "Antium Helmet Jet"))));
    when(blueprintProductService.scwikiKeyToProductKeyIndex())
        .thenReturn(
            Map.of(
                "bp_craft_qrt_specialist_heavy_core_01_01_12", "antium core jet",
                "bp_craft_qrt_specialist_heavy_helmet_01_01_12", "antium helmet jet"));

    String json =
        "{\"blueprints\":["
            + "{\"name\":\"Antium Core Jet\","
            + "\"tag\":\"BP_CRAFT_qrt_specialist_heavy_core_01_01_12\",\"completed\":true},"
            + "{\"name\":\"Antium Core Jet\","
            + "\"tag\":\"BP_CRAFT_qrt_specialist_heavy_helmet_01_01_12\",\"completed\":true}]}";
    BlueprintImportPreviewDto preview = service.previewImport(SUB, upload(json));

    assertEquals(2, preview.total());
    assertEquals(2, preview.matched());
    List<String> keys =
        preview.entries().stream().map(BlueprintImportEntryDto::productKey).sorted().toList();
    assertEquals(List.of("antium core jet", "antium helmet jet"), keys);
  }

  @Test
  void preview_prefersTsOverReceivedAtWhenBothPresent() {
    when(blueprintProductService.productsByNameKey())
        .thenReturn(byName(List.of(product("arclight pistol", "Arclight Pistol"))));

    String json =
        "{\"blueprints\":[{\"productName\":\"Arclight Pistol\",\"ts\":1700000000.0,"
            + "\"receivedAt\":\"2026-03-26T16:49:31.050Z\"}]}";
    BlueprintImportPreviewDto preview = service.previewImport(SUB, upload(json));

    assertEquals(
        Instant.ofEpochMilli(1700000000000L), preview.entries().get(0).suggestedAcquiredAt());
  }

  @Test
  void preview_dedupesBpExtractorEntriesKeepingEarliestReceivedAt() {
    when(blueprintProductService.productsByNameKey())
        .thenReturn(byName(List.of(product("arclight pistol", "Arclight Pistol"))));

    String json =
        "{\"blueprints\":["
            + "{\"productName\":\"Arclight Pistol\",\"receivedAt\":\"2026-03-26T16:49:31.050Z\"},"
            + "{\"productName\":\"Arclight Pistol\",\"receivedAt\":\"2025-01-01T00:00:00.000Z\"}]}";
    BlueprintImportPreviewDto preview = service.previewImport(SUB, upload(json));

    assertEquals(1, preview.total());
    assertEquals(
        Instant.parse("2025-01-01T00:00:00.000Z"), preview.entries().get(0).suggestedAcquiredAt());
  }

  @Test
  void preview_ignoresUnparseableReceivedAt() {
    when(blueprintProductService.productsByNameKey())
        .thenReturn(byName(List.of(product("arclight pistol", "Arclight Pistol"))));

    BlueprintImportPreviewDto preview =
        service.previewImport(
            SUB,
            upload(
                "{\"blueprints\":[{\"productName\":\"Arclight"
                    + " Pistol\",\"receivedAt\":\"nope\"}]}"));

    assertEquals(1, preview.matched());
    assertNull(preview.entries().get(0).suggestedAcquiredAt());
  }

  @Test
  void preview_emptyFileThrowsBadRequest() {
    MultipartFile empty =
        new MockMultipartFile("file", "scmdb.json", "application/json", new byte[0]);
    assertThrows(BadRequestException.class, () -> service.previewImport(SUB, empty));
  }

  @Test
  void preview_malformedJsonThrowsBadRequest() {
    MultipartFile bad = upload("{not-json");
    assertThrows(BadRequestException.class, () -> service.previewImport(SUB, bad));
  }

  @Test
  void preview_missingBlueprintsArrayThrowsBadRequest() {
    MultipartFile wrong = upload("{\"foo\":1}");
    assertThrows(BadRequestException.class, () -> service.previewImport(SUB, wrong));
  }

  /**
   * A preview with too many distinct entries is rejected with 400 before touching the catalogue.
   */
  @Test
  void preview_tooManyDistinctEntriesThrowsBadRequestWithoutTouchingTheCatalogue() {
    StringBuilder json = new StringBuilder("{\"blueprints\":[");
    for (int i = 0; i < 20_001; i++) {
      if (i > 0) {
        json.append(',');
      }
      json.append("{\"productName\":\"bp").append(i).append("\"}");
    }
    json.append("]}");

    assertThrows(
        BadRequestException.class, () -> service.previewImport(SUB, upload(json.toString())));
    verify(blueprintProductService, never()).productsByNameKey();
  }

  /** A name longer than the name columns is refused with its own message before any matching. */
  @Test
  void preview_aTooLongNameIsRefusedBeforeTheCatalogueIsRead() {
    String name = "x".repeat(BlueprintExportParser.MAX_NAME_LENGTH + 1);
    MultipartFile file = upload("{\"blueprints\":[{\"productName\":\"" + name + "\"}]}");

    assertThatThrownBy(() -> service.previewImport(SUB, file))
        .isInstanceOf(BadRequestException.class)
        .hasMessage("error.personalBlueprint.import.nameTooLong");
    verify(blueprintProductService, never()).productsByNameKey();
    verifyNoInteractions(fuzzyMatcher);
  }

  /** The bound applies to the trimmed name, so a name of the full column width still imports. */
  @Test
  void preview_aTrimmedNameOfTheFullColumnWidthIsPreviewed() {
    when(blueprintProductService.productsByNameKey())
        .thenReturn(byName(List.of(product("arclight pistol", "Arclight Pistol"))));
    String name = "x".repeat(BlueprintExportParser.MAX_NAME_LENGTH);

    BlueprintImportPreviewDto preview =
        service.previewImport(
            SUB, upload("{\"blueprints\":[{\"productName\":\"  " + name + "  \"}]}"));

    assertEquals(1, preview.total());
    assertEquals(name, preview.entries().get(0).externalName());
    assertEquals(BlueprintImportStatus.UNMATCHED, preview.entries().get(0).status());
  }

  /**
   * A synthetic import with more unknown names than the budget against a large synthetic catalogue:
   * the fuzzy search runs exactly the budget's lookups, the later names stay unmatched for the
   * member instead of being dropped, the preview succeeds and the exhaustion is counted once.
   */
  @Test
  void preview_fuzzyLookupsStopAtTheBudgetAndTheLaterNamesStayUnmatched() {
    int budget = BlueprintImportService.MAX_FUZZY_LOOKUPS_PER_IMPORT;
    int beyondBudget = 10;
    int names = budget + beyondBudget;
    int catalogueSize = 2 * budget;
    List<ResolvedProduct> catalogue = new ArrayList<>(catalogueSize);
    for (int i = 0; i < catalogueSize; i++) {
      String name = catalogueName("Item", i);
      catalogue.add(product(name.toLowerCase(Locale.ROOT), name));
    }
    when(blueprintProductService.productsByNameKey()).thenReturn(byName(catalogue));
    StringBuilder json = new StringBuilder("{\"blueprints\":[");
    for (int i = 0; i < names; i++) {
      json.append(i > 0 ? "," : "")
          .append("{\"productName\":\"")
          .append(catalogueName("Itme", i))
          .append("\"}");
    }
    json.append("]}");

    BlueprintImportPreviewDto preview = service.previewImport(SUB, upload(json.toString()));

    verify(fuzzyMatcher, times(budget))
        .topMatches(anyString(), anyCollection(), any(), any(), anyInt(), anyDouble());
    assertEquals(names, preview.total());
    assertEquals(budget, preview.suggested());
    assertEquals(beyondBudget, preview.unmatched());
    assertEquals("catalogue item 0000", preview.entries().get(0).suggestions().get(0).productKey());
    assertThat(preview.entries().subList(budget, names))
        .allSatisfy(entry -> {
          assertEquals(BlueprintImportStatus.UNMATCHED, entry.status());
          assertThat(entry.suggestions()).isEmpty();
        });
    assertEquals(1.0, budgetExhaustedCount());
  }

  /** A preview whose unknown names fit the budget searches every one and counts no exhaustion. */
  @Test
  void preview_withinTheBudgetEveryUnknownNameIsSearchedAndNothingIsCounted() {
    when(blueprintProductService.productsByNameKey())
        .thenReturn(byName(List.of(product("calico legs tactical", "Calico Legs Tactical"))));

    BlueprintImportPreviewDto preview =
        service.previewImport(
            SUB, upload("{\"blueprints\":[{\"productName\":\"Calico Legs Tacticl\"}]}"));

    assertEquals(1, preview.suggested());
    verify(fuzzyMatcher, times(1))
        .topMatches(anyString(), anyCollection(), any(), any(), anyInt(), anyDouble());
    assertEquals(0.0, budgetExhaustedCount());
  }

  /**
   * Builds a synthetic catalogue-style name.
   *
   * @param word the middle word, a typo of it for a name the catalogue does not hold
   * @param index the running number
   * @return the name, e.g. {@code Catalogue Item 0042}
   */
  private static String catalogueName(String word, int index) {
    return String.format(Locale.ROOT, "Catalogue %s %04d", word, index);
  }

  /**
   * Reads the counter of previews that spent their fuzzy-lookup budget.
   *
   * @return the count so far
   */
  private double budgetExhaustedCount() {
    return meterRegistry.counter(BlueprintMetricNames.IMPORT_FUZZY_BUDGET_EXHAUSTED).count();
  }

  @Test
  void preview_aNameOfOneGuidProductMatchesUnderTheGuidKey() {
    when(blueprintProductService.productsByNameKey())
        .thenReturn(byName(List.of(product(LIGHT_GUID, "Light Arms"))));

    BlueprintImportPreviewDto preview =
        service.previewImport(SUB, upload("{\"blueprints\":[{\"productName\":\"Light Arms\"}]}"));

    BlueprintImportEntryDto entry = preview.entries().get(0);
    assertEquals(BlueprintImportStatus.MATCHED, entry.status());
    assertEquals(LIGHT_GUID, entry.productKey());
  }

  @Test
  void preview_aNameOfSeveralGuidProductsIsSuggestedWithEveryCandidate() {
    when(blueprintProductService.productsByNameKey())
        .thenReturn(
            byName(List.of(product(LIGHT_GUID, "Twin Arms"), product(HEAVY_GUID, "Twin Arms"))));

    BlueprintImportPreviewDto preview =
        service.previewImport(SUB, upload("{\"blueprints\":[{\"productName\":\"Twin Arms\"}]}"));

    BlueprintImportEntryDto entry = preview.entries().get(0);
    assertEquals(BlueprintImportStatus.SUGGESTED, entry.status());
    assertNull(entry.productKey());
    assertThat(entry.suggestions())
        .extracting(BlueprintImportSuggestionDto::productKey)
        .containsExactlyInAnyOrder(LIGHT_GUID, HEAVY_GUID);
  }

  @Test
  void apply_aPickAmongSeveralGuidProductsIsLearnedAsAnAlias() {
    when(blueprintProductService.productsByNameKey())
        .thenReturn(
            byName(List.of(product(LIGHT_GUID, "Twin Arms"), product(HEAVY_GUID, "Twin Arms"))));
    when(personalBlueprintRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));

    BlueprintImportResultDto result =
        service.applyImport(
            SUB, List.of(new BlueprintImportResolutionDto("Twin Arms", HEAVY_GUID, null, null)));

    assertEquals(1, result.added());
    assertEquals(1, result.aliasesLearned());
    verify(aliasRepository)
        .propose(SCMDB.name(), "Twin Arms", SUB.toString(), SUB, HEAVY_GUID, "Twin Arms", null);
  }

  @Test
  void apply_addsRowAndLearnsAliasForManualPick() {
    when(blueprintProductService.productsByNameKey())
        .thenReturn(byName(List.of(product("calico legs tactical", "Calico Legs Tactical"))));
    when(personalBlueprintRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));

    BlueprintImportResultDto result =
        service.applyImport(
            SUB,
            List.of(
                new BlueprintImportResolutionDto(
                    "Calico Legs (Tactical)", "calico legs tactical", null, "from import")));

    assertEquals(1, result.added());
    assertEquals(1, result.aliasesLearned());
    assertEquals(0, result.skipped());
    verify(personalBlueprintRepository, times(1)).save(any());
    verify(aliasRepository)
        .propose(
            anyString(), anyString(), eq(SUB.toString()), eq(SUB), anyString(), anyString(), any());
    verify(auditService)
        .record(eq(BlueprintAuditEventType.BLUEPRINT_IMPORTED), isNull(), isNull(), eq(SUB), any());
  }

  @Test
  void apply_doesNotLearnAliasWhenNameAlreadyNormalizesToKey() {
    when(blueprintProductService.productsByNameKey())
        .thenReturn(byName(List.of(product("calico legs tactical", "Calico Legs Tactical"))));
    when(personalBlueprintRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));

    BlueprintImportResultDto result =
        service.applyImport(
            SUB,
            List.of(
                new BlueprintImportResolutionDto(
                    "Calico Legs Tactical", "calico legs tactical", null, null)));

    assertEquals(1, result.added());
    assertEquals(0, result.aliasesLearned());
    verify(aliasRepository, never())
        .propose(anyString(), anyString(), anyString(), any(), anyString(), anyString(), any());
  }

  @Test
  void apply_skipsBlankAndUnresolvableKeys() {
    when(blueprintProductService.productsByNameKey())
        .thenReturn(byName(List.of(product("arclight pistol", "Arclight Pistol"))));

    BlueprintImportResultDto result =
        service.applyImport(
            SUB,
            List.of(
                new BlueprintImportResolutionDto("Skipped One", "  ", null, null),
                new BlueprintImportResolutionDto("Ghost", "no-such-key", null, null)));

    assertEquals(0, result.added());
    assertEquals(2, result.skipped());
    verify(personalBlueprintRepository, never()).save(any());
    verifyNoInteractions(auditService);
  }

  @Test
  void apply_learnedAliasLineNamesTheProductKeyButNeverTheExternalName() {
    when(blueprintProductService.productsByNameKey())
        .thenReturn(byName(List.of(product("calico legs tactical", "Calico Legs Tactical"))));
    when(personalBlueprintRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));

    List<ILoggingEvent> events =
        logsOf(() ->
            service.applyImport(
                SUB,
                List.of(
                    new BlueprintImportResolutionDto(
                        "Calico " + LOG_MARKER, "calico legs tactical", null, null))));

    assertThat(LogLines.rendered(events))
        .contains(
            "Learned blueprint alias for productKey='calico legs tactical' ownerUserId=" + SUB)
        .doesNotContain(LOG_MARKER);
  }

  @Test
  void apply_unresolvableKeyIsSkippedWithoutLoggingTheClientValue() {
    when(blueprintProductService.productsByNameKey())
        .thenReturn(byName(List.of(product("arclight pistol", "Arclight Pistol"))));

    List<ILoggingEvent> events =
        logsOf(() ->
            service.applyImport(
                SUB, List.of(new BlueprintImportResolutionDto("Ghost", LOG_MARKER, null, null))));

    assertThat(LogLines.rendered(events))
        .contains("skipping an unresolvable product key for ownerUserId=" + SUB)
        .doesNotContain(LOG_MARKER);
  }

  /**
   * Runs {@code action} with the service's logger captured at DEBUG.
   *
   * @param action the service call under test
   * @return the events the call logged
   */
  private static List<ILoggingEvent> logsOf(Runnable action) {
    Logger logger = (Logger) LoggerFactory.getLogger(BlueprintImportService.class);
    Level previous = logger.getLevel();
    ListAppender<ILoggingEvent> appender = new ListAppender<>();
    appender.start();
    logger.addAppender(appender);
    logger.setLevel(Level.DEBUG);
    try {
      action.run();
    } finally {
      logger.detachAppender(appender);
      logger.setLevel(previous);
    }
    return appender.list;
  }

  @Test
  void apply_countsAlreadyOwnedAndDedupesWithinRequest() {
    when(blueprintProductService.productsByNameKey())
        .thenReturn(
            byName(
                List.of(
                    product("arclight pistol", "Arclight Pistol"),
                    product("calico legs", "Calico Legs"))));
    PersonalBlueprint owned =
        PersonalBlueprint.builder().ownerUserId(SUB).productKey("arclight pistol").build();
    when(personalBlueprintRepository.findAllByOwnerUserIdAndProductKeyIn(eq(SUB), any()))
        .thenReturn(List.of(owned));
    when(personalBlueprintRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));

    BlueprintImportResultDto result =
        service.applyImport(
            SUB,
            List.of(
                new BlueprintImportResolutionDto("Arclight Pistol", "arclight pistol", null, null),
                new BlueprintImportResolutionDto("Calico Legs", "calico legs", null, null),
                new BlueprintImportResolutionDto("Calico Legs Again", "calico legs", null, null)));

    assertEquals(1, result.added());
    assertEquals(2, result.alreadyOwned());
    verify(personalBlueprintRepository, times(1)).save(any());
  }

  @Test
  void apply_isBulkSafe_savesEachNewRowExactlyOnce() {
    when(blueprintProductService.productsByNameKey())
        .thenReturn(byName(List.of(product("a", "A"), product("b", "B"), product("c", "C"))));
    when(personalBlueprintRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));

    BlueprintImportResultDto result =
        service.applyImport(
            SUB,
            List.of(
                new BlueprintImportResolutionDto("A", "a", null, null),
                new BlueprintImportResolutionDto("B", "b", null, null),
                new BlueprintImportResolutionDto("C", "c", null, null)));

    assertEquals(3, result.added());
    verify(personalBlueprintRepository, times(3)).save(any());
  }

  private static BlueprintExternalAlias calicoAlias() {
    BlueprintExternalAlias alias = new BlueprintExternalAlias();
    alias.setProductKey("calico legs tactical");
    return alias;
  }

  @Test
  void apply_doesNotDuplicateAliasWhenOneAlreadyExists() {
    when(blueprintProductService.productsByNameKey())
        .thenReturn(byName(List.of(product("calico legs tactical", "Calico Legs Tactical"))));
    when(personalBlueprintRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));
    when(aliasRepository.findVisible(SCMDB, "Calico Legs (Tactical)", SUB.toString()))
        .thenReturn(Optional.of(calicoAlias()));

    BlueprintImportResultDto result =
        service.applyImport(
            SUB,
            List.of(
                new BlueprintImportResolutionDto(
                    "Calico Legs (Tactical)", "calico legs tactical", null, null)));

    assertEquals(1, result.added());
    assertEquals(0, result.aliasesLearned());
    verify(aliasRepository, never())
        .propose(anyString(), anyString(), anyString(), any(), anyString(), anyString(), any());
  }

  @Test
  void apply_doesNotDuplicateAliasWhenCaseVariantAlreadyExists() {
    when(blueprintProductService.productsByNameKey())
        .thenReturn(byName(List.of(product("calico legs tactical", "Calico Legs Tactical"))));
    when(personalBlueprintRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));
    when(aliasRepository.findVisible(SCMDB, "CALICO LEGS (TACTICAL)", SUB.toString()))
        .thenReturn(Optional.of(calicoAlias()));

    BlueprintImportResultDto result =
        service.applyImport(
            SUB,
            List.of(
                new BlueprintImportResolutionDto(
                    "CALICO LEGS (TACTICAL)", "calico legs tactical", null, null)));

    assertEquals(1, result.added());
    assertEquals(0, result.aliasesLearned());
    verify(aliasRepository, never())
        .propose(anyString(), anyString(), anyString(), any(), anyString(), anyString(), any());
  }

  @Test
  void apply_suppressesCaseVariantDuplicateWithinSameRequest() {
    when(blueprintProductService.productsByNameKey())
        .thenReturn(byName(List.of(product("calico legs tactical", "Calico Legs Tactical"))));
    when(personalBlueprintRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));

    BlueprintImportResultDto result =
        service.applyImport(
            SUB,
            List.of(
                new BlueprintImportResolutionDto(
                    "Calico Legs (Tactical)", "calico legs tactical", null, null),
                new BlueprintImportResolutionDto(
                    "CALICO LEGS (TACTICAL)", "calico legs tactical", null, null)));

    assertEquals(1, result.added());
    assertEquals(1, result.aliasesLearned());
    verify(aliasRepository)
        .propose(
            anyString(), anyString(), eq(SUB.toString()), eq(SUB), anyString(), anyString(), any());
  }

  @Test
  void apply_refreshesAcquiredAtEarlierOnReimportWithoutDuplicating() {
    when(blueprintProductService.productsByNameKey())
        .thenReturn(byName(List.of(product("arclight pistol", "Arclight Pistol"))));
    Instant later = Instant.parse("2026-03-26T16:00:00Z");
    Instant earlier = Instant.parse("2025-01-01T00:00:00Z");
    PersonalBlueprint owned =
        PersonalBlueprint.builder()
            .ownerUserId(SUB)
            .productKey("arclight pistol")
            .acquiredAt(later)
            .build();
    when(personalBlueprintRepository.findAllByOwnerUserIdAndProductKeyIn(eq(SUB), any()))
        .thenReturn(List.of(owned));

    BlueprintImportResultDto result =
        service.applyImport(
            SUB,
            List.of(
                new BlueprintImportResolutionDto(
                    "Arclight Pistol", "arclight pistol", earlier, null)));

    assertEquals(0, result.added());
    assertEquals(1, result.alreadyOwned());
    assertEquals(1, result.acquiredAtUpdated());
    assertEquals(earlier, owned.getAcquiredAt());
    verify(personalBlueprintRepository, never()).save(any());
  }

  @Test
  void apply_keepsAcquiredAtWhenReimportIsLater() {
    when(blueprintProductService.productsByNameKey())
        .thenReturn(byName(List.of(product("arclight pistol", "Arclight Pistol"))));
    Instant earlier = Instant.parse("2025-01-01T00:00:00Z");
    Instant later = Instant.parse("2026-03-26T16:00:00Z");
    PersonalBlueprint owned =
        PersonalBlueprint.builder()
            .ownerUserId(SUB)
            .productKey("arclight pistol")
            .acquiredAt(earlier)
            .build();
    when(personalBlueprintRepository.findAllByOwnerUserIdAndProductKeyIn(eq(SUB), any()))
        .thenReturn(List.of(owned));

    BlueprintImportResultDto result =
        service.applyImport(
            SUB,
            List.of(
                new BlueprintImportResolutionDto(
                    "Arclight Pistol", "arclight pistol", later, null)));

    assertEquals(earlier, owned.getAcquiredAt());
    assertEquals(0, result.acquiredAtUpdated());
  }

  @Test
  void apply_keepsAcquiredAtWhenReimportHasNoTimestamp() {
    when(blueprintProductService.productsByNameKey())
        .thenReturn(byName(List.of(product("arclight pistol", "Arclight Pistol"))));
    Instant existing = Instant.parse("2025-01-01T00:00:00Z");
    PersonalBlueprint owned =
        PersonalBlueprint.builder()
            .ownerUserId(SUB)
            .productKey("arclight pistol")
            .acquiredAt(existing)
            .build();
    when(personalBlueprintRepository.findAllByOwnerUserIdAndProductKeyIn(eq(SUB), any()))
        .thenReturn(List.of(owned));

    BlueprintImportResultDto result =
        service.applyImport(
            SUB,
            List.of(
                new BlueprintImportResolutionDto(
                    "Arclight Pistol", "arclight pistol", null, null)));

    assertEquals(existing, owned.getAcquiredAt());
    assertEquals(0, result.acquiredAtUpdated());
  }

  @Test
  void apply_fillsAcquiredAtWhenOwnedRowHasNone() {
    when(blueprintProductService.productsByNameKey())
        .thenReturn(byName(List.of(product("arclight pistol", "Arclight Pistol"))));
    Instant incoming = Instant.parse("2025-01-01T00:00:00Z");
    PersonalBlueprint owned =
        PersonalBlueprint.builder().ownerUserId(SUB).productKey("arclight pistol").build();
    when(personalBlueprintRepository.findAllByOwnerUserIdAndProductKeyIn(eq(SUB), any()))
        .thenReturn(List.of(owned));

    BlueprintImportResultDto result =
        service.applyImport(
            SUB,
            List.of(
                new BlueprintImportResolutionDto(
                    "Arclight Pistol", "arclight pistol", incoming, null)));

    assertEquals(incoming, owned.getAcquiredAt());
    assertEquals(1, result.acquiredAtUpdated());
  }
}
