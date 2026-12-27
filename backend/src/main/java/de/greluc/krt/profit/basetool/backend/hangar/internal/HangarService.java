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

package de.greluc.krt.profit.basetool.backend.hangar.internal;

import de.greluc.krt.profit.basetool.backend.audit.api.AuditDetails;
import de.greluc.krt.profit.basetool.backend.audit.api.AuditRecorder;
import de.greluc.krt.profit.basetool.backend.audit.api.HangarAuditEventType;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ConceptShips;
import de.greluc.krt.profit.basetool.backend.catalogue.api.Location;
import de.greluc.krt.profit.basetool.backend.catalogue.api.LocationReferenceDto;
import de.greluc.krt.profit.basetool.backend.catalogue.api.LocationRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.api.OfferedLocations;
import de.greluc.krt.profit.basetool.backend.catalogue.api.OfferedShipTypes;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipType;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipTypeRepository;
import de.greluc.krt.profit.basetool.backend.hangar.api.LoanerVisibility;
import de.greluc.krt.profit.basetool.backend.hangar.api.Ship;
import de.greluc.krt.profit.basetool.backend.hangar.api.ShipKind;
import de.greluc.krt.profit.basetool.backend.hangar.api.ShipLeaveCause;
import de.greluc.krt.profit.basetool.backend.hangar.api.ShipLeavesMissionsObserver;
import de.greluc.krt.profit.basetool.backend.hangar.api.ShipLoadoutCount;
import de.greluc.krt.profit.basetool.backend.hangar.api.ShipLoadoutObserver;
import de.greluc.krt.profit.basetool.backend.hangar.api.ShipLockWait;
import de.greluc.krt.profit.basetool.backend.hangar.api.ShipReadinessDto;
import de.greluc.krt.profit.basetool.backend.hangar.api.ShipRepository;
import de.greluc.krt.profit.basetool.backend.hangar.api.ShipRequestDto;
import de.greluc.krt.profit.basetool.backend.hangar.api.ShipUpdate;
import de.greluc.krt.profit.basetool.backend.identity.api.User;
import de.greluc.krt.profit.basetool.backend.identity.api.UserRepository;
import de.greluc.krt.profit.basetool.backend.kernel.BadRequestException;
import de.greluc.krt.profit.basetool.backend.kernel.Entities;
import de.greluc.krt.profit.basetool.backend.kernel.LikePatterns;
import de.greluc.krt.profit.basetool.backend.kernel.NotFoundException;
import de.greluc.krt.profit.basetool.backend.kernel.OptimisticLock;
import de.greluc.krt.profit.basetool.backend.orgunit.api.OrgUnit;
import de.greluc.krt.profit.basetool.backend.scope.api.OrgUnitStampingService;
import de.greluc.krt.profit.basetool.backend.starmap.api.MapStockCount;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Stream;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.Unmodifiable;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Creates, lists, edits and deletes the ships of a member's personal hangar and sets their home
 * location.
 *
 * <p>Update and delete require the caller to own the ship. Deleting a ship first detaches it from
 * mission units, which keep their name. Every mutation writes one {@code HANGAR} audit event, and
 * each detached mission unit a {@code MISSION_UNIT_UPDATED} event (REQ-AUDIT-001). A create, a
 * retype and a delete take the member's loaner locks at their start and bring the member's loaners
 * in line at their end (REQ-HANGAR-036); a write a loaner does not take is refused ({@link
 * LoanerWriteRules}).
 */
@Slf4j
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class HangarService {

  private final ShipRepository shipRepository;
  private final ShipLockWait shipLockWait;
  private final UserRepository userRepository;
  private final ShipTypeRepository shipTypeRepository;
  private final LocationRepository locationRepository;
  private final HangarShipRemoval shipRemoval;
  private final ShipLeavesMissionsObserver shipLeavesMissionsObserver;
  private final ShipLoadoutObserver shipLoadoutObserver;
  private final OrgUnitStampingService orgUnitStampingService;
  private final AuditRecorder auditRecorder;
  private final HangarUnitLiveSync unitLiveSync;
  private final HangarAdminNotifier adminNotifier;
  private final HangarRelocationGuard relocationGuard;
  private final MemberLoaners memberLoaners;

  /**
   * Adds a ship to a user's hangar, stamping the owning org unit from the user's stampable unit (an
   * active direct membership while they hold {@code KRT Member}) or the picker output at creation;
   * later membership changes do not move it. A user without a stampable unit gets an ownerless
   * personal ship visible only to them.
   *
   * @param userId owning user's id
   * @param dto ship payload (name, type, insurance, fitted, location, origin)
   * @return the persisted ship
   * @throws NotFoundException when the user id does not resolve
   * @throws BadRequestException when the origin is neither {@code PLEDGE} nor {@code IN_GAME}
   *     (REQ-HANGAR-017), the ship type or location id is missing or invalid, or the picked unit is
   *     neither one of the user's stampable units nor a unit the caller may edit
   * @throws de.greluc.krt.profit.basetool.backend.scope.api.OwnerOrgUnitRequiredException when the
   *     user has several stampable units and neither a pick nor a pin on one of them names one
   */
  @Transactional
  public Ship addShip(@NotNull UUID userId, @NotNull ShipRequestDto dto) {
    ShipOriginRules.requireChoice(dto.origin());
    memberLoaners.lock(userId);
    User user = Entities.require(userRepository.findPlainById(userId), "User not found");
    Ship ship =
        create(
            user,
            dto,
            orgUnitStampingService.resolveOrgUnitForPickerOutputNullable(
                user, dto.owningOrgUnitId()));
    memberLoaners.settle(userId, LoanerTrigger.SHIP_WRITE);
    return ship;
  }

  /**
   * Adds a ship a connected application creates for the member without naming a unit (REQ-XCH-017):
   * stamped with the member's only stampable unit (an active direct membership while the member
   * holds {@code KRT Member}), or none when the member has none or several; otherwise as {@link
   * #addShip(UUID, ShipRequestDto)}, except that a ship without an origin stores {@code UNKNOWN}.
   * The caller holds the member's loaner locks and settles the loaners after its batch
   * (REQ-HANGAR-036).
   *
   * @param userId owning user's id
   * @param dto ship payload (name, type, insurance, fitted, location); its org unit is ignored
   * @return the persisted ship
   * @throws NotFoundException when the user id does not resolve
   * @throws BadRequestException when the ship type or location id is missing or invalid
   */
  @Transactional
  public Ship addShipForClient(@NotNull UUID userId, @NotNull ShipRequestDto dto) {
    User user = Entities.require(userRepository.findPlainById(userId), "User not found");
    return create(user, dto, orgUnitStampingService.resolveOrgUnitForClientCreate(user));
  }

  /**
   * Adds a ship a connected application creates for the member in the org unit it names
   * (REQ-XCH-017); otherwise as {@link #addShipForClient(UUID, ShipRequestDto)}, the loaners
   * included.
   *
   * @param userId owning user's id
   * @param dto ship payload (name, type, insurance, fitted, location); its org unit is ignored
   * @param orgUnitId one of the user's direct memberships, or {@code null} for none
   * @return the persisted ship
   * @throws NotFoundException when the user id does not resolve
   * @throws BadRequestException when the unit is not a direct membership of the user, or the ship
   *     type or location id is missing or invalid
   */
  @Transactional
  public Ship addShipForClientInOrgUnit(
      @NotNull UUID userId, @NotNull ShipRequestDto dto, @Nullable UUID orgUnitId) {
    User user = Entities.require(userRepository.findPlainById(userId), "User not found");
    return create(user, dto, orgUnitStampingService.resolveOwnerMembershipTarget(user, orgUnitId));
  }

  /**
   * Creates the ship with the given owning org unit and audits it. A ship of a concept type is
   * stored {@code PLEDGE} and without a fitted mark (REQ-HANGAR-017).
   *
   * @param user the owner
   * @param dto ship payload (name, type, insurance, fitted, location, origin)
   * @param owningOrgUnit the stamped org unit, or {@code null} for an ownerless personal ship
   * @return the persisted ship
   * @throws BadRequestException when the ship type or location id is missing or invalid, or a
   *     concept type's ship names another origin than {@code PLEDGE}
   * @throws de.greluc.krt.profit.basetool.backend.catalogue.api.ShipTypeNotOfferedException when a
   *     member may not hold the ship type (REQ-P4K-080)
   */
  private @NotNull Ship create(
      @NotNull User user, @NotNull ShipRequestDto dto, @Nullable OrgUnit owningOrgUnit) {
    ShipType shipType = OfferedShipTypes.requireHoldable(requireShipType(dto.shipTypeId()));
    Ship ship = new Ship();
    ship.setName(dto.name());
    ship.setInsurance(dto.insurance());
    ship.setFitted(fittedFor(shipType, dto.fitted()));
    ship.setOrigin(ShipOriginRules.forCreate(shipType, dto.origin()));
    ship.setOwner(user);
    ship.setOwningOrgUnit(owningOrgUnit);
    ship.setShipType(shipType);
    if (dto.locationId() != null) {
      ship.setLocation(
          OfferedLocations.requireOffered(
              locationRepository
                  .findById(dto.locationId())
                  .orElseThrow(() -> new BadRequestException("Location not found"))));
    }
    Ship saved = shipRepository.save(ship);
    auditRecorder.record(
        HangarAuditEventType.HANGAR_SHIP_CREATED,
        saved.getId(),
        saved.getShipType().getName(),
        user.getId(),
        AuditDetails.of("shipType", saved.getShipType().getId()));
    unitLiveSync.shipsChanged(Arrays.asList(owningOrgUnit));
    return saved;
  }

  /**
   * Loads the ship type a write names.
   *
   * @param shipTypeId the ship type's id; a merged-away id resolves to the type it merged into
   * @return the ship type
   * @throws BadRequestException when no ship type has the id
   */
  private @NotNull ShipType requireShipType(@NotNull UUID shipTypeId) {
    return shipTypeRepository
        .findById(shipTypeId)
        .orElseThrow(() -> new BadRequestException("ShipType not found"));
  }

  /**
   * Returns the fitted mark a write stores: a concept ship carries none (REQ-HANGAR-016).
   *
   * @param shipType the ship's type after the write
   * @param requested the write's fitted mark
   * @return {@code requested}, or {@code false} for a concept type
   */
  private static boolean fittedFor(@NotNull ShipType shipType, boolean requested) {
    return requested && !ConceptShips.isConceptShip(shipType);
  }

  /**
   * Returns the ships among the listed ones that a pending relocation locks, for the „Umzug
   * ausstehend" marker (REQ-PATCH-023): those from before the open home-location phase's live time
   * of an owner who has not chosen yet.
   *
   * @param ships the listed ships, their owners readable
   * @return the ids of the locked ships, empty while no phase is open
   */
  public @NotNull @Unmodifiable Set<UUID> relocationPendingShips(@NotNull Collection<Ship> ships) {
    return relocationGuard.pendingShips(ships);
  }

  /**
   * Returns one page of the user's own ships and loaners in the personal-hangar order under the
   * filters. Ordering and filtering run in the repository across the whole fleet.
   *
   * @param userId owner id; only this user's ships are returned
   * @param filter the list filters
   * @param pageable page request, unsorted (the query defines the order)
   * @return one ordered, optionally filtered page of the user's ships
   */
  public Page<Ship> getMyShipsFiltered(
      @NotNull UUID userId, @NotNull OwnShipFilter filter, @NotNull Pageable pageable) {
    String search = filter.search();
    ShipKind kind = filter.kind();
    String normalizedSearch =
        search == null || search.isBlank() ? null : LikePatterns.escape(search.trim());
    return shipRepository.findByOwnerIdFiltered(
        userId,
        normalizedSearch,
        filter.fitted(),
        filter.origin(),
        kind == null ? null : kind.loaners(),
        hiddenFlag(filter.visibility()),
        filter.locationId(),
        pageable);
  }

  /**
   * Lists the storage places the user's ships and loaners lie at, the choice of the location filter
   * (REQ-HANGAR-045).
   *
   * @param userId owner id
   * @param visibility which entries the hide marks let through; {@code null} means the own ships
   *     and the shown loaners
   * @return each place once, by name
   */
  public @NotNull List<LocationReferenceDto> getMyShipLocations(
      @NotNull UUID userId, @Nullable LoanerVisibility visibility) {
    return shipRepository.findLocationsByOwnerId(userId, hiddenFlag(visibility));
  }

  /**
   * Counts the user's ships and shown loaners by the storage place they lie at (REQ-MAP-021).
   *
   * @param userId owner id
   * @return each place with a ship once
   */
  public @NotNull List<MapStockCount> countMyShipsByLocation(@NotNull UUID userId) {
    return shipRepository.countByLocation(userId, hiddenFlag(null));
  }

  /**
   * Reads which entries the hide marks let through as the repository's flag.
   *
   * @param visibility the requested visibility; {@code null} means the shown entries
   * @return {@code false} for the shown entries, {@code true} for the hidden loaners, {@code null}
   *     for both
   */
  private static @Nullable Boolean hiddenFlag(@Nullable LoanerVisibility visibility) {
    return (visibility == null ? LoanerVisibility.SHOWN : visibility).hidden();
  }

  /**
   * Returns how many ships and shown loaners the user holds and how many of them are fitted;
   * concept ships and hidden loaners count in neither (REQ-HANGAR-016, REQ-HANGAR-044).
   *
   * @param userId owner id
   * @param locationId the storage place the entries lie at, or {@code null} for every place
   *     (REQ-HANGAR-045)
   * @return the user's hangar readiness
   */
  public ShipReadinessDto getMyReadiness(@NotNull UUID userId, @Nullable UUID locationId) {
    return shipRepository.readinessOf(userId, locationId);
  }

  /**
   * Updates a ship owned by {@code userId}, checking the optimistic-lock version when {@code
   * dto.version()} is non-null. An absent origin keeps the stored one; a changed origin is part of
   * the version and audited by its field name only (REQ-HANGAR-017). A ship of a concept type, or
   * retyped to one, reads {@code PLEDGE} and loses its fitted mark; a ship retyped to one leaves
   * the units of unfinished missions with the gap notice (REQ-HANGAR-006). A plain read of the
   * ship, which locks nothing, tells a loaner edit, which bounds the wait for that one row, from a
   * ship edit, which takes the member's loaner locks before it reads a ship type or locks a row
   * (REQ-HANGAR-036). A retype then locks every ship of the member, since it can end or change any
   * of their loaners, and the mission units of the ship and of the loaners it can end.
   *
   * @param userId calling user's id
   * @param shipId ship primary key
   * @param dto update payload
   * @return the persisted ship and how many mission units released it
   * @throws NotFoundException when the ship does not exist
   * @throws AccessDeniedException when the calling user is not the owner
   * @throws org.springframework.orm.ObjectOptimisticLockingFailureException when the supplied
   *     version is stale
   * @throws BadRequestException when the ship type or location id is missing/invalid, or the
   *     payload names another origin than {@code PLEDGE} for a locked ship or a concept type's ship
   * @throws de.greluc.krt.profit.basetool.backend.catalogue.api.ShipTypeNotOfferedException when
   *     the ship type changes to one a member may not hold (REQ-P4K-080)
   * @throws de.greluc.krt.profit.basetool.backend.hangar.api.LoanerWriteRefusedException when the
   *     ship is a loaner and the payload names a name, an insurance, another type or an origin
   */
  @Transactional
  public @NotNull ShipUpdate updateShip(
      @NotNull UUID userId, @NotNull UUID shipId, @NotNull ShipRequestDto dto) {
    Ship ship = Entities.require(shipRepository.findById(shipId), "Ship not found");
    if (ship.isLoaner()) {
      shipLockWait.bounded(() -> shipRepository.lockIds(List.of(shipId)));
      return editShip(userId, ship, dto);
    }
    memberLoaners.lock(userId);
    UUID typeBefore = shipTypeIdOf(ship);
    if (!Objects.equals(typeBefore, dto.shipTypeId())) {
      shipRepository.lockIdsOwnedBy(List.of(userId));
      shipLeavesMissionsObserver.lockUnitsOf(withLoanersWrittenWithout(userId, shipId));
    }
    ShipUpdate update = editShip(userId, ship, dto);
    if (!Objects.equals(typeBefore, shipTypeIdOf(update.ship()))) {
      memberLoaners.settle(userId, LoanerTrigger.SHIP_WRITE);
    }
    return update;
  }

  /**
   * Lists a ship and the loaners that would end or change without it.
   *
   * @param userId the ship's owner, whose loaner locks are held
   * @param shipId the ship
   * @return the ids of the ship and the loaners
   */
  private @NotNull List<UUID> withLoanersWrittenWithout(
      @NotNull UUID userId, @NotNull UUID shipId) {
    return Stream.concat(Stream.of(shipId), memberLoaners.writtenWithout(userId, shipId).stream())
        .toList();
  }

  /**
   * Reads a ship's type id without initialising a lazy reference.
   *
   * @param ship the ship, its type possibly a lazy reference
   * @return its type's id, or {@code null} when it has none
   */
  private static @Nullable UUID shipTypeIdOf(@NotNull Ship ship) {
    return ship.getShipType() == null ? null : ship.getShipType().getId();
  }

  /**
   * Updates a ship as {@link #updateShip} does, for a batch of writes whose caller took the
   * member's loaner locks and settles the loaners once after the batch (REQ-HANGAR-036).
   *
   * @param userId calling user's id
   * @param shipId ship primary key
   * @param dto update payload
   * @return the persisted ship and how many mission units released it
   */
  @Transactional
  @NotNull
  ShipUpdate updateShipForBatch(
      @NotNull UUID userId, @NotNull UUID shipId, @NotNull ShipRequestDto dto) {
    return editShip(
        userId, Entities.require(shipRepository.findById(shipId), "Ship not found"), dto);
  }

  /**
   * Applies an update to a loaded ship: checks version, owner, relocation lock and the loaner rule,
   * then writes the fields and releases the ship from unfinished missions when it is retyped to a
   * concept type. The write is flushed before the release, so a concurrent assignment that locked
   * the ship is waited for and then released.
   *
   * @param userId calling user's id
   * @param ship the loaded ship to update
   * @param dto update payload
   * @return the persisted ship and how many mission units released it
   */
  private @NotNull ShipUpdate editShip(
      @NotNull UUID userId, @NotNull Ship ship, @NotNull ShipRequestDto dto) {
    UUID shipId = ship.getId();
    OptimisticLock.checkOptionalClient(ship.getVersion(), dto.version(), Ship.class, shipId);
    ShipOwnership.requireOwner(ship, userId);
    LoanerWriteRules.requireWritable(ship, dto);
    relocationGuard.requireWritable(List.of(shipId));

    ShipType shipType =
        OfferedShipTypes.requireHoldableOrCurrent(
            requireShipType(dto.shipTypeId()), ship.getShipType());
    final boolean leavesMissions = retypesToConceptShip(ship.getShipType(), shipType);

    List<String> changed = new ArrayList<>();
    if (ShipOriginRules.apply(ship, shipType, dto.origin())) {
      changed.add("origin");
    }
    if (!Objects.equals(ship.getName(), dto.name())) {
      changed.add("name");
    }
    if (!Objects.equals(ship.getInsurance(), dto.insurance())) {
      changed.add("insurance");
    }
    boolean fitted = fittedFor(shipType, dto.fitted());
    if (ship.isFitted() != fitted) {
      changed.add("fitted");
    }
    UUID oldShipTypeId = ship.getShipType() == null ? null : ship.getShipType().getId();
    final boolean retyped = !Objects.equals(oldShipTypeId, dto.shipTypeId());
    if (retyped) {
      changed.add("shipType");
    }
    UUID oldLocationId = ship.getLocation() == null ? null : ship.getLocation().getId();
    if (!Objects.equals(oldLocationId, dto.locationId())) {
      changed.add("location");
    }

    ship.setName(dto.name());
    ship.setInsurance(dto.insurance());
    ship.setFitted(fitted);
    ship.setShipType(shipType);

    if (dto.locationId() != null) {
      ship.setLocation(
          OfferedLocations.requireOfferedOrCurrent(
              locationRepository
                  .findById(dto.locationId())
                  .orElseThrow(() -> new BadRequestException("Location not found")),
              ship.getLocation()));
    } else {
      ship.setLocation(null);
    }

    Ship saved = retyped ? shipRepository.saveAndFlush(ship) : shipRepository.save(ship);
    ShipLoadoutCount loadouts =
        retyped ? shipLoadoutObserver.typeChanged(shipId) : ShipLoadoutCount.NONE;
    if (!changed.isEmpty()) {
      auditRecorder.record(
          HangarAuditEventType.HANGAR_SHIP_UPDATED,
          saved.getId(),
          saved.getShipType().getName(),
          userId,
          LoadoutAuditMarks.of(
              loadouts,
              LoanerAuditMarks.ofShip(
                  saved, AuditDetails.of("changed", String.join(",", changed)))));
      unitLiveSync.shipsChanged(Arrays.asList(saved.getOwningOrgUnit()));
    }
    int detached =
        leavesMissions
            ? shipLeavesMissionsObserver.shipsLeave(
                List.of(saved.getId()), ShipLeaveCause.NOT_FLIGHT_READY)
            : 0;
    return new ShipUpdate(saved, detached);
  }

  /**
   * Whether an update retypes a ship to a concept type, which missions do not fly, so the ship
   * leaves the units of unfinished missions (REQ-HANGAR-006).
   *
   * @param current the ship's type before the update, or {@code null} when it has none
   * @param requested the type the update sets
   * @return {@code true} when the type changes to a concept ship
   */
  private static boolean retypesToConceptShip(
      @Nullable ShipType current, @NotNull ShipType requested) {
    return (current == null || !Objects.equals(current.getId(), requested.getId()))
        && ConceptShips.isConceptShip(requested);
  }

  /**
   * Deletes a ship owned by {@code userId} after detaching it from any mission units; the member's
   * loaners follow (REQ-HANGAR-036). The ship and the loaners that end or change with it are locked
   * together, in ascending id order, then the mission units that carry them.
   *
   * @param userId calling user's id
   * @param shipId ship primary key
   * @return how many mission units the ship was detached from
   * @throws NotFoundException when the ship does not exist
   * @throws AccessDeniedException when the calling user is not the owner
   * @throws de.greluc.krt.profit.basetool.backend.hangar.api.LoanerWriteRefusedException when the
   *     ship is a loaner
   */
  @Transactional
  public int deleteShip(@NotNull UUID userId, @NotNull UUID shipId) {
    memberLoaners.lock(userId);
    List<UUID> written = withLoanersWrittenWithout(userId, shipId);
    shipRepository.lockIds(written);
    Ship ship = requireDeletable(userId, shipId);
    shipLeavesMissionsObserver.lockUnitsOf(written);
    int detached = removeShip(userId, ship, LoadoutLossNotice.UNLESS_OWNER_ACTS);
    memberLoaners.settle(userId, LoanerTrigger.SHIP_WRITE);
    return detached;
  }

  /**
   * Deletes a ship as {@link #deleteShip} does, for a batch of writes whose caller took the
   * member's loaner locks and settles the loaners once after the batch (REQ-HANGAR-036). The batch
   * acts for the member, who hears nothing of the loadouts that go (REQ-LOADOUT-055).
   *
   * @param userId calling user's id
   * @param shipId ship primary key
   * @return how many mission units the ship was detached from
   */
  @Transactional
  int deleteShipForBatch(@NotNull UUID userId, @NotNull UUID shipId) {
    return removeShip(userId, requireDeletable(userId, shipId), LoadoutLossNotice.NEVER);
  }

  /**
   * Locks a ship a delete names and checks that the caller may delete it.
   *
   * @param userId calling user's id
   * @param shipId ship primary key
   * @return the ship
   */
  private @NotNull Ship requireDeletable(@NotNull UUID userId, @NotNull UUID shipId) {
    Ship ship =
        Entities.require(
            shipRepository.lockAllByIdOrderById(List.of(shipId)).stream().findFirst(),
            "Ship not found");
    ShipOwnership.requireOwner(ship, userId);
    LoanerWriteRules.requireDeletable(ship);
    return ship;
  }

  /**
   * Deletes a checked ship under the relocation lock and records it.
   *
   * @param userId calling user's id
   * @param ship the ship the caller may delete
   * @param notice whether the owner hears of the loadouts that go
   * @return how many mission units the ship was detached from
   */
  private int removeShip(
      @NotNull UUID userId, @NotNull Ship ship, @NotNull LoadoutLossNotice notice) {
    UUID shipId = ship.getId();
    relocationGuard.requireWritable(List.of(shipId));
    RemovedShips removed = shipRemoval.remove(List.of(ship), ShipLeaveCause.DELETED, notice);
    auditRecorder.record(
        HangarAuditEventType.HANGAR_SHIP_DELETED,
        shipId,
        ship.getShipType().getName(),
        userId,
        LoadoutAuditMarks.of(
            removed.loadouts(), AuditDetails.of("detachedUnits", removed.detachedUnits())));
    return removed.detachedUnits();
  }

  /**
   * Removes every ship a member owns („Hangar leeren"), with the unit-detach-then-delete sequence
   * of {@link #deleteShip}; the member's loaners leave with their granting ships (REQ-HANGAR-036).
   * The ships, loaners included, are locked in ascending id order, then the mission units that
   * carry them.
   *
   * @param userId owning user's id
   */
  @Transactional
  public void deleteAllShipsForUser(@NotNull UUID userId) {
    memberLoaners.lock(userId);
    List<Ship> owned = shipRepository.lockAllOwnedByOrderById(userId);
    shipLeavesMissionsObserver.lockUnitsOf(owned.stream().map(Ship::getId).toList());
    List<Ship> ships = owned.stream().filter(ship -> !ship.isLoaner()).toList();
    if (ships.isEmpty()) {
      log.debug("deleteAllShipsForUser: no ships found for user {}", userId);
    } else {
      log.info("deleteAllShipsForUser: unlinking {} ships for user {}", ships.size(), userId);
      RemovedShips removed =
          shipRemoval.remove(ships, ShipLeaveCause.DELETED, LoadoutLossNotice.UNLESS_OWNER_ACTS);
      auditRecorder.record(
          HangarAuditEventType.HANGAR_EMPTIED,
          null,
          null,
          userId,
          LoadoutAuditMarks.of(
              removed.loadouts(),
              AuditDetails.of("ships", ships.size())
                  .with("detachedUnits", removed.detachedUnits())));
      log.info("deleteAllShipsForUser: deleted {} ships for user {}", ships.size(), userId);
    }
    memberLoaners.settle(userId, LoanerTrigger.SHIP_WRITE);
  }

  /**
   * Adds a ship to a member's hangar on an admin's behalf and tells the member (REQ-HANGAR-008). A
   * pick must be one of the member's direct memberships; without one, the member's only stampable
   * unit (an active direct membership while the member holds {@code KRT Member}) is stamped, or
   * none. The admin's own active unit never decides it (REQ-HANGAR-011).
   *
   * @param memberId the hangar's owner
   * @param dto the new ship
   * @return the saved ship
   * @throws NotFoundException when the member id does not resolve
   * @throws BadRequestException when the origin is neither {@code PLEDGE} nor {@code IN_GAME}, the
   *     picked unit is not a direct membership of the member, or the ship type or location id is
   *     missing or invalid
   * @throws de.greluc.krt.profit.basetool.backend.scope.api.OwnerOrgUnitRequiredException when the
   *     member has several stampable units and no unit is picked
   */
  @Transactional
  public Ship addShipByAdmin(@NotNull UUID memberId, @NotNull ShipRequestDto dto) {
    ShipOriginRules.requireChoice(dto.origin());
    memberLoaners.lock(memberId);
    User member = Entities.require(userRepository.findPlainById(memberId), "User not found");
    Ship ship =
        create(
            member,
            dto,
            orgUnitStampingService.resolveOrgUnitForAdminOnBehalf(member, dto.owningOrgUnitId()));
    memberLoaners.settle(memberId, LoanerTrigger.SHIP_WRITE);
    adminNotifier.shipChanged(memberId, HangarChangeCode.ADDED, ship);
    return ship;
  }

  /**
   * Changes a ship of a member's hangar on an admin's behalf and tells the member (REQ-HANGAR-008).
   *
   * @param memberId the hangar's owner
   * @param shipId the ship
   * @param dto the new values
   * @return the saved ship
   */
  @Transactional
  public Ship updateShipByAdmin(
      @NotNull UUID memberId, @NotNull UUID shipId, @NotNull ShipRequestDto dto) {
    Ship ship = updateShip(memberId, shipId, dto).ship();
    adminNotifier.shipChanged(memberId, HangarChangeCode.UPDATED, ship);
    return ship;
  }

  /**
   * Deletes a ship of a member's hangar on an admin's behalf and tells the member (REQ-HANGAR-008).
   *
   * @param memberId the hangar's owner
   * @param shipId the ship
   * @return how many mission units the ship was detached from
   */
  @Transactional
  public int deleteShipByAdmin(@NotNull UUID memberId, @NotNull UUID shipId) {
    Ship ship = shipRepository.findById(shipId).orElse(null);
    int detached = deleteShip(memberId, shipId);
    if (ship != null) {
      adminNotifier.shipChanged(memberId, HangarChangeCode.DELETED, ship);
    }
    return detached;
  }

  /**
   * Sets the location of every ship owned by {@code userId}, across all org units, to the chosen
   * home location.
   *
   * @param userId the calling user's id; only their ships are updated
   * @param locationId the curated home location to assign to every owned ship
   * @return the number of ships updated
   * @throws BadRequestException when the location does not exist or is not a home location
   * @throws de.greluc.krt.profit.basetool.backend.catalogue.api.LocationNotOfferedException when
   *     the location is hidden
   * @throws de.greluc.krt.profit.basetool.backend.hangar.api.ShipsBusyException when another write
   *     held one of the ships past the bound
   */
  @Transactional
  public int setHomeLocationForMyShips(@NotNull UUID userId, @NotNull UUID locationId) {
    Location location =
        OfferedLocations.requireOffered(
            locationRepository
                .findById(locationId)
                .orElseThrow(() -> new BadRequestException("Location not found")));
    if (!Boolean.TRUE.equals(location.getHomeLocation())) {
      throw new BadRequestException("Location is not a selectable home location");
    }
    shipLockWait.bounded(() -> shipRepository.lockIdsOwnedBy(List.of(userId)));
    int updated = shipRepository.setLocationForOwner(userId, location);
    if (updated > 0) {
      auditRecorder.record(
          HangarAuditEventType.HANGAR_HOME_LOCATION_SET,
          location.getId(),
          location.getName(),
          userId,
          AuditDetails.of("ships", updated));
      unitLiveSync.unitsChanged(shipRepository.findOrgUnitIdsByOwnerId(userId));
    }
    return updated;
  }
}
