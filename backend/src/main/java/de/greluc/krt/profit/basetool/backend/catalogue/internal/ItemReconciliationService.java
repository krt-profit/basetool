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
import de.greluc.krt.profit.basetool.backend.audit.api.AuditRecorder;
import de.greluc.krt.profit.basetool.backend.audit.api.CatalogueAuditEventType;
import de.greluc.krt.profit.basetool.backend.catalogue.api.BlueprintStatProperty;
import de.greluc.krt.profit.basetool.backend.catalogue.api.GameItem;
import de.greluc.krt.profit.basetool.backend.catalogue.api.GameItemKind;
import de.greluc.krt.profit.basetool.backend.catalogue.api.GameItemReassignmentParticipant;
import de.greluc.krt.profit.basetool.backend.catalogue.api.GameItemRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.api.GameItemSourceSystem;
import de.greluc.krt.profit.basetool.backend.catalogue.api.GameItemStat;
import de.greluc.krt.profit.basetool.backend.catalogue.api.GameItemStatRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.api.GameItemStatSource;
import de.greluc.krt.profit.basetool.backend.catalogue.api.GameItemWeaponMode;
import de.greluc.krt.profit.basetool.backend.catalogue.api.GameItemWeaponModeRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.api.Manufacturer;
import de.greluc.krt.profit.basetool.backend.platform.api.LockWaitBound;
import java.time.Duration;
import java.time.Instant;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.BiPredicate;
import java.util.function.Function;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Unifies verified source duplicates while archiving both source snapshots and retaining local ids.
 *
 * <p>A merge holds both items while it waits for the rows that name them, and a write that holds
 * such a row can wait for one of the items. The merge gives way: each of its lock waits is bounded
 * until its transaction ends, and a caller without a user behind it tries again (REQ-DATA-034).
 */
@Service
@RequiredArgsConstructor
public class ItemReconciliationService {

  /**
   * How long a merge waits for one lock. It stays below PostgreSQL's {@code deadlock_timeout} of 1
   * s, so the merge ends before the server looks for a deadlock and picks a victim.
   */
  private static final Duration LOCK_WAIT = Duration.ofMillis(500);

  /** Orders prices by UEX's modification time, an unknown time first. */
  private static final Comparator<Long> MODIFIED = Comparator.nullsFirst(Long::compareTo);

  /** Orders prices by their last sync, an unknown time first. */
  private static final Comparator<Instant> SYNCED = Comparator.nullsFirst(Instant::compareTo);

  private final GameItemRepository items;
  private final GameItemRedirectRepository redirects;
  private final CatalogueItemReassignmentRepository recipes;
  private final P4kLoadoutValueReconciler loadoutValues;
  private final GameItemPriceRepository prices;
  private final GameItemStatRepository stats;
  private final GameItemWeaponModeRepository weaponModes;
  private final List<GameItemReassignmentParticipant> participants;
  private final SyncReportService reports;
  private final P4kMergeConflictRecorder p4kConflicts;
  private final AuditRecorder auditRecorder;
  private final ItemSelectabilityAnnouncer selectability;
  private final LockWaitBound waitBound;

  /**
   * Consolidates a uniquely matched uuid-less UEX row into an existing Wiki identity.
   *
   * <p>The merge respects P4K identity (REQ-P4K-007): rows with different P4K GUIDs stay apart and
   * go to the P4K review list; a GUID only the retired row holds moves onto the survivor.
   *
   * @param wikiItem managed Wiki item
   * @param uexItemId uuid-less source row's local id
   * @param runId source report run
   * @param incoming current Wiki facts that independently identify the candidate
   * @return the surviving managed item, or null when the candidate no longer qualifies
   */
  @Transactional(propagation = Propagation.MANDATORY)
  public @Nullable GameItem mergeExisting(
      @NotNull GameItem wikiItem,
      @NotNull UUID uexItemId,
      @NotNull UUID runId,
      @NotNull WikiIdentity incoming) {
    return merge(wikiItem, uexItemId, runId, incoming);
  }

  /**
   * Consolidates an administrator-confirmed UEX duplicate within the review transaction.
   *
   * @param wikiItem the surviving Wiki item
   * @param uexItemId the retiring UEX row
   * @param incoming the current Wiki identity used for revalidation
   * @return the survivor, or null when the candidate no longer qualifies
   */
  @Transactional(propagation = Propagation.MANDATORY)
  @Nullable
  GameItem mergeReviewed(
      @NotNull GameItem wikiItem, @NotNull UUID uexItemId, @NotNull WikiIdentity incoming) {
    return merge(wikiItem, uexItemId, null, incoming);
  }

  @Nullable
  private GameItem merge(
      @NotNull GameItem wikiItem,
      @NotNull UUID uexItemId,
      @Nullable UUID runId,
      @NotNull WikiIdentity incoming) {
    if (wikiItem.getId().equals(uexItemId)) {
      return null;
    }
    waitBound.untilTransactionEnds(LOCK_WAIT);
    List<GameItem> locked = items.lockReconciliationRows(List.of(wikiItem.getId(), uexItemId));
    GameItem source = lockedRow(locked, uexItemId);
    GameItem target = lockedRow(locked, wikiItem.getId());
    if (source == null || target == null || !compatible(source, target, incoming)) {
      return null;
    }
    Integer uexId = source.getUexItemId();
    if (uexId == null) {
      return null;
    }
    UUID retiredGuid = source.getP4kUuid();
    UUID survivorGuid = target.getP4kUuid();
    if (retiredGuid != null && survivorGuid != null && !retiredGuid.equals(survivorGuid)) {
      if (runId != null) {
        p4kConflicts.record(source, retiredGuid, target, survivorGuid);
        reports.logScwikiEvent(
            runId,
            SyncEventType.SOURCE_IDENTITY_CONFLICT,
            ExternalSyncReport.GAME_ITEM,
            target.getExternalUuid(),
            target.getName(),
            mergeDetails(uexItemId, target).flag("p4kGuidConflict").toString());
      }
      return null;
    }
    final String archive = redirects.snapshot(uexItemId, target.getId());
    final ItemSelectability before = ItemSelectability.of(target);
    final P4kItemParticipation moved =
        retiredGuid != null && survivorGuid == null
            ? P4kItemParticipation.detach(source, retiredGuid)
            : null;
    source.setUexItemId(null);
    items.saveAndFlush(source);
    copyUexColumns(source, target);
    if (moved != null) {
      moved.attachTo(target);
    }
    target.setUexItemId(uexId);
    items.saveAndFlush(target);
    retire(source, target, archive, null, ItemReconciliationService::isNewer);
    selectability.announceChanges(before);
    if (runId != null) {
      reports.logScwikiEvent(
          runId,
          SyncEventType.SOURCE_RECORDS_MERGED,
          ExternalSyncReport.GAME_ITEM,
          target.getExternalUuid(),
          target.getName(),
          mergeDetails(uexItemId, target).toString());
    }
    return target;
  }

  /**
   * Merges a UEX-only row without a game UUID into the game row of the same item (REQ-DATA-044)
   * inside the caller's transaction. A game row holding a live UEX listing of its own, or a twin
   * whose own listing left the fetch, keeps the game row's listing and its own price at a terminal
   * both rows list, and the twin's UEX item id stays on the redirect. A game row holding none takes
   * a live twin listing over, the newer price winning at a shared terminal, and the UEX item id it
   * held before, if any, stays on the redirect. Either way the UEX item sync never creates the twin
   * again.
   *
   * @param pair the twin, the game row and the evidence that both are the same item
   * @param census the complete UEX item fetch's identity census
   * @param runId the UEX item sync run that found the pair
   * @return whether the merge happened; {@code false} when a row is gone or no longer qualifies
   */
  @Transactional(propagation = Propagation.MANDATORY)
  public boolean mergeUexTwin(
      @NotNull UexItemTwins.Twin pair, @NotNull UexIdentityCensus census, @NotNull UUID runId) {
    UUID twinId = pair.twinId();
    UUID targetId = pair.targetId();
    if (twinId.equals(targetId)) {
      return false;
    }
    waitBound.untilTransactionEnds(LOCK_WAIT);
    List<GameItem> locked = items.lockReconciliationRows(List.of(twinId, targetId));
    GameItem twin = lockedRow(locked, twinId);
    GameItem target = lockedRow(locked, targetId);
    if (twin == null || target == null || !twinCompatible(twin, target, pair.rule())) {
      return false;
    }
    Integer twinUexId = twin.getUexItemId();
    boolean listed = UexItemTwins.holdsLiveListing(twin, census);
    boolean takeover = listed && !UexItemTwins.holdsLiveListing(target, census);
    String archive = redirects.snapshot(twinId, targetId);
    ItemSelectability before = ItemSelectability.of(target);
    int references =
        takeover
            ? takeOverListing(twin, target, archive)
            : retire(twin, target, archive, twinUexId, (_, _) -> false);
    selectability.announceChanges(before);
    reports.logUexEvent(
        runId,
        SyncEventType.SOURCE_RECORDS_MERGED,
        ExternalSyncReport.GAME_ITEM,
        target.getExternalUuid(),
        target.getName(),
        mergeDetails(twinId, target)
            .with("rule", pair.rule())
            .with("uexItemId", twinUexId)
            .with("listed", listed)
            .with("takeover", takeover)
            .toString());
    auditRecorder.record(
        CatalogueAuditEventType.CATALOGUE_ITEM_MERGED,
        targetId,
        target.getName(),
        null,
        AuditDetails.of("retiredItem", twinId)
            .with("rule", pair.rule())
            .with("uexItemId", twinUexId)
            .with("listed", listed)
            .with("takeover", takeover)
            .with("references", references));
    return true;
  }

  /**
   * Moves a twin's UEX listing onto a game row holding no live listing of its own and retires the
   * twin; the UEX item id the game row held before, if any, stays on the redirect.
   *
   * @param twin the locked twin
   * @param target the locked game row
   * @param archive both rows as JSON, taken before either changed
   * @return the number of rows whose item reference moved
   */
  private int takeOverListing(
      @NotNull GameItem twin, @NotNull GameItem target, @NotNull String archive) {
    final Integer listing = twin.getUexItemId();
    final Integer released = target.getUexItemId();
    twin.setUexItemId(null);
    items.saveAndFlush(twin);
    copyUexColumns(twin, target);
    target.setUexItemId(listing);
    items.saveAndFlush(target);
    return retire(twin, target, archive, released, ItemReconciliationService::isNewer);
  }

  /**
   * Picks a row out of the locked ones.
   *
   * @param locked the locked rows
   * @param id the row's id
   * @return the row, or {@code null} when it is gone
   */
  @Nullable
  private static GameItem lockedRow(@NotNull List<GameItem> locked, @NotNull UUID id) {
    return locked.stream().filter(row -> id.equals(row.getId())).findFirst().orElse(null);
  }

  /**
   * Revalidates a twin pair under the row locks: the twin is still a UEX-only row without a game
   * UUID, the target is a game row, and a name rule needs the twin's UEX facts to agree with the
   * game row's.
   *
   * @param twin the locked twin
   * @param target the locked game row
   * @param rule the evidence
   * @return whether the merge may proceed
   */
  private static boolean twinCompatible(
      @NotNull GameItem twin, @NotNull GameItem target, @NotNull UexItemTwinRule rule) {
    return UexItemTwins.isTwinCandidate(twin)
        && UexItemTwins.isGameRow(target)
        && (!rule.needsCompatibleFacts()
            || ItemIdentityCompatibility.matchesUexListing(
                target, twin.getKind(), twin.getManufacturer(), twin.getClassName()));
  }

  /**
   * Moves every reference, price and stat of a retired row onto the survivor, keeps the retired id
   * as a redirect and deletes the row.
   *
   * @param source the retired row
   * @param target the surviving row
   * @param archive both rows as JSON, taken before either changed
   * @param mergedUexItemId the UEX item id the merge leaves without a row, kept on the redirect, or
   *     {@code null}
   * @param sourcePriceWins whether a retired row's price replaces the survivor's at one terminal
   * @return the number of rows whose item reference moved
   */
  private int retire(
      @NotNull GameItem source,
      @NotNull GameItem target,
      @NotNull String archive,
      @Nullable Integer mergedUexItemId,
      @NotNull BiPredicate<GameItemPrice, GameItemPrice> sourcePriceWins) {
    UUID retiredId = source.getId();
    UUID survivorId = target.getId();
    int references = 0;
    for (GameItemReassignmentParticipant participant : participants) {
      references += participant.reassignGameItem(retiredId, survivorId);
    }
    references += recipes.blueprints(retiredId, survivorId);
    references += recipes.ingredients(retiredId, survivorId);
    references += recipes.loadoutPorts(retiredId, survivorId);
    references += recipes.itemLoadoutPorts(retiredId, survivorId);
    references += recipes.itemLoadoutTree(retiredId, survivorId);
    references += recipes.paints(retiredId, survivorId);
    references += recipes.shopItems(retiredId, survivorId);
    references += recipes.defaultMounts(retiredId, survivorId);
    references += recipes.fuelCapacity(retiredId, survivorId);
    references += recipes.miningLaser(retiredId, survivorId);
    references += loadoutValues.reassign(retiredId, survivorId);
    references += recipes.itemTags(retiredId, survivorId);
    references += recipes.itemPorts(retiredId, survivorId);
    references += recipes.itemFacts(retiredId, survivorId);
    references += recipes.perkRewards(retiredId, survivorId);
    movePrices(source, target, sourcePriceWins);
    moveStats(source, target);
    moveWeaponModes(source, target);
    redirects.repoint(retiredId, survivorId);
    GameItemRedirect redirect = new GameItemRedirect();
    redirect.setId(retiredId);
    redirect.setCanonicalItem(target);
    redirect.setRetiredSnapshot(archive);
    redirect.setUexItemId(mergedUexItemId);
    redirects.saveAndFlush(redirect);
    items.delete(source);
    items.flush();
    return references;
  }

  static boolean compatible(GameItem source, GameItem target, WikiIdentity incoming) {
    if (source.getExternalUuid() != null
        || source.getSourceSystems() != GameItemSourceSystem.UEX_ONLY
        || target.getExternalUuid() == null
        || target.getUexItemId() != null
        || !ItemIdentityCompatibility.matches(
            source, incoming.kind(), incoming.manufacturer(), incoming.className())
        || !ItemIdentityCompatibility.matches(
            source, target.getKind(), target.getManufacturer(), target.getClassName())) {
      return false;
    }
    String sourceName = source.getUexName() == null ? source.getName() : source.getUexName();
    String expectedName = UexIdentityCensus.nameKey(incoming.name());
    return expectedName != null && expectedName.equals(UexIdentityCensus.nameKey(sourceName));
  }

  /**
   * Current source facts used to validate a prefetched name candidate under the catalogue row
   * locks.
   *
   * @param name Wiki source display name
   * @param kind most-specific kind established by the source endpoint
   * @param manufacturer resolved Wiki source manufacturer
   * @param className engine class supplied by the current Wiki payload
   */
  public record WikiIdentity(
      @Nullable String name,
      @NotNull GameItemKind kind,
      @Nullable Manufacturer manufacturer,
      @Nullable String className) {}

  /**
   * Starts the details of a merge event: the retired and the surviving item.
   *
   * @param retiredId the retired row
   * @param survivor the surviving row
   * @return the details
   */
  @NotNull
  private static SyncReportDetails mergeDetails(
      @NotNull UUID retiredId, @NotNull GameItem survivor) {
    return SyncReportDetails.of("retiredItem", retiredId).with("survivorItem", survivor.getId());
  }

  private static void copyUexColumns(GameItem from, GameItem to) {
    to.setUexName(from.getUexName() == null ? from.getName() : from.getUexName());
    GameItemNamePrecedence.applyUexName(to, from.getName());
    GameItemManufacturerPrecedence.applyUexManufacturer(to, from.getManufacturer());
    to.setKind(GameItemKind.mergeMoreSpecific(to.getKind(), from.getKind()));
    to.setUexSlug(from.getUexSlug());
    to.setUexCategory(from.getUexCategory());
    to.setUexCompanyId(from.getUexCompanyId());
    to.setUexVehicleId(from.getUexVehicleId());
    to.setLinkedShipType(from.getLinkedShipType());
    to.setUexColor(from.getUexColor());
    to.setUexColor2(from.getUexColor2());
    to.setUexQuality(from.getUexQuality());
    to.setUexUrlStore(from.getUexUrlStore());
    to.setUexScreenshot(from.getUexScreenshot());
    to.setIsExclusivePledge(from.getIsExclusivePledge());
    to.setIsExclusiveSubscriber(from.getIsExclusiveSubscriber());
    to.setIsExclusiveConcierge(from.getIsExclusiveConcierge());
    to.setUexIsCommodity(from.getUexIsCommodity());
    to.setUexIsHarvestable(from.getUexIsHarvestable());
    to.setUexNotification(from.getUexNotification());
    to.setUexGameVersionSeen(from.getUexGameVersionSeen());
    to.setUexSyncedAt(from.getUexSyncedAt());
    to.setUexDeletedAt(from.getUexDeletedAt());
    if (to.getSourceSystems() == GameItemSourceSystem.WIKI_ONLY) {
      to.setSourceSystems(GameItemSourceSystem.BOTH);
    }
  }

  /**
   * Moves the retired row's prices onto the survivor, one price per terminal.
   *
   * @param from the retired row
   * @param to the surviving row
   * @param sourcePriceWins whether a retired row's price replaces the survivor's at one terminal
   */
  private void movePrices(
      GameItem from, GameItem to, BiPredicate<GameItemPrice, GameItemPrice> sourcePriceWins) {
    Map<UUID, GameItemPrice> targetPrices =
        prices.findByGameItemId(to.getId()).stream()
            .collect(Collectors.toMap(price -> price.getTerminal().getId(), Function.identity()));
    for (GameItemPrice source : prices.findByGameItemId(from.getId())) {
      GameItemPrice target = targetPrices.get(source.getTerminal().getId());
      if (target == null) {
        source.setGameItem(to);
        prices.save(source);
        targetPrices.put(source.getTerminal().getId(), source);
      } else {
        if (sourcePriceWins.test(source, target)) {
          target.setPriceBuy(source.getPriceBuy());
          target.setPriceSell(source.getPriceSell());
          target.setPriceRent(source.getPriceRent());
          target.setStatusBuy(source.getStatusBuy());
          target.setStatusSell(source.getStatusSell());
          target.setDateModified(source.getDateModified());
          target.setGameVersion(source.getGameVersion());
          target.setUexSyncedAt(source.getUexSyncedAt());
          prices.save(target);
        }
        prices.delete(source);
      }
    }
    prices.flush();
  }

  /**
   * Tells whether a retired row's price was modified at UEX after the survivor's, the later sync
   * deciding a tie.
   *
   * @param source the retired row's price
   * @param target the survivor's price at the same terminal
   * @return whether the retired row's price is newer
   */
  private static boolean isNewer(GameItemPrice source, GameItemPrice target) {
    int dateOrder = MODIFIED.compare(source.getDateModified(), target.getDateModified());
    return dateOrder > 0
        || (dateOrder == 0 && SYNCED.compare(source.getUexSyncedAt(), target.getUexSyncedAt()) > 0);
  }

  private void moveStats(GameItem from, GameItem to) {
    Map<BlueprintStatProperty, GameItemStat> targetStats =
        stats.findByGameItemId(to.getId()).stream()
            .collect(Collectors.toMap(GameItemStat::getProperty, Function.identity()));
    for (GameItemStat source : stats.findByGameItemId(from.getId())) {
      GameItemStat target = targetStats.get(source.getProperty());
      if (target != null) {
        if (source.getSource() == GameItemStatSource.P4K
            && target.getSource() != GameItemStatSource.P4K) {
          target.setBaseValue(source.getBaseValue());
          target.setSource(GameItemStatSource.P4K);
          target.setP4kValueOrigin(source.getP4kValueOrigin());
          stats.save(target);
        }
        stats.delete(source);
      } else {
        source.setGameItem(to);
        stats.save(source);
      }
    }
    stats.flush();
  }

  /**
   * Moves the retired row's fire modes onto the survivor when the survivor holds none; the
   * survivor's own list wins otherwise (REQ-P4K-030, ADR-0449).
   *
   * @param from the retired row
   * @param to the surviving row
   */
  private void moveWeaponModes(GameItem from, GameItem to) {
    List<GameItemWeaponMode> retired = weaponModes.findByGameItemIdOrderByPosition(from.getId());
    if (retired.isEmpty()) {
      return;
    }
    if (weaponModes.findByGameItemIdOrderByPosition(to.getId()).isEmpty()) {
      retired.forEach(mode -> mode.setGameItem(to));
      weaponModes.saveAll(retired);
    } else {
      weaponModes.deleteAll(retired);
    }
    weaponModes.flush();
  }
}
