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

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import de.greluc.krt.profit.basetool.backend.audit.api.AuditService;
import de.greluc.krt.profit.basetool.backend.blueprint.api.PersonalBlueprintRepository;
import de.greluc.krt.profit.basetool.backend.blueprint.api.ProductKeys;
import de.greluc.krt.profit.basetool.backend.blueprint.api.ResolvedProduct;
import de.greluc.krt.profit.basetool.backend.blueprint.internal.BlueprintExternalAliasRepository;
import de.greluc.krt.profit.basetool.backend.blueprint.internal.BlueprintExternalAliasSource;
import de.greluc.krt.profit.basetool.backend.blueprint.internal.BlueprintImportService;
import de.greluc.krt.profit.basetool.backend.blueprint.internal.BlueprintProductService;
import de.greluc.krt.profit.basetool.backend.catalogue.api.BlueprintNameNormalizer;
import de.greluc.krt.profit.basetool.backend.catalogue.api.BlueprintRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ClassNameKeyRef;
import de.greluc.krt.profit.basetool.backend.catalogue.api.GameItemRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.api.GameItemRepository.ExchangeItemKeyRow;
import de.greluc.krt.profit.basetool.backend.catalogue.api.Material;
import de.greluc.krt.profit.basetool.backend.catalogue.api.MaterialExternalAlias;
import de.greluc.krt.profit.basetool.backend.catalogue.api.MaterialExternalAliasRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.api.MaterialRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.api.MaterialType;
import de.greluc.krt.profit.basetool.backend.catalogue.api.RsiStoreNameMatch;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipType;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipTypeRepository;
import de.greluc.krt.profit.basetool.backend.exchange.api.ExchangeMetricNames;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeCatalogKind;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeItemRef;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeResolveRequest;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeResolveResponse;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeResolveResponse.Result;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeResolveResponse.Status;
import de.greluc.krt.profit.basetool.backend.kernel.FuzzyNameMatcher;
import de.greluc.krt.profit.basetool.backend.platform.api.MetricNames;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import tools.jackson.databind.json.JsonMapper;

@ExtendWith(MockitoExtension.class)
class ExchangeResolveServiceTest {

  @Mock private BlueprintProductService blueprintProductService;
  @Mock private BlueprintExternalAliasRepository blueprintAliasRepository;
  @Mock private PersonalBlueprintRepository personalBlueprintRepository;
  @Mock private GameItemRepository gameItemRepository;
  @Mock private AuditService auditService;
  @Mock private BlueprintRepository blueprintRepository;
  @Mock private MaterialRepository materialRepository;
  @Mock private MaterialExternalAliasRepository materialAliasRepository;
  @Mock private ShipTypeRepository shipTypeRepository;

  private SimpleMeterRegistry meterRegistry;
  private ExchangeResolveService service;

  @BeforeEach
  void setUp() {
    meterRegistry = new SimpleMeterRegistry();
    BlueprintImportService importService =
        new BlueprintImportService(
            JsonMapper.builder().build(),
            blueprintProductService,
            new ProductKeys(new BlueprintNameNormalizer()),
            new FuzzyNameMatcher(),
            blueprintAliasRepository,
            personalBlueprintRepository,
            gameItemRepository,
            auditService,
            meterRegistry,
            null);
    service =
        new ExchangeResolveService(
            blueprintProductService,
            importService,
            new ProductKeys(new BlueprintNameNormalizer()),
            new FuzzyNameMatcher(),
            blueprintRepository,
            gameItemRepository,
            materialRepository,
            materialAliasRepository,
            shipTypeRepository,
            meterRegistry);
    service.registerCounters();
    lenient()
        .when(
            blueprintAliasRepository.findVisible(
                any(BlueprintExternalAliasSource.class), any(String.class), any()))
        .thenReturn(Optional.empty());
  }

  @Test
  void theOwnKeyWinsOverAConflictingName() {
    products("arclight pistol", "Arclight Pistol", "gallant rifle", "Gallant Rifle");

    ExchangeResolveResponse response =
        resolve(ExchangeCatalogKind.BLUEPRINT, ref("arclight pistol", null, "Gallant Rifle"));

    assertThat(only(response).ref().bt()).isEqualTo("arclight pistol");
    verifyNoInteractions(blueprintRepository);
  }

  @Test
  void aGuidResolvesItsProductAndTheAnswerCarriesTheGuid() {
    UUID guid = UUID.fromString("de20695c-eb2f-4b68-be6f-9806cbd205a7");
    products(guid.toString(), "Light Arms", "gallant rifle", "Gallant Rifle");

    Result result =
        only(
            resolve(
                ExchangeCatalogKind.BLUEPRINT,
                new ExchangeItemRef(
                    guid, null, null, null, null, null, null, "Gallant Rifle", null)));

    assertThat(result.status()).isEqualTo(Status.RESOLVED);
    assertThat(result.ref().guid()).isEqualTo(guid);
    assertThat(result.ref().bt()).isEqualTo(guid.toString());
  }

  @Test
  void aDeprecatedNameKeyBtStillResolvesToItsGuidProductAndIsCounted() {
    UUID guid = UUID.fromString("de20695c-eb2f-4b68-be6f-9806cbd205a7");
    products(guid.toString(), "Light Arms");

    Result result = only(resolve(ExchangeCatalogKind.BLUEPRINT, ref("light arms", null, null)));

    assertThat(result.status()).isEqualTo(Status.RESOLVED);
    assertThat(result.ref().guid()).isEqualTo(guid);
    assertThat(meterRegistry.counter(ExchangeMetricNames.EXCHANGE_BLUEPRINT_BT_REFS).count())
        .isEqualTo(1.0);
  }

  @Test
  void aProductKeyBeyondThePublishedLimitIsAnsweredAndAcceptedAsTheFeedsHash() {
    String longKey = "k".repeat(200);
    String hashed = ExchangeBlueprintFeedService.keyOf(longKey);
    products(longKey, "n".repeat(255));

    Result byHash = only(resolve(ExchangeCatalogKind.BLUEPRINT, ref(hashed, null, null)));
    Result byRawKey = only(resolve(ExchangeCatalogKind.BLUEPRINT, ref(longKey, null, null)));

    assertThat(byHash.status()).isEqualTo(Status.RESOLVED);
    assertThat(byHash.ref().bt()).isEqualTo(hashed);
    assertThat(byHash.ref().name()).hasSize(200);
    assertThat(byRawKey.status()).isEqualTo(Status.UNMATCHED);
  }

  @Test
  void anAmbiguousRecordFallsThroughToAResolvingName() {
    products("arclight pistol", "Arclight Pistol", "gallant rifle", "Gallant Rifle");
    when(blueprintProductService.scwikiKeyToProductKeys())
        .thenReturn(
            Map.of("bp_shared", new LinkedHashSet<>(List.of("arclight pistol", "gallant rifle"))));

    ExchangeResolveResponse onlyRecord =
        resolve(ExchangeCatalogKind.BLUEPRINT, ref(null, "BP_SHARED", null));
    ExchangeResolveResponse withName =
        resolve(ExchangeCatalogKind.BLUEPRINT, ref(null, "BP_SHARED", "Gallant Rifle"));
    ExchangeResolveResponse withUnknownName =
        resolve(ExchangeCatalogKind.BLUEPRINT, ref(null, "BP_SHARED", "Qqqq Zzzz"));

    assertThat(only(onlyRecord).status()).isEqualTo(Status.AMBIGUOUS);
    assertThat(only(onlyRecord).candidates()).hasSize(2);
    assertThat(only(withName).ref().bt()).isEqualTo("gallant rifle");
    assertThat(only(withUnknownName).status()).isEqualTo(Status.AMBIGUOUS);
    assertThat(only(withUnknownName).candidates()).hasSize(2);
  }

  @Test
  void aSingleFuzzySuggestionStaysAmbiguous() {
    products("arclight pistol", "Arclight Pistol");

    Result result = only(resolve(ExchangeCatalogKind.BLUEPRINT, ref(null, null, "Arclite Pistol")));

    assertThat(result.status()).isEqualTo(Status.AMBIGUOUS);
    assertThat(result.ref()).isNull();
    assertThat(result.candidates()).extracting("bt").containsExactly("arclight pistol");
  }

  @Test
  void aNameKeyWarnsOnlyWhenTheKeysDidNotResolve() {
    products("arclight pistol", "Arclight Pistol");

    ExchangeResolveResponse response =
        resolve(
            ExchangeCatalogKind.BLUEPRINT,
            new ExchangeItemRef(
                null, "arclight pistol", null, null, null, "item_a", null, null, null),
            new ExchangeItemRef(
                null, null, null, null, null, "item_b", null, "Arclight Pistol", "en"));

    assertThat(response.results()).allMatch(r -> r.status() == Status.RESOLVED);
    assertThat(response.warnings())
        .singleElement()
        .satisfies(w -> {
          assertThat(w.pointer()).isEqualTo("/refs/1/locKey");
          assertThat(w.code()).isEqualTo("LOC_KEY_UNRESOLVED");
        });
  }

  @Test
  void aNameKeyResolvesCaseInsensitivelyAndSilencesTheWarning() {
    ShipType cutlass = new ShipType();
    cutlass.setId(UUID.randomUUID());
    cutlass.setName("Cutlass Black");
    cutlass.setNameKey("vehicle_NameDRAK_Cutlass_Black");
    when(shipTypeRepository.findAll()).thenReturn(List.of(cutlass));
    Material agricium = material("Agricium", true);
    agricium.setNameKey("items_commodities_agricium");
    when(materialRepository.findAll()).thenReturn(List.of(agricium));

    ExchangeResolveResponse ship =
        resolve(
            ExchangeCatalogKind.SHIP_TYPE,
            new ExchangeItemRef(
                null,
                null,
                null,
                null,
                null,
                "VEHICLE_NameDRAK_Cutlass_Black",
                null,
                "Something Else",
                null));
    ExchangeResolveResponse unknown =
        resolve(
            ExchangeCatalogKind.MATERIAL,
            new ExchangeItemRef(
                null, null, null, null, null, "items_commodities_nope", null, "Agricium", null));
    ExchangeResolveResponse known =
        resolve(
            ExchangeCatalogKind.MATERIAL,
            new ExchangeItemRef(
                null, null, null, null, null, "items_commodities_agricium", null, null, null));

    assertThat(only(ship).ref().name()).isEqualTo("Cutlass Black");
    assertThat(ship.warnings()).isNull();
    assertThat(only(unknown).ref().name()).isEqualTo("Agricium");
    assertThat(unknown.warnings()).hasSize(1);
    assertThat(only(known).ref().name()).isEqualTo("Agricium");
    assertThat(known.warnings()).isNull();
  }

  @Test
  void warningsAreCappedAtFifty() {
    products("arclight pistol", "Arclight Pistol");
    List<ExchangeItemRef> refs = new ArrayList<>();
    for (int i = 0; i < 60; i++) {
      refs.add(new ExchangeItemRef(null, null, null, null, null, "item_" + i, null, null, null));
    }

    ExchangeResolveResponse response =
        service.resolve(new ExchangeResolveRequest(ExchangeCatalogKind.BLUEPRINT, refs));

    assertThat(response.results()).hasSize(60);
    assertThat(response.warnings()).hasSize(ExchangeResolveResponse.MAX_WARNINGS);
  }

  @Test
  void itemsWithOneNameListAtMostTenCandidates() {
    List<ExchangeItemKeyRow> twins = new ArrayList<>();
    for (int i = 0; i < 12; i++) {
      twins.add(itemRow("Twin", null, false));
    }
    when(gameItemRepository.findExchangeKeyRows(any(), any(), any(), any(), any(), any()))
        .thenReturn(twins);

    Result result = only(resolve(ExchangeCatalogKind.ITEM, ref(null, null, "twin")));

    assertThat(result.status()).isEqualTo(Status.AMBIGUOUS);
    assertThat(result.candidates()).hasSize(ExchangeResolveResponse.MAX_CANDIDATES);
  }

  @Test
  void itemsQueryNothingWhenNoReferenceCarriesAUsableKey() {
    Result result = only(resolve(ExchangeCatalogKind.ITEM, ref("not-a-uuid", null, null)));

    assertThat(result.status()).isEqualTo(Status.UNMATCHED);
    verifyNoInteractions(gameItemRepository);
  }

  @Test
  void retainedLocalItemIdsResolveToTheCurrentCanonicalBt() {
    UUID retired = UUID.randomUUID();
    UUID canonical = UUID.randomUUID();
    when(gameItemRepository.findLocalIdRedirects(List.of(retired)))
        .thenReturn(Map.of(retired, canonical));
    when(gameItemRepository.findExchangeKeyRows(any(), any(), any(), any(), any(), any()))
        .thenReturn(
            List.of(
                new ExchangeItemKeyRow(
                    canonical, "Canonical Item", null, null, null, null, null, false)));

    Result result = only(resolve(ExchangeCatalogKind.ITEM, ref(retired.toString(), null, null)));

    assertThat(result.status()).isEqualTo(Status.RESOLVED);
    assertThat(result.ref()).isNotNull();
    assertThat(result.ref().bt()).isEqualTo(canonical.toString());
  }

  @Test
  void aRetiredTwinNeverMakesTheNameOrRecordOfAListedItemAmbiguous() {
    ExchangeItemKeyRow listed = itemRow("Exodus-10 Laser Beam", "HRST_LaserBeam_Bespoke", false);
    ExchangeItemKeyRow hidden = itemRow("Exodus-10 Laser Beam", "Vanduul_LaserBeam_S12_TSG", true);
    when(gameItemRepository.findExchangeKeyRows(any(), any(), any(), any(), any(), any()))
        .thenReturn(List.of(hidden, listed));

    ExchangeResolveResponse response =
        resolve(
            ExchangeCatalogKind.ITEM,
            ref(null, null, "exodus-10 laser beam"),
            ref(null, "vanduul_laserbeam_s12_tsg", null));

    assertThat(response.results())
        .extracting(Result::status)
        .containsExactly(Status.RESOLVED, Status.RESOLVED);
    assertThat(response.results().get(0).ref().bt()).isEqualTo(listed.id().toString());
    assertThat(response.results().get(1).ref().bt()).isEqualTo(hidden.id().toString());
  }

  @Test
  void twoListedItemsOfOneNameStayAmbiguousWithoutTheirRetiredTwin() {
    ExchangeItemKeyRow first = itemRow("CF-557 Galdereen Repeater", "KLWE_LaserRepeater_S5", false);
    ExchangeItemKeyRow second =
        itemRow("CF-557 Galdereen Repeater", "KLWE_LaserRepeater_S5_Idris_M", false);
    ExchangeItemKeyRow retired = itemRow("CF-557 Galdereen Repeater", null, true);
    when(gameItemRepository.findExchangeKeyRows(any(), any(), any(), any(), any(), any()))
        .thenReturn(List.of(first, retired, second));

    Result result =
        only(resolve(ExchangeCatalogKind.ITEM, ref(null, null, "CF-557 Galdereen Repeater")));

    assertThat(result.status()).isEqualTo(Status.AMBIGUOUS);
    assertThat(result.candidates())
        .extracting("bt")
        .containsExactlyInAnyOrder(first.id().toString(), second.id().toString());
  }

  @Test
  void retiredItemsAloneStillResolveAndStayAmbiguousAmongThemselves() {
    ExchangeItemKeyRow relic = itemRow("Relic", null, true);
    when(gameItemRepository.findExchangeKeyRows(any(), any(), any(), any(), any(), any()))
        .thenReturn(
            List.of(relic, itemRow("Twin Relic", null, true), itemRow("Twin Relic", null, true)));

    ExchangeResolveResponse response =
        resolve(ExchangeCatalogKind.ITEM, ref(null, null, "Relic"), ref(null, null, "Twin Relic"));

    assertThat(response.results().get(0).ref().bt()).isEqualTo(relic.id().toString());
    assertThat(response.results().get(1).status()).isEqualTo(Status.AMBIGUOUS);
    assertThat(response.results().get(1).candidates()).hasSize(2);
  }

  @Test
  void materialNamesGoExactThenCanonicalThenAliasThenFuzzy() {
    Material silicon = material("Silicon", true);
    Material rawSilicon = material("Silicon (Raw)", true);
    Material agricium = material("Agricium (Ore)", true);
    Material hidden = material("Hidden Ore", false);
    when(materialRepository.findAll()).thenReturn(List.of(silicon, rawSilicon, agricium, hidden));
    when(materialAliasRepository.findAllByOrderByExternalNameAsc())
        .thenReturn(List.of(alias("Sili", silicon), alias("Secret", hidden)));

    ExchangeResolveResponse response =
        resolve(
            ExchangeCatalogKind.MATERIAL,
            ref(null, null, "silicon"),
            ref(null, null, "Raw Agricium"),
            ref(null, null, "SILI"),
            ref(null, null, "Secret"),
            ref(null, null, "Agricum Ore"));

    assertThat(response.results().get(0).ref().name()).isEqualTo("Silicon");
    assertThat(response.results().get(1).ref().name()).isEqualTo("Agricium (Ore)");
    assertThat(response.results().get(2).ref().name()).isEqualTo("Silicon");
    assertThat(response.results().get(3).ref()).isNull();
    assertThat(response.results().get(4).status()).isEqualTo(Status.AMBIGUOUS);
    assertThat(response.results().get(4).candidates())
        .extracting("name")
        .contains("Agricium (Ore)")
        .doesNotContain("Hidden Ore");
  }

  @Test
  void shipTypesResolveThroughTheHangarMatcher() {
    ShipType cutlass = new ShipType();
    cutlass.setId(UUID.randomUUID());
    cutlass.setName("Cutlass Black");
    cutlass.setClassName("DRAK_Cutlass_Black");
    when(shipTypeRepository.findAll()).thenReturn(List.of(cutlass));

    ExchangeResolveResponse response =
        resolve(
            ExchangeCatalogKind.SHIP_TYPE,
            ref(null, "drak_cutlass_black", null),
            ref(null, null, "cutlass black"),
            ref(cutlass.getId().toString(), null, null));

    assertThat(response.results())
        .allSatisfy(r -> assertThat(r.ref().bt()).isEqualTo(cutlass.getId().toString()));
  }

  @Test
  void aShipClassNameWinsOverADifferentShipTypeOfTheSameName() {
    ShipType byClass = shipType("Gladius", "AEGS_Gladius");
    ShipType byName = shipType("Aegis Gladius", "AEGS_Gladius_Valiant");
    when(shipTypeRepository.findAll()).thenReturn(List.of(byClass, byName));

    Result result =
        only(resolve(ExchangeCatalogKind.SHIP_TYPE, ref(null, "aegs_gladius", "Aegis Gladius")));

    assertThat(result.status()).isEqualTo(Status.RESOLVED);
    assertThat(result.ref().bt()).isEqualTo(byClass.getId().toString());
  }

  @Test
  void twoShipTypesWithTheSameNormalisedNameAnswerAmbiguousWithBoth() {
    ShipType dash = shipType("Hornet-F7C", null);
    ShipType space = shipType("Hornet F7C", null);
    when(shipTypeRepository.findAll()).thenReturn(List.of(dash, space));

    Result result = only(resolve(ExchangeCatalogKind.SHIP_TYPE, ref(null, null, "HORNET_F7C")));

    assertThat(result.status()).isEqualTo(Status.AMBIGUOUS);
    assertThat(result.candidates())
        .extracting("bt")
        .containsExactlyInAnyOrder(dash.getId().toString(), space.getId().toString());
  }

  @Test
  void aVariantClassNameResolvesToItsOwnShipTypeElseToItsGroupBase() {
    ShipType base = shipType("F7C Hornet Mk II", "ANVL_Hornet_F7C_Mk2");
    ShipType own = shipType("F7C Hornet Mk II Heartseeker", "ANVL_Hornet_F7C_Mk2_Heartseeker");
    when(shipTypeRepository.findAll()).thenReturn(List.of(base, own));
    when(shipTypeRepository.findVariantBaseRefs())
        .thenReturn(
            List.of(
                classRef("ANVL_Hornet_F7C_Mk2_Heartseeker", base.getId()),
                classRef("ANVL_Hornet_F7C_Mk2_AI_Super", base.getId())));

    ExchangeResolveResponse response =
        resolve(
            ExchangeCatalogKind.SHIP_TYPE,
            ref(null, "ANVL_Hornet_F7C_Mk2_Heartseeker", null),
            ref(null, "ANVL_Hornet_F7C_Mk2_AI_Super", null));

    assertThat(response.results().get(0).ref().bt()).isEqualTo(own.getId().toString());
    assertThat(response.results().get(1).ref().bt()).isEqualTo(base.getId().toString());
  }

  @Test
  void theIdOfAMergedShipTypeResolvesToTheOneItWasMergedInto() {
    ShipType survivor = shipType("Aegis Idris-M", "AEGS_Idris_M");
    UUID merged = UUID.randomUUID();
    when(shipTypeRepository.findAll()).thenReturn(List.of(survivor));
    when(shipTypeRepository.findLocalIdRedirects(List.of(merged)))
        .thenReturn(Map.of(merged, survivor.getId()));

    Result result =
        only(
            resolve(
                ExchangeCatalogKind.SHIP_TYPE,
                new ExchangeItemRef(
                    null, merged.toString(), null, null, null, null, null, null, null)));

    assertThat(result.ref().bt()).isEqualTo(survivor.getId().toString());
  }

  @Test
  void theIdOfAMergedMaterialResolvesToTheOneItWasMergedInto() {
    Material fireworks = material("Fireworks", true);
    Material laranite = material("Laranite", true);
    UUID merged = UUID.randomUUID();
    when(materialRepository.findAll()).thenReturn(List.of(fireworks, laranite));
    when(materialRepository.findLocalIdRedirects(List.of(merged)))
        .thenReturn(Map.of(merged, fireworks.getId()));

    ExchangeResolveResponse response =
        resolve(
            ExchangeCatalogKind.MATERIAL,
            ref(merged.toString(), null, "Party Favors"),
            ref(laranite.getId().toString(), null, null));

    assertThat(response.results())
        .extracting(Result::status)
        .containsExactly(Status.RESOLVED, Status.RESOLVED);
    assertThat(response.results().get(0).ref().bt()).isEqualTo(fireworks.getId().toString());
    assertThat(response.results().get(0).ref().name()).isEqualTo("Fireworks");
    assertThat(response.results().get(1).ref().bt()).isEqualTo(laranite.getId().toString());
  }

  @Test
  void theIdOfAMaterialMergedIntoAHiddenOneStaysUnmatched() {
    Material hidden = material("Hidden Ore", false);
    UUID merged = UUID.randomUUID();
    when(materialRepository.findAll()).thenReturn(List.of(hidden));
    when(materialRepository.findLocalIdRedirects(List.of(merged)))
        .thenReturn(Map.of(merged, hidden.getId()));

    Result result = only(resolve(ExchangeCatalogKind.MATERIAL, ref(merged.toString(), null, null)));

    assertThat(result.status()).isEqualTo(Status.UNMATCHED);
  }

  @Test
  void aShipP4kGuidResolvesBeforeTheName() {
    ShipType titan = shipType("Avenger Titan", "AEGS_Avenger_Titan");
    titan.setP4kUuid(UUID.randomUUID());
    ShipType other = shipType("Cutlass Black", null);
    when(shipTypeRepository.findAll()).thenReturn(List.of(titan, other));

    Result result =
        only(
            resolve(
                ExchangeCatalogKind.SHIP_TYPE,
                new ExchangeItemRef(
                    null,
                    null,
                    null,
                    titan.getP4kUuid(),
                    null,
                    null,
                    null,
                    "Cutlass Black",
                    null)));

    assertThat(result.ref().bt()).isEqualTo(titan.getId().toString());
  }

  @Test
  void anRsiNameResolvesAShipTypeByTheStoreNameOfItsRsiIdentityIgnoringCase() {
    ShipType assault = shipType("Drake Ironclad Assault", "DRAK_Ironclad_Assault");
    ShipType ironclad = shipType("Drake Ironclad", "DRAK_Ironclad");
    when(shipTypeRepository.findAll()).thenReturn(List.of(assault, ironclad));
    when(shipTypeRepository.findByRsiStoreNames(List.of("ironclad assault")))
        .thenReturn(List.of(new RsiStoreNameMatch("ironclad assault", assault)));

    Result result = only(resolve(ExchangeCatalogKind.SHIP_TYPE, rsiRef(null, "IRONCLAD Assault")));

    assertThat(result.status()).isEqualTo(Status.RESOLVED);
    assertThat(result.ref().bt()).isEqualTo(assault.getId().toString());
  }

  @Test
  void aStoreNameTwoShipTypesHoldAnswersAmbiguousWithBoth() {
    ShipType first = shipType("Anvil F7C Hornet", "ANVL_Hornet_F7C");
    ShipType second = shipType("Anvil F7C Hornet Mk I", "ANVL_Hornet_F7C_Mk1");
    when(shipTypeRepository.findAll()).thenReturn(List.of(first, second));
    when(shipTypeRepository.findByRsiStoreNames(List.of("f7c hornet")))
        .thenReturn(
            List.of(
                new RsiStoreNameMatch("f7c hornet", first),
                new RsiStoreNameMatch("f7c hornet", second)));

    Result result = only(resolve(ExchangeCatalogKind.SHIP_TYPE, rsiRef(null, "F7C Hornet")));

    assertThat(result.status()).isEqualTo(Status.AMBIGUOUS);
    assertThat(result.candidates())
        .extracting("bt")
        .containsExactlyInAnyOrder(first.getId().toString(), second.getId().toString());
  }

  @Test
  void aRetiredShipTypeNeverMakesTheStoreNameOfALiveOneAmbiguous() {
    ShipType live = shipType("Drake Cutlass Black", "DRAK_Cutlass_Black");
    ShipType retired = shipType("Drake Cutlass Black", "DRAK_Cutlass_Black_Old");
    retired.setP4kDeletedAt(Instant.now());
    when(shipTypeRepository.findAll()).thenReturn(List.of(live, retired));
    when(shipTypeRepository.findByRsiStoreNames(List.of("cutlass black", "cutlass classic")))
        .thenReturn(
            List.of(
                new RsiStoreNameMatch("cutlass black", retired),
                new RsiStoreNameMatch("cutlass black", live),
                new RsiStoreNameMatch("cutlass classic", retired)));

    ExchangeResolveResponse response =
        resolve(
            ExchangeCatalogKind.SHIP_TYPE,
            rsiRef(null, "Cutlass Black"),
            rsiRef(null, "Cutlass Classic"));

    assertThat(response.results())
        .extracting(Result::status)
        .containsExactly(Status.RESOLVED, Status.RESOLVED);
    assertThat(response.results().get(0).ref().bt()).isEqualTo(live.getId().toString());
    assertThat(response.results().get(1).ref().bt()).isEqualTo(retired.getId().toString());
  }

  @Test
  void aNameKeyWinsBeforeAnRsiNameAndAnUnknownOneFallsThroughToIt() {
    ShipType byKey = shipType("Drake Cutlass Black", "DRAK_Cutlass_Black");
    byKey.setNameKey("vehicle_NameDRAK_Cutlass_Black");
    ShipType byStoreName = shipType("Drake Cutlass Red", "DRAK_Cutlass_Red");
    when(shipTypeRepository.findAll()).thenReturn(List.of(byKey, byStoreName));
    when(shipTypeRepository.findByRsiStoreNames(List.of("cutlass red")))
        .thenReturn(List.of(new RsiStoreNameMatch("cutlass red", byStoreName)));

    ExchangeResolveResponse response =
        resolve(
            ExchangeCatalogKind.SHIP_TYPE,
            rsiRef("vehicle_NameDRAK_Cutlass_Black", "Cutlass Red"),
            rsiRef("vehicle_NameDRAK_No_Such_Ship", "Cutlass Red"));

    assertThat(response.results())
        .extracting(r -> r.ref().bt())
        .containsExactly(byKey.getId().toString(), byStoreName.getId().toString());
    assertThat(response.warnings()).isNull();
  }

  @Test
  void anRsiNameIsIgnoredOutsideShipTypes() {
    Result result = only(resolve(ExchangeCatalogKind.ITEM, rsiRef(null, "Cutlass Black")));

    assertThat(result.status()).isEqualTo(Status.UNMATCHED);
    verifyNoInteractions(gameItemRepository, shipTypeRepository);
  }

  @Test
  void aShipChangeSetTakesTheShipTypeItNamesByAnRsiName() {
    ShipType assault = shipType("Drake Ironclad Assault", "DRAK_Ironclad_Assault");
    when(shipTypeRepository.findAll()).thenReturn(List.of(assault));
    when(shipTypeRepository.findByRsiStoreNames(List.of("ironclad assault")))
        .thenReturn(List.of(new RsiStoreNameMatch("ironclad assault", assault)));

    Map<Integer, ExchangeShipTypeResolution.Match> matches =
        new ExchangeShipTypeResolution(service).resolve(List.of(rsiRef(null, "Ironclad Assault")));

    assertThat(matches.get(0).shipTypeId()).isEqualTo(assault.getId());
    assertThat(matches.get(0).result()).isNull();
  }

  @Test
  void everyReferenceIsCountedByKindAndStatus() {
    products("arclight pistol", "Arclight Pistol");

    resolve(
        ExchangeCatalogKind.BLUEPRINT,
        ref("arclight pistol", null, null),
        ref(null, null, "Qqqq Zzzz Wwww"));

    assertThat(count("blueprint", "resolved")).isEqualTo(1.0);
    assertThat(count("blueprint", "unmatched")).isEqualTo(1.0);
    assertThat(count("ship_type", "ambiguous")).isZero();
  }

  /**
   * Stubs the master products from alternating keys and names; a trailing key without a name is
   * ignored.
   *
   * @param keysAndNames key, name, key, name, …
   */
  private void products(@NotNull String... keysAndNames) {
    List<ResolvedProduct> products = new ArrayList<>();
    for (int i = 0; i + 1 < keysAndNames.length; i += 2) {
      products.add(new ResolvedProduct(keysAndNames[i], keysAndNames[i + 1], null));
    }
    Map<String, List<ResolvedProduct>> byName = new LinkedHashMap<>();
    for (ResolvedProduct p : products) {
      byName
          .computeIfAbsent(
              new BlueprintNameNormalizer().normalize(p.productName()), _ -> new ArrayList<>())
          .add(p);
    }
    lenient().when(blueprintProductService.productsByNameKey()).thenReturn(byName);
  }

  /**
   * Resolves references of one kind.
   *
   * @param kind the kind
   * @param refs the references
   * @return the response
   */
  private @NotNull ExchangeResolveResponse resolve(
      @NotNull ExchangeCatalogKind kind, @NotNull ExchangeItemRef... refs) {
    return service.resolve(new ExchangeResolveRequest(kind, List.of(refs)));
  }

  /**
   * Builds a reference from its own key, record name and name.
   *
   * @param bt the own key, or {@code null}
   * @param scRecord the record name, or {@code null}
   * @param name the name, or {@code null}
   * @return the reference
   */
  private static @NotNull ExchangeItemRef ref(
      @Nullable String bt, @Nullable String scRecord, @Nullable String name) {
    return new ExchangeItemRef(null, bt, scRecord, null, null, null, null, name, null);
  }

  /**
   * Builds a reference from a name key and an RSI store name.
   *
   * @param locKey the name key, or {@code null}
   * @param rsiName the store name
   * @return the reference
   */
  private static @NotNull ExchangeItemRef rsiRef(@Nullable String locKey, @NotNull String rsiName) {
    return new ExchangeItemRef(null, null, null, null, null, locKey, rsiName, null, null);
  }

  /**
   * Builds an item key row with a fresh id and no GUID, UEX id or name key.
   *
   * @param name the name
   * @param className the class name, or {@code null}
   * @param retired whether the P4K retired the item
   * @return the row
   */
  private static @NotNull ExchangeItemKeyRow itemRow(
      @NotNull String name, @Nullable String className, boolean retired) {
    return new ExchangeItemKeyRow(
        UUID.randomUUID(), name, className, null, null, null, null, retired);
  }

  /**
   * Returns the single result of a response.
   *
   * @param response the response
   * @return the result
   */
  private static @NotNull Result only(@NotNull ExchangeResolveResponse response) {
    assertThat(response.results()).hasSize(1);
    return response.results().getFirst();
  }

  /**
   * Builds a raw material with an id.
   *
   * @param name the name
   * @param visible whether it is visible
   * @return the material
   */
  private static @NotNull Material material(@NotNull String name, boolean visible) {
    Material material = new Material();
    material.setId(UUID.randomUUID());
    material.setName(name);
    material.setType(MaterialType.RAW);
    material.setIsVisible(visible);
    return material;
  }

  /**
   * Builds a ship type with an id.
   *
   * @param name the name
   * @param className the class name, or {@code null}
   * @return the ship type
   */
  private static @NotNull ShipType shipType(@NotNull String name, @Nullable String className) {
    ShipType ship = new ShipType();
    ship.setId(UUID.randomUUID());
    ship.setName(name);
    ship.setClassName(className);
    return ship;
  }

  /**
   * Builds a class-name projection row.
   *
   * @param className the class name
   * @param id the ship type id it resolves to
   * @return the row
   */
  private static @NotNull ClassNameKeyRef classRef(@NotNull String className, @NotNull UUID id) {
    return new ClassNameKeyRef() {
      @Override
      public String getClassName() {
        return className;
      }

      @Override
      public UUID getId() {
        return id;
      }
    };
  }

  /**
   * Builds an external alias.
   *
   * @param externalName the external name
   * @param target the material it names
   * @return the alias
   */
  private static @NotNull MaterialExternalAlias alias(
      @NotNull String externalName, @NotNull Material target) {
    MaterialExternalAlias alias = new MaterialExternalAlias();
    alias.setExternalName(externalName);
    alias.setMaterial(target);
    return alias;
  }

  /**
   * Reads the resolution counter.
   *
   * @param kind the kind tag
   * @param status the status tag
   * @return the count
   */
  private double count(@NotNull String kind, @NotNull String status) {
    return meterRegistry
        .get(ExchangeMetricNames.EXCHANGE_RESOLVE_REFS)
        .tag(MetricNames.TAG_KIND, kind)
        .tag(MetricNames.TAG_STATUS, status)
        .counter()
        .count();
  }
}
