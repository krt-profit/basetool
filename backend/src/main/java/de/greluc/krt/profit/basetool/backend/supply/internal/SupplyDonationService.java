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

package de.greluc.krt.profit.basetool.backend.supply.internal;

import de.greluc.krt.profit.basetool.backend.audit.api.AuditDetails;
import de.greluc.krt.profit.basetool.backend.audit.api.AuditRecorder;
import de.greluc.krt.profit.basetool.backend.audit.api.SupplyAuditEventType;
import de.greluc.krt.profit.basetool.backend.catalogue.api.GameItem;
import de.greluc.krt.profit.basetool.backend.catalogue.api.GameItemRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.api.Location;
import de.greluc.krt.profit.basetool.backend.catalogue.api.LocationRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.api.Material;
import de.greluc.krt.profit.basetool.backend.catalogue.api.MaterialRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.api.OfferedLocations;
import de.greluc.krt.profit.basetool.backend.catalogue.api.QuantityType;
import de.greluc.krt.profit.basetool.backend.catalogue.api.RetiredGameItemException;
import de.greluc.krt.profit.basetool.backend.catalogue.api.SelectableGameItems;
import de.greluc.krt.profit.basetool.backend.identity.api.User;
import de.greluc.krt.profit.basetool.backend.identity.api.UserRepository;
import de.greluc.krt.profit.basetool.backend.inventory.api.StockBookingReason;
import de.greluc.krt.profit.basetool.backend.inventory.api.StockCommands;
import de.greluc.krt.profit.basetool.backend.inventory.api.StockLot;
import de.greluc.krt.profit.basetool.backend.inventory.api.StockReads;
import de.greluc.krt.profit.basetool.backend.inventory.api.StockRow;
import de.greluc.krt.profit.basetool.backend.kernel.BadRequestException;
import de.greluc.krt.profit.basetool.backend.kernel.Entities;
import de.greluc.krt.profit.basetool.backend.kernel.OptimisticLock;
import de.greluc.krt.profit.basetool.backend.kernel.ScuAmounts;
import de.greluc.krt.profit.basetool.backend.orgunit.api.OrgUnit;
import de.greluc.krt.profit.basetool.backend.orgunit.api.OrgUnitRepository;
import de.greluc.krt.profit.basetool.backend.orgunit.api.ProfitHierarchyService;
import de.greluc.krt.profit.basetool.backend.platform.api.AuthHelperService;
import de.greluc.krt.profit.basetool.backend.platform.api.MetricNames;
import de.greluc.krt.profit.basetool.backend.supply.api.DeclineReason;
import de.greluc.krt.profit.basetool.backend.supply.api.DonationStatus;
import de.greluc.krt.profit.basetool.backend.supply.api.NeedStatus;
import de.greluc.krt.profit.basetool.backend.supply.api.SupplyMetricNames;
import de.greluc.krt.profit.basetool.backend.supply.api.SupplyProblemCode;
import de.greluc.krt.profit.basetool.backend.supply.api.SupplyProblemException;
import de.greluc.krt.profit.basetool.backend.supply.api.events.SupplyNotices;
import io.micrometer.core.instrument.MeterRegistry;
import jakarta.persistence.criteria.JoinType;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Pledges, receives, declines and records the members' material donations (REQ-SUP-007 …
 * REQ-SUP-012, REQ-SUP-015 … REQ-SUP-017). Every stock movement goes through {@link StockCommands}
 * under the lot-lock protocol, in the donation's transaction; the donation module writes no stock
 * row of its own.
 */
@Service
@RequiredArgsConstructor
public class SupplyDonationService {

  private final SupplyDonationRepository donationRepository;
  private final SupplyNeedRepository needRepository;
  private final SupplyUnitSettingRepository unitSettingRepository;
  private final SupplyNeedService needService;
  private final MaterialRepository materialRepository;
  private final GameItemRepository gameItemRepository;
  private final SelectableGameItems selectableGameItems;
  private final LocationRepository locationRepository;
  private final UserRepository userRepository;
  private final OrgUnitRepository orgUnitRepository;
  private final StockCommands stockCommands;
  private final StockReads stockReads;
  private final SupplySettingsService settingsService;
  private final SupplyAccessPolicy accessPolicy;
  private final SupplyMapper mapper;
  private final AuditRecorder auditRecorder;
  private final AuthHelperService authHelperService;
  private final ApplicationEventPublisher eventPublisher;
  private final MeterRegistry meterRegistry;
  private final ObjectProvider<SupplyDonationService> self;
  private final ProfitHierarchyService profitHierarchy;

  /**
   * Pages over the donations a unit received or was pledged, for the unit's managers and the
   * governing leadership.
   *
   * @param orgUnitId the receiving unit
   * @param statuses only these states, or empty for all
   * @param pageable page, size and sort
   * @return one page of donations
   */
  @Transactional(readOnly = true)
  public @NotNull Page<DonationDto> listForUnit(
      @NotNull UUID orgUnitId, @NotNull Set<DonationStatus> statuses, @NotNull Pageable pageable) {
    settingsService.requireEnabled();
    if (!accessPolicy.canManageUnit(orgUnitId) && !accessPolicy.isGoverningLeadership()) {
      throw new AccessDeniedException("The caller does not manage this unit's donations");
    }
    Specification<SupplyDonation> spec =
        fetchCatalogue()
            .and((root, query, cb) -> cb.equal(root.get("receivingOrgUnitId"), orgUnitId));
    if (!statuses.isEmpty()) {
      spec = spec.and((root, query, cb) -> root.get("status").in(statuses));
    }
    return mapPage(donationRepository.findAll(spec, pageable));
  }

  /**
   * Pages over the caller's own donations.
   *
   * @param statuses only these states, or empty for all
   * @param pageable page, size and sort
   * @return one page of the caller's donations
   */
  @Transactional(readOnly = true)
  public @NotNull Page<DonationDto> listMine(
      @NotNull Set<DonationStatus> statuses, @NotNull Pageable pageable) {
    settingsService.requireEnabled();
    UUID caller = requireCaller();
    Specification<SupplyDonation> spec =
        fetchCatalogue().and((root, query, cb) -> cb.equal(root.get("donorUserId"), caller));
    if (!statuses.isEmpty()) {
      spec = spec.and((root, query, cb) -> root.get("status").in(statuses));
    }
    return mapPage(donationRepository.findAll(spec, pageable));
  }

  /**
   * Pledges a donation (REQ-SUP-007, REQ-SUP-008).
   *
   * @param request the pledge
   * @return the pledged donation
   * @throws RetiredGameItemException when the donated game item is retired or unobtainable
   * @throws org.springframework.dao.PessimisticLockingFailureException when another transaction
   *     held the item too long; nothing is stored
   */
  @Transactional
  public @NotNull DonationDto pledge(@NotNull PledgeRequest request) {
    settingsService.requireEnabled();
    UUID donor = requireCaller();
    SupplyNeed need = request.needId() == null ? null : loadOpenNeed(request.needId());
    UUID unitId = unitOf(need, request.receivingOrgUnitId());
    requireAccepts(unitId);

    StockRow row = null;
    Material material;
    GameItem item;
    Integer quality = request.quality();
    if (request.sourceInventoryItemId() != null) {
      ownedUnstolenRow(request.sourceInventoryItemId(), donor);
      row =
          Entities.require(
              stockCommands.lockRow(request.sourceInventoryItemId()), "Stock row not found");
      requireOwnedUnstolenRow(row, donor);
      material = row.getMaterial();
      item = held(row.getGameItem());
      quality = row.getQuality();
      if (need != null) {
        requireFitsNeed(need, material, item, quality);
      }
    } else if (need != null) {
      material = need.getMaterial();
      item = held(need.getGameItem());
      requireReachesTier(need, quality);
    } else {
      material = request.materialId() == null ? null : requireMaterial(request.materialId());
      item =
          request.gameItemId() == null ? null : selectableGameItems.require(request.gameItemId());
    }
    if ((material == null) == (item == null)) {
      throw new BadRequestException("Name exactly one of material and game item");
    }
    double amount = validAmount(material, item, request.amount());

    SupplyDonation donation = new SupplyDonation();
    donation.setDonorUserId(donor);
    donation.setReceivingOrgUnitId(unitId);
    donation.setMaterial(material);
    donation.setGameItem(item);
    donation.setQuality(material == null ? null : quality == null ? 0 : quality);
    donation.setPledgedAmount(amount);
    donation.setNeedId(need == null ? null : need.getId());
    donation.setSourceInventoryItemId(row == null ? null : row.getId());
    donation.setStatus(DonationStatus.PLEDGED);
    SupplyDonation saved = donationRepository.save(donation);
    if (row != null) {
      stockCommands.earmarkForDonation(row.getId(), saved.getId(), amount);
    }
    auditRecorder.record(
        SupplyAuditEventType.DONATION_PLEDGED,
        saved.getId(),
        label(saved),
        donor,
        AuditDetails.of("unit", unitId)
            .with("amount", amount)
            .with("need", saved.getNeedId())
            .with("fromStock", row != null));
    OrgUnit unit = requireUnit(unitId);
    eventPublisher.publishEvent(
        SupplyNotices.pledged(
            saved.getId(),
            unitId,
            unit.getKind(),
            unit.getName(),
            label(saved),
            plain(amount),
            requireUser(donor).getEffectiveName(),
            donor));
    count("PLEDGED");
    return one(saved);
  }

  /**
   * Records a donation the unit already received and books it into the pool (REQ-SUP-011).
   *
   * @param request the received donation
   * @return the recorded donation
   * @throws RetiredGameItemException when the donated game item is retired or unobtainable
   * @throws org.springframework.dao.PessimisticLockingFailureException when another transaction
   *     held the item too long; nothing is stored
   */
  @Transactional
  public @NotNull DonationDto record(@NotNull RecordDonationRequest request) {
    settingsService.requireEnabled();
    final UUID holder = requireCaller();
    UUID unitId = request.receivingOrgUnitId();
    requireManager(unitId);
    requireAccepts(unitId);
    SupplyNeed need = request.needId() == null ? null : loadOpenNeed(request.needId());
    if (need != null && !need.getOrgUnitId().equals(unitId)) {
      throw new SupplyProblemException(
          SupplyProblemCode.SUPPLY_NEED_UNIT_MISMATCH, "The need belongs to another unit");
    }
    profitHierarchy.lockForOrderWrite();
    Material material =
        need != null
            ? need.getMaterial()
            : request.materialId() == null ? null : requireMaterial(request.materialId());
    GameItem item =
        need != null
            ? held(need.getGameItem())
            : request.gameItemId() == null
                ? null
                : selectableGameItems.require(request.gameItemId());
    if ((material == null) == (item == null)) {
      throw new BadRequestException("Name exactly one of material and game item");
    }
    Integer quality = material == null ? null : request.quality() == null ? 0 : request.quality();
    if (need != null) {
      requireReachesTier(need, quality);
    }
    double amount = validAmount(material, item, request.amount());
    if (request.donorUserId() != null) {
      requireUser(request.donorUserId());
    }
    Location location =
        OfferedLocations.require(
            locationRepository.findById(request.locationId()), "Location not found");
    StockLot lot = new StockLot(material, item, location, quality, false);
    stockCommands.prepareWrites(
        List.of(),
        List.of(new StockCommands.StockBookInScope(holder, lot, List.of(), false, unitId, true)),
        List.of());
    OrgUnit unit = requireUnit(unitId);
    stockCommands.bookIntoPool(holder, unit, lot, amount, StockBookingReason.DONATION);

    SupplyDonation donation = new SupplyDonation();
    donation.setDonorUserId(request.donorUserId());
    donation.setReceivingOrgUnitId(unitId);
    donation.setMaterial(material);
    donation.setGameItem(item);
    donation.setQuality(quality);
    donation.setPledgedAmount(amount);
    donation.setReceivedAmount(amount);
    donation.setNeedId(need == null ? null : need.getId());
    donation.setStatus(DonationStatus.RECEIVED);
    donation.setReceivedBy(holder);
    donation.setReceivedAt(Instant.now());
    SupplyDonation saved = donationRepository.save(donation);
    if (need != null) {
      needService.credit(need.getId(), amount);
    }
    auditRecorder.record(
        SupplyAuditEventType.DONATION_RECORDED,
        saved.getId(),
        label(saved),
        saved.getDonorUserId(),
        AuditDetails.of("unit", unitId).with("amount", amount).with("need", saved.getNeedId()));
    if (saved.getDonorUserId() != null) {
      eventPublisher.publishEvent(
          SupplyNotices.received(
              saved.getId(),
              saved.getDonorUserId(),
              unit.getName(),
              label(saved),
              plain(amount),
              holder));
    }
    count("RECORDED");
    return one(saved);
  }

  /**
   * Confirms the receipt of a pledged donation, in full or in part; the stock moves into the unit's
   * pool in the same transaction (REQ-SUP-009).
   *
   * @param id the donation
   * @param request the received amount, the location and the echoed version
   * @return the received donation
   */
  public @NotNull DonationDto receive(@NotNull UUID id, @NotNull ReceiveDonationRequest request) {
    try {
      return self.getObject().receiveWithinTransaction(id, request, null);
    } catch (VanishedCarrier carrier) {
      return self.getObject().receiveWithinTransaction(id, request, carrier.rowId());
    }
  }

  @Transactional(propagation = Propagation.REQUIRES_NEW)
  @NotNull
  DonationDto receiveWithinTransaction(
      @NotNull UUID id, @NotNull ReceiveDonationRequest request, @Nullable UUID vanishedCarrier) {
    settingsService.requireEnabled();
    final UUID holder = requireCaller();
    SupplyDonation donation = lockPledged(id, request.version());
    UUID unitId = donation.getReceivingOrgUnitId();
    requireManager(unitId);
    double received = ScuAmounts.roundToScuScale(request.receivedAmount().doubleValue());
    if (received <= 0.0 || received > donation.getPledgedAmount() + 5e-4) {
      throw new BadRequestException("The received amount must be between zero and the pledge");
    }
    validAmount(donation.getMaterial(), donation.getGameItem(), received);
    Location location =
        OfferedLocations.require(
            locationRepository.findById(request.locationId()), "Location not found");
    final OrgUnit unit = requireUnit(unitId);

    receiveStock(donation, holder, unit, location, received, vanishedCarrier);
    boolean full = received >= donation.getPledgedAmount() - 5e-4;
    donation.setReceivedAmount(received);
    donation.setStatus(full ? DonationStatus.RECEIVED : DonationStatus.PARTIALLY_RECEIVED);
    donation.setReceivedBy(holder);
    donation.setReceivedAt(Instant.now());
    SupplyDonation saved = donationRepository.saveAndFlush(donation);
    if (saved.getNeedId() != null) {
      needService.credit(saved.getNeedId(), received);
    }
    auditRecorder.record(
        SupplyAuditEventType.DONATION_RECEIVED,
        saved.getId(),
        label(saved),
        saved.getDonorUserId(),
        AuditDetails.of("unit", unitId)
            .with("amount", received)
            .with("pledged", saved.getPledgedAmount())
            .with("need", saved.getNeedId()));
    eventPublisher.publishEvent(
        SupplyNotices.received(
            saved.getId(),
            saved.getDonorUserId(),
            unit.getName(),
            label(saved),
            plain(received),
            holder));
    count(saved.getStatus().name());
    return one(saved);
  }

  private void receiveStock(
      @NotNull SupplyDonation donation,
      @NotNull UUID holder,
      @NotNull OrgUnit unit,
      @NotNull Location location,
      double received,
      @Nullable UUID vanishedCarrier) {
    UUID id = donation.getId();
    UUID originalSource = donation.getSourceInventoryItemId();
    StockLot pledgedLot =
        new StockLot(
            donation.getMaterial(), donation.getGameItem(), location, donation.getQuality(), false);
    List<UUID> sourceRows =
        originalSource == null ? List.of() : stockReads.donationEarmarkedRowIds(id);
    if (sourceRows.isEmpty()) {
      UUID absentCarrier = vanishedCarrier == null ? originalSource : vanishedCarrier;
      if (absentCarrier != null && stockReads.findRow(absentCarrier).isPresent()) {
        throw new ObjectOptimisticLockingFailureException(SupplyDonation.class, id);
      }
      stockCommands.prepareWrites(
          List.of(),
          List.of(
              new StockCommands.StockBookInScope(
                  holder, pledgedLot, List.of(), false, unit.getId(), true)),
          List.of());
      if (absentCarrier != null
          && (!stockReads.donationEarmarkedRowIds(id).isEmpty()
              || stockReads.findRow(absentCarrier).isPresent())) {
        throw new ObjectOptimisticLockingFailureException(SupplyDonation.class, id);
      }
      stockCommands.bookIntoPool(holder, unit, pledgedLot, received, StockBookingReason.DONATION);
      return;
    }

    if (vanishedCarrier != null || sourceRows.size() != 1) {
      throw new ObjectOptimisticLockingFailureException(SupplyDonation.class, id);
    }
    UUID sourceId = sourceRows.getFirst();
    StockRow carrier =
        stockReads
            .findRow(sourceId)
            .orElseThrow(
                () -> new ObjectOptimisticLockingFailureException(SupplyDonation.class, id));
    StockLot targetLot =
        new StockLot(
            carrier.getMaterial(),
            carrier.getGameItem(),
            location,
            carrier.getQuality(),
            Boolean.TRUE.equals(carrier.getStolen()));
    stockCommands.prepareDonationReceipt(
        sourceId,
        new StockCommands.StockBookInScope(
            holder, targetLot, List.of(), false, unit.getId(), true));
    var locked = stockCommands.lockRow(sourceId);
    List<UUID> currentSources = stockReads.donationEarmarkedRowIds(id);
    if (locked.isEmpty() && currentSources.isEmpty()) {
      throw new VanishedCarrier(sourceId);
    }
    if (locked.isEmpty() || !currentSources.equals(sourceRows)) {
      throw new ObjectOptimisticLockingFailureException(SupplyDonation.class, id);
    }
    stockCommands.releaseDonationEarmark(id);
    stockCommands.transferToPool(
        sourceId, received, unit, holder, location, StockBookingReason.DONATION);
  }

  /** Carries the exact row that disappeared under the receipt's stock locks. */
  private static final class VanishedCarrier extends RuntimeException {
    private final UUID rowId;

    private VanishedCarrier(@NotNull UUID rowId) {
      this.rowId = rowId;
    }

    private UUID rowId() {
      return rowId;
    }
  }

  /**
   * Declines a pledged donation with a reason code and releases its earmark (REQ-SUP-010).
   *
   * @param id the donation
   * @param request the reason and the echoed version
   * @return the declined donation
   */
  @Transactional
  public @NotNull DonationDto decline(@NotNull UUID id, @NotNull DeclineDonationRequest request) {
    settingsService.requireEnabled();
    final UUID actor = requireCaller();
    SupplyDonation donation = lockPledged(id, request.version());
    requireManager(donation.getReceivingOrgUnitId());
    release(donation);
    donation.setStatus(DonationStatus.DECLINED);
    donation.setDeclineReason(request.reason());
    SupplyDonation saved = donationRepository.saveAndFlush(donation);
    auditRecorder.record(
        SupplyAuditEventType.DONATION_DECLINED,
        saved.getId(),
        label(saved),
        saved.getDonorUserId(),
        AuditDetails.of("unit", saved.getReceivingOrgUnitId())
            .with("reason", request.reason().name()));
    eventPublisher.publishEvent(
        SupplyNotices.declined(
            saved.getId(),
            saved.getDonorUserId(),
            requireUnit(saved.getReceivingOrgUnitId()).getName(),
            label(saved),
            request.reason() == null ? DeclineReason.OTHER : request.reason(),
            actor));
    count("DECLINED");
    return one(saved);
  }

  /**
   * Withdraws an unreceived pledge and releases its earmark (REQ-SUP-010).
   *
   * @param id the donation
   * @param version the echoed version
   * @return the withdrawn donation
   */
  @Transactional
  public @NotNull DonationDto withdraw(@NotNull UUID id, long version) {
    settingsService.requireEnabled();
    final UUID actor = requireCaller();
    SupplyDonation donation = lockPledged(id, version);
    if (!accessPolicy.canWithdrawPledge(donation.getDonorUserId(), actor)) {
      throw new AccessDeniedException("Only the donor may withdraw a pledge");
    }
    release(donation);
    donation.setStatus(DonationStatus.WITHDRAWN);
    SupplyDonation saved = donationRepository.saveAndFlush(donation);
    auditRecorder.record(
        SupplyAuditEventType.DONATION_WITHDRAWN,
        saved.getId(),
        label(saved),
        saved.getDonorUserId(),
        AuditDetails.of("unit", saved.getReceivingOrgUnitId()));
    eventPublisher.publishEvent(SupplyNotices.withdrawn(saved.getId(), actor));
    count("WITHDRAWN");
    return one(saved);
  }

  private void release(@NotNull SupplyDonation donation) {
    stockCommands.releaseDonationEarmark(donation.getId());
  }

  /**
   * Locks a pledged donation for a decision on it, after the Profit hierarchy's shared lock: the
   * decision's stock write needs that lock, and the patch change locks pledges under its exclusive
   * hold (REQ-PATCH-065).
   *
   * @param id the donation
   * @param version the echoed version
   * @return the locked donation
   * @throws SupplyProblemException with {@code SUPPLY_DONATION_NOT_PLEDGED} when it is decided
   */
  private @NotNull SupplyDonation lockPledged(@NotNull UUID id, long version) {
    profitHierarchy.lockForOrderWrite();
    SupplyDonation donation =
        Entities.require(donationRepository.findByIdForUpdate(id), "Donation not found");
    OptimisticLock.checkRequired(donation.getVersion(), version, SupplyDonation.class, id);
    if (donation.getStatus() != DonationStatus.PLEDGED) {
      throw new SupplyProblemException(
          SupplyProblemCode.SUPPLY_DONATION_NOT_PLEDGED, "The donation is no longer pledged");
    }
    return donation;
  }

  /**
   * Holds the item a need or a stock row names against a merge; a merge under way is waited for.
   *
   * @param named the item as it was read, or {@code null} for a material
   * @return the item that survived, or {@code null} for a material
   * @throws RetiredGameItemException when the item is retired or unobtainable
   */
  private @Nullable GameItem held(@Nullable GameItem named) {
    return named == null ? null : selectableGameItems.require(named.getId());
  }

  /** Reads an open need with its item, which a merge may retire while the donation waits. */
  private @NotNull SupplyNeed loadOpenNeed(@NotNull UUID needId) {
    SupplyNeed need =
        Entities.require(needRepository.findWithCatalogueById(needId), "Need not found");
    if (!SupplyMapper.acceptsPledges(need.getStatus())) {
      throw new SupplyProblemException(
          SupplyProblemCode.SUPPLY_NEED_NOT_OPEN, "The need is not open");
    }
    return need;
  }

  private static UUID unitOf(@Nullable SupplyNeed need, @Nullable UUID requested) {
    if (need != null) {
      if (requested != null && !requested.equals(need.getOrgUnitId())) {
        throw new SupplyProblemException(
            SupplyProblemCode.SUPPLY_NEED_UNIT_MISMATCH, "The need belongs to another unit");
      }
      return need.getOrgUnitId();
    }
    if (requested == null) {
      throw new BadRequestException("Name the receiving unit or a need");
    }
    return requested;
  }

  private void requireAccepts(@NotNull UUID unitId) {
    boolean accepts =
        unitSettingRepository
            .findById(unitId)
            .map(SupplyUnitSetting::isAcceptsDonations)
            .orElse(false);
    if (!accepts) {
      throw new SupplyProblemException(
          SupplyProblemCode.SUPPLY_UNIT_CANNOT_RECEIVE, "The unit does not accept donations");
    }
  }

  private void requireManager(@NotNull UUID unitId) {
    if (!accessPolicy.canManageUnit(unitId)) {
      throw new AccessDeniedException("The caller does not manage this unit's donations");
    }
  }

  /**
   * Lists the caller's own Lager rows a pledge can be made from: rows of the need's entry at the
   * need's tier, or of the named material or game item, that are not marked stolen and still have
   * an amount not pledged yet (REQ-SUP-025).
   *
   * @param needId the need the pledge credits, or {@code null}
   * @param materialId the material of a free pledge, or {@code null}
   * @param gameItemId the game item of a free pledge, or {@code null}
   * @return the rows, best quality first
   * @throws BadRequestException when neither a need nor exactly one catalogue entry is named
   */
  @Transactional(readOnly = true)
  public @NotNull List<DonationSourceDto> sources(
      @Nullable UUID needId, @Nullable UUID materialId, @Nullable UUID gameItemId) {
    settingsService.requireEnabled();
    UUID donor = requireCaller();
    SupplyNeed need = needId == null ? null : loadOpenNeed(needId);
    UUID material =
        need != null ? need.getMaterial() == null ? null : need.getMaterial().getId() : materialId;
    UUID item =
        need != null ? need.getGameItem() == null ? null : need.getGameItem().getId() : gameItemId;
    if ((material == null) == (item == null)) {
      throw new BadRequestException("Name a need or exactly one of material and game item");
    }
    if (need == null && item != null) {
      item = gameItemRepository.resolveLocalIds(List.of(item)).getFirst();
    }
    List<DonationSourceDto> sources = new ArrayList<>();
    for (StockRow row : stockReads.donatableRows(donor, material, item)) {
      if (need != null
          && material != null
          && need.getQualityTier() != null
          && !need.getQualityTier().isSatisfiedBy(row.getQuality())) {
        continue;
      }
      double free = ScuAmounts.roundToScuScale(row.getAmount() - row.donationReserved());
      if (free <= 0) {
        continue;
      }
      sources.add(
          new DonationSourceDto(
              row.getId(),
              row.getLocation().getName(),
              row.getGameItem() == null ? row.getQuality() : null,
              free,
              SupplyMapper.quantityType(row.getMaterial())));
    }
    return sources;
  }

  /**
   * Lists the open needs a pledge from one of the caller's Lager rows can credit: needs of the
   * row's material or game item whose tier the row's quality reaches, of units that accept
   * donations (REQ-SUP-026).
   *
   * @param rowId the caller's Lager row
   * @return the needs, oldest first
   * @throws SupplyProblemException when the row belongs to another member
   * @throws BadRequestException when the row is marked stolen
   */
  @Transactional(readOnly = true)
  public @NotNull List<NeedDto> targets(@NotNull UUID rowId) {
    settingsService.requireEnabled();
    StockRow row = ownedUnstolenRow(rowId, requireCaller());
    Material material = row.getMaterial();
    GameItem item = row.getGameItem();
    List<SupplyNeed> candidates =
        needRepository.findByStatusAndEntry(
            NeedStatus.OPEN,
            material == null ? null : material.getId(),
            item == null ? null : item.getId());
    Set<UUID> accepting = new HashSet<>();
    for (SupplyUnitSetting setting :
        unitSettingRepository.findAllById(
            candidates.stream().map(SupplyNeed::getOrgUnitId).collect(Collectors.toSet()))) {
      if (setting.isAcceptsDonations()) {
        accepting.add(setting.getId());
      }
    }
    List<SupplyNeed> fitting =
        candidates.stream()
            .filter(need -> accepting.contains(need.getOrgUnitId()))
            .filter(need ->
                material == null
                    || need.getQualityTier() == null
                    || need.getQualityTier().isSatisfiedBy(row.getQuality()))
            .toList();
    SupplyMapper.NeedContext context = mapper.needContext(fitting);
    return fitting.stream().map(need -> mapper.toDto(need, context)).toList();
  }

  private static void requireFitsNeed(
      @NotNull SupplyNeed need,
      @Nullable Material material,
      @Nullable GameItem item,
      @Nullable Integer quality) {
    boolean sameEntry =
        material != null
            ? need.getMaterial() != null && need.getMaterial().getId().equals(material.getId())
            : item != null
                && need.getGameItem() != null
                && need.getGameItem().getId().equals(item.getId());
    if (!sameEntry) {
      throw doesNotFit();
    }
    requireReachesTier(need, quality);
  }

  private static void requireReachesTier(@NotNull SupplyNeed need, @Nullable Integer quality) {
    if (need.getMaterial() != null
        && need.getQualityTier() != null
        && !need.getQualityTier().isSatisfiedBy(quality)) {
      throw doesNotFit();
    }
  }

  private static @NotNull SupplyProblemException doesNotFit() {
    return new SupplyProblemException(
        SupplyProblemCode.SUPPLY_DONATION_DOES_NOT_FIT_NEED, "The donation does not fit the need");
  }

  private @NotNull StockRow ownedUnstolenRow(@NotNull UUID rowId, @NotNull UUID donor) {
    StockRow row = Entities.require(stockReads.findRow(rowId), "Stock row not found");
    requireOwnedUnstolenRow(row, donor);
    return row;
  }

  private static void requireOwnedUnstolenRow(@NotNull StockRow row, @NotNull UUID donor) {
    if (!donor.equals(row.getUser().getId())) {
      throw new SupplyProblemException(
          SupplyProblemCode.SUPPLY_ROW_NOT_OWNED, "The stock row does not belong to the donor");
    }
    if (Boolean.TRUE.equals(row.getStolen())) {
      throw new BadRequestException("Stolen stock cannot be donated");
    }
  }

  private static double validAmount(
      @Nullable Material material, @Nullable GameItem item, double amount) {
    double rounded = ScuAmounts.roundToScuScale(amount);
    if (rounded <= 0.0) {
      throw new BadRequestException("The amount must be positive");
    }
    boolean whole =
        item != null || (material != null && material.getQuantityType() == QuantityType.PIECE);
    if (whole && rounded % 1 != 0) {
      throw new BadRequestException("This catalogue entry is counted in whole units");
    }
    return rounded;
  }

  private @NotNull Material requireMaterial(@NotNull UUID id) {
    return Entities.require(materialRepository.findById(id), "Material not found");
  }

  private @NotNull OrgUnit requireUnit(@NotNull UUID id) {
    return Entities.require(orgUnitRepository.findById(id), "Org unit not found");
  }

  private @NotNull User requireUser(@NotNull UUID id) {
    return Entities.require(userRepository.findById(id), "User not found");
  }

  private @NotNull UUID requireCaller() {
    return authHelperService
        .currentUserId()
        .orElseThrow(() -> new AccessDeniedException("No authenticated member"));
  }

  private @NotNull DonationDto one(@NotNull SupplyDonation donation) {
    return mapper.toDto(donation, mapper.donationContext(List.of(donation)));
  }

  private @NotNull Page<DonationDto> mapPage(@NotNull Page<SupplyDonation> page) {
    SupplyMapper.DonationContext context = mapper.donationContext(page.getContent());
    return page.map(donation -> mapper.toDto(donation, context));
  }

  private static @NotNull String label(@NotNull SupplyDonation donation) {
    if (donation.getMaterial() != null) {
      return donation.getMaterial().getName();
    }
    return donation.getGameItem() == null ? "—" : donation.getGameItem().getName();
  }

  private static @NotNull String plain(double amount) {
    return amount % 1 == 0 ? Long.toString((long) amount) : Double.toString(amount);
  }

  private void count(@NotNull String status) {
    meterRegistry
        .counter(SupplyMetricNames.SUPPLY_DONATIONS, MetricNames.TAG_STATUS, status)
        .increment();
  }

  private static @NotNull Specification<SupplyDonation> fetchCatalogue() {
    return (root, query, cb) -> {
      if (query != null
          && query.getResultType() != Long.class
          && query.getResultType() != long.class) {
        root.fetch("material", JoinType.LEFT);
        root.fetch("gameItem", JoinType.LEFT);
      }
      return cb.conjunction();
    };
  }
}
