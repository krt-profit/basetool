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

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import de.greluc.krt.profit.basetool.backend.audit.api.AuditRecorder;
import de.greluc.krt.profit.basetool.backend.audit.api.CatalogueAuditEventType;
import de.greluc.krt.profit.basetool.backend.catalogue.api.GameItem;
import de.greluc.krt.profit.basetool.backend.catalogue.api.GameItemKind;
import de.greluc.krt.profit.basetool.backend.catalogue.api.GameItemRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.api.GameItemSourceSystem;
import de.greluc.krt.profit.basetool.backend.catalogue.api.GameItemStatRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.api.GameItemWeaponModeRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.api.Manufacturer;
import de.greluc.krt.profit.basetool.backend.catalogue.api.Terminal;
import de.greluc.krt.profit.basetool.backend.platform.api.LockWaitBound;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

/** Verifies bounded price reads and collision choices through the real reconciliation service. */
@ExtendWith(MockitoExtension.class)
class ItemReconciliationServiceTest {
  @Mock private GameItemRepository items;
  @Mock private GameItemRedirectRepository redirects;
  @Mock private CatalogueItemReassignmentRepository recipes;
  @Mock private P4kLoadoutValueReconciler loadoutValues;
  @Mock private GameItemPriceRepository prices;
  @Mock private GameItemStatRepository stats;
  @Mock private GameItemWeaponModeRepository weaponModes;
  @Mock private SyncReportService reports;
  @Mock private P4kMergeConflictRecorder p4kConflicts;
  @Mock private AuditRecorder auditRecorder;
  @Mock private ItemSelectabilityAnnouncer selectability;
  @Mock private LockWaitBound waitBound;

  @Test
  void differentP4kGuidsAreNeverMergedButGoToTheP4kReview() {
    GameItem retired = item(GameItemSourceSystem.UEX_ONLY);
    retired.setUexItemId(91);
    retired.setP4kUuid(UUID.randomUUID());
    GameItem canonical = item(GameItemSourceSystem.WIKI_ONLY);
    canonical.setExternalUuid(UUID.randomUUID());
    canonical.setP4kUuid(UUID.randomUUID());
    when(items.lockReconciliationRows(any())).thenReturn(List.of(retired, canonical));
    UUID runId = UUID.randomUUID();

    assertThat(service().mergeExisting(canonical, retired.getId(), runId, sameItem())).isNull();

    verify(p4kConflicts).record(retired, retired.getP4kUuid(), canonical, canonical.getP4kUuid());
    verify(reports)
        .logScwikiEvent(
            eq(runId),
            eq(SyncEventType.SOURCE_IDENTITY_CONFLICT),
            eq("game_item"),
            eq(canonical.getExternalUuid()),
            eq("Same Item"),
            any());
    verify(items, never()).saveAndFlush(any());
    verify(items, never()).delete(any());
    verifyNoInteractions(redirects, prices, stats, recipes);
    assertThat(retired.getUexItemId()).isEqualTo(91);
    assertThat(canonical.getUexItemId()).isNull();
  }

  @Test
  void aP4kGuidOnlyTheRetiredRowHoldsMovesOntoTheSurvivor() {
    GameItem retired = item(GameItemSourceSystem.UEX_ONLY);
    retired.setUexItemId(91);
    UUID guid = UUID.randomUUID();
    UUID seenRun = UUID.randomUUID();
    Instant synced = Instant.parse("2026-11-01T10:00:00Z");
    retired.setP4kUuid(guid);
    retired.setNameKey("item_NameSameItem");
    retired.setNameDe("Gleicher Gegenstand");
    retired.setP4kSyncedAt(synced);
    retired.setP4kSeenRunId(seenRun);
    GameItem canonical = item(GameItemSourceSystem.WIKI_ONLY);
    canonical.setExternalUuid(UUID.randomUUID());
    when(items.lockReconciliationRows(any())).thenReturn(List.of(retired, canonical));
    List<UUID> retiredGuidAtFlush = new ArrayList<>();
    when(items.saveAndFlush(retired))
        .thenAnswer(_ -> {
          retiredGuidAtFlush.add(retired.getP4kUuid());
          assertThat(canonical.getP4kUuid()).isNull();
          return retired;
        });

    assertThat(service().mergeExisting(canonical, retired.getId(), UUID.randomUUID(), sameItem()))
        .isSameAs(canonical);

    assertThat(retiredGuidAtFlush).containsExactly((UUID) null);
    assertThat(canonical.getP4kUuid()).isEqualTo(guid);
    assertThat(canonical.getNameKey()).isEqualTo("item_NameSameItem");
    assertThat(canonical.getNameDe()).isEqualTo("Gleicher Gegenstand");
    assertThat(retired.getNameDe()).isNull();
    assertThat(canonical.getP4kSyncedAt()).isEqualTo(synced);
    assertThat(canonical.getP4kSeenRunId()).isEqualTo(seenRun);
    verifyNoInteractions(p4kConflicts);
  }

  @Test
  void theP4kValuesOfTheRetiredRowMoveAndLeadTheSurvivor() {
    GameItem retired = item(GameItemSourceSystem.UEX_ONLY);
    retired.setUexItemId(91);
    retired.setP4kUuid(UUID.randomUUID());
    retired.setP4kName("Same Item P4K");
    retired.setP4kType("Shield");
    retired.setP4kSize(2);
    retired.setP4kGradeRaw(3);
    GameItem canonical = item(GameItemSourceSystem.WIKI_ONLY);
    canonical.setExternalUuid(UUID.randomUUID());
    canonical.setSizeClass(3);
    canonical.setGrade("A");
    when(items.lockReconciliationRows(any())).thenReturn(List.of(retired, canonical));

    assertThat(service().mergeExisting(canonical, retired.getId(), UUID.randomUUID(), sameItem()))
        .isSameAs(canonical);

    assertThat(retired.getP4kName()).isNull();
    assertThat(retired.getP4kGradeRaw()).isNull();
    assertThat(canonical.getP4kName()).isEqualTo("Same Item P4K");
    assertThat(canonical.getName()).isEqualTo("Same Item P4K");
    assertThat(canonical.getP4kGradeRaw()).isEqualTo(3);
    assertThat(canonical.getSizeClass()).isEqualTo(2);
    assertThat(canonical.getGrade()).isEqualTo("C");
  }

  @Test
  void aSurvivorWithAP4kNameKeepsIt() {
    GameItem retired = item(GameItemSourceSystem.UEX_ONLY);
    retired.setUexItemId(91);
    retired.setName("Same Item");
    GameItem canonical = item(GameItemSourceSystem.BOTH);
    canonical.setExternalUuid(UUID.randomUUID());
    canonical.setP4kUuid(UUID.randomUUID());
    canonical.setName("SAME item");
    canonical.setP4kName("SAME item");
    when(items.lockReconciliationRows(any())).thenReturn(List.of(retired, canonical));

    assertThat(service().mergeExisting(canonical, retired.getId(), UUID.randomUUID(), sameItem()))
        .isSameAs(canonical);

    assertThat(canonical.getName()).isEqualTo("SAME item");
    assertThat(canonical.getUexName()).isEqualTo("Same Item");
    assertThat(canonical.getUexItemId()).isEqualTo(91);
  }

  @Test
  void aSurvivorWithoutP4kGuidTakesTheUexName() {
    GameItem retired = item(GameItemSourceSystem.UEX_ONLY);
    retired.setUexItemId(91);
    GameItem canonical = item(GameItemSourceSystem.WIKI_ONLY);
    canonical.setExternalUuid(UUID.randomUUID());
    canonical.setName("SAME item");
    when(items.lockReconciliationRows(any())).thenReturn(List.of(retired, canonical));

    service().mergeExisting(canonical, retired.getId(), UUID.randomUUID(), sameItem());

    assertThat(canonical.getName()).isEqualTo("Same Item");
  }

  @Test
  void manyPricePairsAreLoadedInTwoReadsAndKeepTheirNewestValues() {
    GameItem retired = item(GameItemSourceSystem.UEX_ONLY);
    retired.setUexItemId(91);
    GameItem canonical = item(GameItemSourceSystem.WIKI_ONLY);
    canonical.setExternalUuid(UUID.randomUUID());
    when(items.lockReconciliationRows(any())).thenReturn(List.of(retired, canonical));
    when(redirects.snapshot(retired.getId(), canonical.getId())).thenReturn("{}");
    List<GameItemPrice> source = new ArrayList<>();
    List<GameItemPrice> target = new ArrayList<>();
    for (int index = 0; index < 20; index++) {
      Terminal terminal = new Terminal();
      terminal.setId(UUID.randomUUID());
      source.add(price(retired, terminal, 11, 20));
      if (index < 10) {
        target.add(price(canonical, terminal, 22, 10));
      }
    }
    when(prices.findByGameItemId(retired.getId())).thenReturn(source);
    when(prices.findByGameItemId(canonical.getId())).thenReturn(target);
    assertThat(service().mergeExisting(canonical, retired.getId(), UUID.randomUUID(), sameItem()))
        .isSameAs(canonical);

    verify(prices).findByGameItemId(retired.getId());
    verify(prices).findByGameItemId(canonical.getId());
    verify(prices, never()).findByGameItemIdAndTerminalId(any(), any());
    assertThat(target).allSatisfy(price -> assertThat(price.getPriceBuy()).isEqualTo(11d));
    assertThat(source.subList(10, 20))
        .allSatisfy(price -> assertThat(price.getGameItem()).isSameAs(canonical));
  }

  @Test
  void aUexTwinKeepsTheTargetsListingAndPriceAndLeavesItsUexIdOnTheRedirect() {
    GameItem twin = item(GameItemSourceSystem.UEX_ONLY);
    twin.setUexItemId(92);
    GameItem target = item(GameItemSourceSystem.BOTH);
    target.setExternalUuid(UUID.randomUUID());
    target.setUexItemId(91);
    when(items.lockReconciliationRows(any())).thenReturn(List.of(twin, target));
    when(redirects.snapshot(twin.getId(), target.getId())).thenReturn("{}");
    when(recipes.blueprints(twin.getId(), target.getId())).thenReturn(2);
    Terminal shared = new Terminal();
    shared.setId(UUID.randomUUID());
    Terminal twinOnly = new Terminal();
    twinOnly.setId(UUID.randomUUID());
    GameItemPrice own = price(target, shared, 10, 1);
    GameItemPrice newer = price(twin, shared, 99, 9);
    GameItemPrice moved = price(twin, twinOnly, 30, 3);
    when(prices.findByGameItemId(target.getId())).thenReturn(List.of(own));
    when(prices.findByGameItemId(twin.getId())).thenReturn(List.of(newer, moved));
    UUID runId = UUID.randomUUID();

    assertThat(
            service()
                .mergeUexTwin(pair(twin, target, UexItemTwinRule.GAME_UUID), census(91, 92), runId))
        .isTrue();

    assertThat(own.getPriceBuy()).isEqualTo(10d);
    verify(prices).delete(newer);
    assertThat(moved.getGameItem()).isSameAs(target);
    assertThat(target.getUexItemId()).isEqualTo(91);
    ArgumentCaptor<GameItemRedirect> redirect = ArgumentCaptor.forClass(GameItemRedirect.class);
    verify(redirects).saveAndFlush(redirect.capture());
    assertThat(redirect.getValue().getId()).isEqualTo(twin.getId());
    assertThat(redirect.getValue().getUexItemId()).isEqualTo(92);
    verify(recipes).defaultMounts(twin.getId(), target.getId());
    verify(recipes).perkRewards(twin.getId(), target.getId());
    verify(loadoutValues).reassign(twin.getId(), target.getId());
    verify(items).delete(twin);
    verify(reports)
        .logUexEvent(
            eq(runId),
            eq(SyncEventType.SOURCE_RECORDS_MERGED),
            eq("game_item"),
            eq(target.getExternalUuid()),
            eq("Same Item"),
            contains("rule=GAME_UUID"));
    ArgumentCaptor<CharSequence> details = ArgumentCaptor.forClass(CharSequence.class);
    verify(auditRecorder)
        .record(
            eq(CatalogueAuditEventType.CATALOGUE_ITEM_MERGED),
            eq(target.getId()),
            eq("Same Item"),
            isNull(),
            details.capture());
    assertThat(details.getValue().toString())
        .contains(
            "retiredItem=" + twin.getId(),
            "uexItemId=92",
            "listed=true",
            "takeover=false",
            "references=2");
  }

  @Test
  void anUnlistedTwinHandsNoListingOverAndLeavesItsDeadUexIdOnTheRedirect() {
    GameItem twin = item(GameItemSourceSystem.UEX_ONLY);
    twin.setUexItemId(92);
    twin.setUexDeletedAt(Instant.parse("2026-11-20T03:00:00Z"));
    GameItem target = item(GameItemSourceSystem.P4K);
    target.setP4kUuid(UUID.randomUUID());
    when(items.lockReconciliationRows(any())).thenReturn(List.of(twin, target));
    when(redirects.snapshot(twin.getId(), target.getId())).thenReturn("{}");
    UUID runId = UUID.randomUUID();

    assertThat(
            service()
                .mergeUexTwin(pair(twin, target, UexItemTwinRule.UNIQUE_NAME), census(91), runId))
        .isTrue();

    assertThat(target.getUexItemId()).isNull();
    verify(items, never()).saveAndFlush(twin);
    ArgumentCaptor<GameItemRedirect> redirect = ArgumentCaptor.forClass(GameItemRedirect.class);
    verify(redirects).saveAndFlush(redirect.capture());
    assertThat(redirect.getValue().getId()).isEqualTo(twin.getId());
    assertThat(redirect.getValue().getUexItemId()).isEqualTo(92);
    verify(items).delete(twin);
    verify(reports)
        .logUexEvent(
            eq(runId),
            eq(SyncEventType.SOURCE_RECORDS_MERGED),
            eq("game_item"),
            isNull(),
            eq("Same Item"),
            contains("listed=false;takeover=false"));
    ArgumentCaptor<CharSequence> details = ArgumentCaptor.forClass(CharSequence.class);
    verify(auditRecorder)
        .record(
            eq(CatalogueAuditEventType.CATALOGUE_ITEM_MERGED),
            eq(target.getId()),
            eq("Same Item"),
            isNull(),
            details.capture());
    assertThat(details.getValue().toString())
        .contains("rule=UNIQUE_NAME", "uexItemId=92", "listed=false", "takeover=false");
  }

  @Test
  void aGameRowWithoutAUexListingTakesTheTwinsListingAndItsNewerPrice() {
    GameItem twin = item(GameItemSourceSystem.UEX_ONLY);
    twin.setUexItemId(92);
    twin.setUexName("Same Item");
    twin.setUexSlug("same-item");
    GameItem target = item(GameItemSourceSystem.WIKI_ONLY);
    target.setExternalUuid(UUID.randomUUID());
    target.setP4kUuid(target.getExternalUuid());
    when(items.lockReconciliationRows(any())).thenReturn(List.of(twin, target));
    when(redirects.snapshot(twin.getId(), target.getId())).thenReturn("{}");
    List<Integer> twinUexIdAtFlush = new ArrayList<>();
    when(items.saveAndFlush(twin))
        .thenAnswer(_ -> {
          twinUexIdAtFlush.add(twin.getUexItemId());
          assertThat(target.getUexItemId()).isNull();
          return twin;
        });
    Terminal shared = new Terminal();
    shared.setId(UUID.randomUUID());
    GameItemPrice stale = price(target, shared, 10, 1);
    GameItemPrice newer = price(twin, shared, 99, 9);
    when(prices.findByGameItemId(target.getId())).thenReturn(List.of(stale));
    when(prices.findByGameItemId(twin.getId())).thenReturn(List.of(newer));
    UUID runId = UUID.randomUUID();

    assertThat(
            service()
                .mergeUexTwin(pair(twin, target, UexItemTwinRule.GAME_UUID), census(92), runId))
        .isTrue();

    assertThat(twinUexIdAtFlush).containsExactly((Integer) null);
    assertThat(target.getUexItemId()).isEqualTo(92);
    assertThat(target.getUexSlug()).isEqualTo("same-item");
    assertThat(target.getSourceSystems()).isEqualTo(GameItemSourceSystem.BOTH);
    assertThat(stale.getPriceBuy()).isEqualTo(99d);
    ArgumentCaptor<GameItemRedirect> redirect = ArgumentCaptor.forClass(GameItemRedirect.class);
    verify(redirects).saveAndFlush(redirect.capture());
    assertThat(redirect.getValue().getUexItemId()).isNull();
    verify(items).delete(twin);
    verify(reports)
        .logUexEvent(
            eq(runId),
            eq(SyncEventType.SOURCE_RECORDS_MERGED),
            eq("game_item"),
            eq(target.getExternalUuid()),
            eq("Same Item"),
            contains("takeover=true"));
    ArgumentCaptor<CharSequence> details = ArgumentCaptor.forClass(CharSequence.class);
    verify(auditRecorder)
        .record(
            eq(CatalogueAuditEventType.CATALOGUE_ITEM_MERGED),
            eq(target.getId()),
            eq("Same Item"),
            isNull(),
            details.capture());
    assertThat(details.getValue().toString())
        .contains("rule=GAME_UUID", "uexItemId=92", "takeover=true");
  }

  @Test
  void aGameRowWhoseListingLeftUexTakesTheTwinsAndKeepsItsOwnOnTheRedirect() {
    GameItem twin = item(GameItemSourceSystem.UEX_ONLY);
    twin.setUexItemId(92);
    GameItem target = item(GameItemSourceSystem.P4K);
    target.setP4kUuid(UUID.randomUUID());
    target.setUexItemId(91);
    target.setUexDeletedAt(Instant.parse("2026-11-20T03:00:00Z"));
    when(items.lockReconciliationRows(any())).thenReturn(List.of(twin, target));
    when(redirects.snapshot(twin.getId(), target.getId())).thenReturn("{}");

    assertThat(
            service()
                .mergeUexTwin(
                    pair(twin, target, UexItemTwinRule.UNIQUE_NAME), census(92), UUID.randomUUID()))
        .isTrue();

    assertThat(target.getUexItemId()).isEqualTo(92);
    assertThat(target.getUexDeletedAt()).isNull();
    ArgumentCaptor<GameItemRedirect> redirect = ArgumentCaptor.forClass(GameItemRedirect.class);
    verify(redirects).saveAndFlush(redirect.capture());
    assertThat(redirect.getValue().getId()).isEqualTo(twin.getId());
    assertThat(redirect.getValue().getUexItemId()).isEqualTo(91);
    verify(items).delete(twin);
  }

  @Test
  void aNameRuleTwinWhoseKindContradictsTheTargetIsNotMerged() {
    GameItem twin = item(GameItemSourceSystem.UEX_ONLY);
    twin.setUexItemId(92);
    twin.setKind(GameItemKind.ARMOR);
    GameItem target = item(GameItemSourceSystem.P4K);
    target.setP4kUuid(UUID.randomUUID());
    target.setUexItemId(91);
    target.setKind(GameItemKind.WEAPON);
    when(items.lockReconciliationRows(any())).thenReturn(List.of(twin, target));

    assertThat(
            service()
                .mergeUexTwin(
                    pair(twin, target, UexItemTwinRule.UNIQUE_NAME),
                    census(91, 92),
                    UUID.randomUUID()))
        .isFalse();

    verify(items, never()).delete(any());
    verifyNoInteractions(redirects, prices, stats, recipes, auditRecorder);
  }

  @Test
  void aNameRuleTwinWhoseManufacturerContradictsAnUnlistedTargetIsNotMerged() {
    GameItem twin = item(GameItemSourceSystem.UEX_ONLY);
    twin.setUexItemId(92);
    twin.setManufacturer(manufacturer());
    GameItem target = item(GameItemSourceSystem.WIKI_ONLY);
    target.setExternalUuid(UUID.randomUUID());
    target.setP4kUuid(target.getExternalUuid());
    target.setManufacturer(manufacturer());
    when(items.lockReconciliationRows(any())).thenReturn(List.of(twin, target));

    assertThat(
            service()
                .mergeUexTwin(
                    pair(twin, target, UexItemTwinRule.UNIQUE_NAME), census(92), UUID.randomUUID()))
        .isFalse();

    assertThat(target.getUexItemId()).isNull();
    assertThat(twin.getUexItemId()).isEqualTo(92);
    verify(items, never()).saveAndFlush(any());
    verifyNoInteractions(redirects, prices, stats, recipes, auditRecorder);
  }

  @Test
  void aNameRuleTwinFiledAsClothingByAnotherMakerMergesIntoAnArmorRowWithAP4kManufacturer() {
    GameItem twin = item(GameItemSourceSystem.UEX_ONLY);
    twin.setUexItemId(92);
    twin.setKind(GameItemKind.CLOTHING);
    twin.setManufacturer(manufacturer());
    Manufacturer hardin = manufacturer();
    GameItem target = item(GameItemSourceSystem.P4K);
    target.setP4kUuid(UUID.randomUUID());
    target.setKind(GameItemKind.ARMOR);
    target.setManufacturer(hardin);
    target.setP4kManufacturer(hardin);
    when(items.lockReconciliationRows(any())).thenReturn(List.of(twin, target));
    when(redirects.snapshot(twin.getId(), target.getId())).thenReturn("{}");

    assertThat(
            service()
                .mergeUexTwin(
                    pair(twin, target, UexItemTwinRule.UNIQUE_NAME), census(92), UUID.randomUUID()))
        .isTrue();

    assertThat(target.getUexItemId()).isEqualTo(92);
    assertThat(target.getKind()).isEqualTo(GameItemKind.ARMOR);
    assertThat(target.getManufacturer()).isSameAs(hardin);
    verify(items).delete(twin);
  }

  @Test
  void aTwinWhoseListingGivesASourcelessGameRowASource_announcesTheGameRow() {
    GameItem twin = item(GameItemSourceSystem.UEX_ONLY);
    twin.setUexItemId(92);
    GameItem target = item(GameItemSourceSystem.WIKI_ONLY);
    target.setExternalUuid(UUID.randomUUID());
    target.setScwikiDeletedAt(Instant.EPOCH);
    when(items.lockReconciliationRows(any())).thenReturn(List.of(twin, target));
    when(redirects.snapshot(twin.getId(), target.getId())).thenReturn("{}");

    assertThat(
            service()
                .mergeUexTwin(
                    pair(twin, target, UexItemTwinRule.GAME_UUID), census(92), UUID.randomUUID()))
        .isTrue();

    ArgumentCaptor<ItemSelectability> before = ArgumentCaptor.captor();
    verify(selectability).announceChanges(before.capture());
    assertThat(before.getValue().changed()).containsExactly(target.getId());
  }

  @Test
  void aTwinIsNotMergedIntoARowThatIsNoGameRow() {
    GameItem twin = item(GameItemSourceSystem.UEX_ONLY);
    twin.setUexItemId(92);
    GameItem target = item(GameItemSourceSystem.UEX_ONLY);
    target.setExternalUuid(UUID.randomUUID());
    when(items.lockReconciliationRows(any())).thenReturn(List.of(twin, target));

    assertThat(
            service()
                .mergeUexTwin(
                    pair(twin, target, UexItemTwinRule.GAME_UUID), census(92), UUID.randomUUID()))
        .isFalse();

    verifyNoInteractions(redirects, auditRecorder);
  }

  @Test
  void eachMerge_boundsItsLockWaits_beforeItTouchesTheItems() {
    GameItem retired = item(GameItemSourceSystem.UEX_ONLY);
    GameItem survivor = item(GameItemSourceSystem.WIKI_ONLY);
    when(items.lockReconciliationRows(any())).thenReturn(List.of());

    service().mergeExisting(survivor, retired.getId(), UUID.randomUUID(), sameItem());
    service().mergeReviewed(survivor, retired.getId(), sameItem());
    service()
        .mergeUexTwin(
            pair(retired, survivor, UexItemTwinRule.GAME_UUID), census(92), UUID.randomUUID());

    InOrder order = inOrder(waitBound, items);
    for (int merge = 0; merge < 3; merge++) {
      order.verify(waitBound).untilTransactionEnds(Duration.ofMillis(500));
      order.verify(items).lockReconciliationRows(any());
    }
  }

  private ItemReconciliationService service() {
    return new ItemReconciliationService(
        items,
        redirects,
        recipes,
        loadoutValues,
        prices,
        stats,
        weaponModes,
        List.of(),
        reports,
        p4kConflicts,
        auditRecorder,
        selectability,
        waitBound);
  }

  private static ItemReconciliationService.WikiIdentity sameItem() {
    return new ItemReconciliationService.WikiIdentity(
        "Same Item", GameItemKind.GENERIC, null, null);
  }

  private static UexItemTwins.Twin pair(GameItem twin, GameItem target, UexItemTwinRule rule) {
    return new UexItemTwins.Twin(twin.getId(), target.getId(), rule);
  }

  private static UexIdentityCensus census(Integer... listed) {
    return UexIdentityCensus.of(List.of(listed), id -> id, _ -> null, _ -> null, true);
  }

  private static Manufacturer manufacturer() {
    Manufacturer manufacturer = new Manufacturer();
    manufacturer.setId(UUID.randomUUID());
    return manufacturer;
  }

  private static GameItem item(GameItemSourceSystem source) {
    GameItem item = new GameItem();
    item.setId(UUID.randomUUID());
    item.setName("Same Item");
    item.setSourceSystems(source);
    return item;
  }

  private static GameItemPrice price(
      GameItem item, Terminal terminal, double value, long modified) {
    GameItemPrice price = new GameItemPrice();
    price.setId(UUID.randomUUID());
    price.setGameItem(item);
    price.setTerminal(terminal);
    price.setPriceBuy(value);
    price.setDateModified(modified);
    return price;
  }
}
