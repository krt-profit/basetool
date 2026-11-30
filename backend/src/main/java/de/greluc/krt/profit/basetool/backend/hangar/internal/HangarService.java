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

import de.greluc.krt.profit.basetool.backend.admin.api.events.HangarNotices;
import de.greluc.krt.profit.basetool.backend.audit.api.AuditDetails;
import de.greluc.krt.profit.basetool.backend.audit.api.AuditRecorder;
import de.greluc.krt.profit.basetool.backend.audit.api.HangarAuditEventType;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ConceptShips;
import de.greluc.krt.profit.basetool.backend.catalogue.api.Location;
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
import de.greluc.krt.profit.basetool.backend.hangar.api.ShipOrigin;
import de.greluc.krt.profit.basetool.backend.hangar.api.ShipReadinessDto;
import de.greluc.krt.profit.basetool.backend.hangar.api.ShipRepository;
import de.greluc.krt.profit.basetool.backend.hangar.api.ShipRequestDto;
import de.greluc.krt.profit.basetool.backend.hangar.api.ShipUpdate;
import de.greluc.krt.profit.basetool.backend.hangar.internal.HangarRelocationGuard.LockedShips;
import de.greluc.krt.profit.basetool.backend.identity.api.User;
import de.greluc.krt.profit.basetool.backend.identity.api.UserRepository;
import de.greluc.krt.profit.basetool.backend.identity.api.UserService;
import de.greluc.krt.profit.basetool.backend.kernel.BadRequestException;
import de.greluc.krt.profit.basetool.backend.kernel.Entities;
import de.greluc.krt.profit.basetool.backend.kernel.LikePatterns;
import de.greluc.krt.profit.basetool.backend.kernel.NotFoundException;
import de.greluc.krt.profit.basetool.backend.kernel.OptimisticLock;
import de.greluc.krt.profit.basetool.backend.notification.api.events.ActorRef;
import de.greluc.krt.profit.basetool.backend.orgunit.api.OrgUnit;
import de.greluc.krt.profit.basetool.backend.scope.api.AccessGateService;
import de.greluc.krt.profit.basetool.backend.scope.api.OrgUnitStampingService;
import de.greluc.krt.profit.basetool.backend.scope.api.RequestScopeResolver;
import de.greluc.krt.profit.basetool.backend.scope.api.ScopePredicate;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.Unmodifiable;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Manages the personal hangar (ships per user).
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
  private final UserRepository userRepository;
  private final ShipTypeRepository shipTypeRepository;
  private final LocationRepository locationRepository;
  private final HangarShipRemoval shipRemoval;
  private final ShipLeavesMissionsObserver shipLeavesMissionsObserver;
  private final RequestScopeResolver requestScopeResolver;
  private final AccessGateService accessGateService;
  private final OrgUnitStampingService orgUnitStampingService;
  private final AuditRecorder auditRecorder;
  private final ApplicationEventPublisher eventPublisher;
  private final UserService userService;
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
   * Returns one page of the user's own ships and loaners in the personal-hangar order, optionally
   * filtered by ship-type or manufacturer name, by the fitted flag (REQ-HANGAR-002), by the
   * effective origin (REQ-HANGAR-017), by the kind of entry (REQ-HANGAR-042) and by the hide marks
   * (REQ-HANGAR-044). Ordering and filtering run in the repository across the whole fleet.
   *
   * @param userId owner id; only this user's ships are returned
   * @param search optional ship-type/manufacturer name filter; {@code null}/blank means no filter
   * @param fitted optional fitted filter; {@code null} means fitted and unfitted ships
   * @param origin optional origin filter; {@code null} means every origin
   * @param kind optional kind filter; {@code null} means the own ships and the loaners
   * @param visibility which entries the hide marks let through; {@code null} means the own ships
   *     and the shown loaners
   * @param pageable page request, unsorted (the query defines the order)
   * @return one ordered, optionally filtered page of the user's ships
   */
  public Page<Ship> getMyShipsFiltered(
      @NotNull UUID userId,
      @Nullable String search,
      @Nullable Boolean fitted,
      @Nullable ShipOrigin origin,
      @Nullable ShipKind kind,
      @Nullable LoanerVisibility visibility,
      @NotNull Pageable pageable) {
    String normalizedSearch =
        search == null || search.isBlank() ? null : LikePatterns.escape(search.trim());
    return shipRepository.findByOwnerIdFiltered(
        userId,
        normalizedSearch,
        fitted,
        origin,
        kind == null ? null : kind.loaners(),
        (visibility == null ? LoanerVisibility.SHOWN : visibility).hidden(),
        pageable);
  }

  /**
   * Returns how many ships and shown loaners the user holds and how many of them are fitted;
   * concept ships and hidden loaners count in neither (REQ-HANGAR-016, REQ-HANGAR-044).
   *
   * @param userId owner id
   * @return the user's hangar readiness
   */
  public ShipReadinessDto getMyReadiness(@NotNull UUID userId) {
    return shipRepository.readinessOf(userId);
  }

  /**
   * Updates a ship owned by {@code userId}, checking the optimistic-lock version when {@code
   * dto.version()} is non-null. An absent origin keeps the stored one; a changed origin is part of
   * the version and audited by its field name only (REQ-HANGAR-017). A ship of a concept type, or
   * retyped to one, reads {@code PLEDGE} and loses its fitted mark; a ship retyped to one leaves
   * the units of unfinished missions with the gap notice (REQ-HANGAR-006). A plain read of the
   * ship, which locks nothing, tells a loaner edit, which takes no loaner lock, from a ship edit,
   * which takes the member's loaner locks before it reads a ship type or locks a row
   * (REQ-HANGAR-036).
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
      return editShip(userId, ship, dto);
    }
    memberLoaners.lock(userId);
    UUID typeBefore = shipTypeIdOf(ship);
    ShipUpdate update = editShip(userId, ship, dto);
    if (!Objects.equals(typeBefore, shipTypeIdOf(update.ship()))) {
      memberLoaners.settle(userId, LoanerTrigger.SHIP_WRITE);
    }
    return update;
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
    if (!Objects.equals(oldShipTypeId, dto.shipTypeId())) {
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

    Ship saved = leavesMissions ? shipRepository.saveAndFlush(ship) : shipRepository.save(ship);
    if (!changed.isEmpty()) {
      auditRecorder.record(
          HangarAuditEventType.HANGAR_SHIP_UPDATED,
          saved.getId(),
          saved.getShipType().getName(),
          userId,
          LoanerAuditMarks.ofShip(saved, AuditDetails.of("changed", String.join(",", changed))));
      unitLiveSync.shipsChanged(Arrays.asList(saved.getOwningOrgUnit()));
    }
    int detached =
        leavesMissions
            ? shipLeavesMissionsObserver.shipLeaves(saved.getId(), ShipLeaveCause.NOT_FLIGHT_READY)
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
   * Changes the owning org unit of a ship owned by {@code userId} to one of the owner's direct
   * memberships or none (REQ-HANGAR-009). Guarded by the ship's unit counter alone, so it never
   * conflicts with an edit of the other fields (ADR-0258). An unchanged unit writes and records
   * nothing.
   *
   * @param userId calling user's id
   * @param shipId ship primary key
   * @param orgUnitId the new org unit, or {@code null} for none
   * @param owningOrgUnitVersion the unit counter the caller last saw
   * @return the ship as it is after the change
   * @throws NotFoundException when the ship does not exist
   * @throws AccessDeniedException when the calling user is not the owner
   * @throws BadRequestException when the target is not a direct membership of the owner
   * @throws ObjectOptimisticLockingFailureException when the unit counter is stale
   */
  @Transactional
  public Ship changeShipOrgUnit(
      @NotNull UUID userId,
      @NotNull UUID shipId,
      @Nullable UUID orgUnitId,
      long owningOrgUnitVersion) {
    return moveShip(userId, shipId, orgUnitId, owningOrgUnitVersion).ship();
  }

  /**
   * Changes the owning org unit of a member's ship on an admin's behalf to one of the member's
   * direct memberships or none, and tells the member when it moved (REQ-HANGAR-012). Same rules as
   * {@link #changeShipOrgUnit}.
   *
   * @param memberId the ship's owner
   * @param shipId ship primary key
   * @param orgUnitId the new org unit, or {@code null} for none
   * @param owningOrgUnitVersion the unit counter the admin last saw
   * @return the ship as it is after the change
   * @throws NotFoundException when the ship does not exist
   * @throws AccessDeniedException when the ship belongs to another member
   * @throws BadRequestException when the target is not a direct membership of the member
   * @throws ObjectOptimisticLockingFailureException when the unit counter is stale
   */
  @Transactional
  public Ship changeShipOrgUnitByAdmin(
      @NotNull UUID memberId,
      @NotNull UUID shipId,
      @Nullable UUID orgUnitId,
      long owningOrgUnitVersion) {
    ShipMove move = moveShip(memberId, shipId, orgUnitId, owningOrgUnitVersion);
    if (move.moved()) {
      adminNotifier.shipChanged(memberId, HangarChangeCode.ORG_UNIT_CHANGED, move.ship());
    }
    return move.ship();
  }

  /**
   * Moves one ship of {@code userId} to the target unit behind its unit counter and audits it.
   *
   * @param userId the ship's owner
   * @param shipId ship primary key
   * @param orgUnitId the new org unit, or {@code null} for none
   * @param owningOrgUnitVersion the unit counter the caller last saw
   * @return the ship after the change and whether it moved
   */
  private @NotNull ShipMove moveShip(
      @NotNull UUID userId,
      @NotNull UUID shipId,
      @Nullable UUID orgUnitId,
      long owningOrgUnitVersion) {
    Ship ship = Entities.require(shipRepository.findById(shipId), "Ship not found");
    ShipOwnership.requireOwner(ship, userId);
    relocationGuard.requireWritable(List.of(shipId));
    OrgUnit current = ship.getOwningOrgUnit();
    if (Objects.equals(current == null ? null : current.getId(), orgUnitId)) {
      return new ShipMove(ship, false);
    }
    OrgUnit target =
        orgUnitStampingService.resolveOwnerMembershipTarget(ship.getOwner(), orgUnitId);
    String from = orgUnitRef(current);
    String shipTypeName = ship.getShipType().getName();
    if (shipRepository.changeOwningOrgUnitIfVersionMatches(shipId, target, owningOrgUnitVersion)
        == 0) {
      throw new ObjectOptimisticLockingFailureException(Ship.class, shipId);
    }
    auditRecorder.record(
        HangarAuditEventType.HANGAR_SHIP_ORG_UNIT_CHANGED,
        shipId,
        shipTypeName,
        userId,
        LoanerAuditMarks.ofShip(
            ship, AuditDetails.of("from", from).with("to", orgUnitRef(target))));
    unitLiveSync.shipsChanged(Arrays.asList(current, target));
    return new ShipMove(Entities.require(shipRepository.findById(shipId), "Ship not found"), true);
  }

  /**
   * Changes the owning org unit of a selection of ships owned by {@code userId} to one of the
   * owner's direct memberships or none (REQ-HANGAR-010). The ships are locked in ascending id order
   * and checked before the first write, so a foreign or unknown ship refuses the whole selection;
   * ships already in the target are skipped. Each moved ship's unit counter goes up, and one
   * summary event is recorded when anything moved.
   *
   * @param userId calling user's id
   * @param shipIds the selected ships
   * @param orgUnitId the new org unit, or {@code null} for none
   * @return how many ships moved and how many were skipped
   * @throws NotFoundException when a selected ship does not exist
   * @throws AccessDeniedException when a selected ship belongs to another member
   * @throws BadRequestException when the target is not a direct membership of the owner
   */
  @Transactional
  public @NotNull ShipBulkOrgUnitResultDto bulkChangeShipOrgUnit(
      @NotNull UUID userId, @NotNull List<UUID> shipIds, @Nullable UUID orgUnitId) {
    return moveShips(userId, shipIds, orgUnitId).result();
  }

  /**
   * Changes the owning org unit of a selection of a member's ships on an admin's behalf to one of
   * the member's direct memberships or none, with the rules of {@link #bulkChangeShipOrgUnit}
   * (REQ-HANGAR-012). The member hears one notice: about the ship when one moved, a summary with
   * the count when several did, nothing when none did.
   *
   * @param memberId the ships' owner
   * @param shipIds the selected ships
   * @param orgUnitId the new org unit, or {@code null} for none
   * @return how many ships moved and how many were skipped
   * @throws NotFoundException when a selected ship does not exist
   * @throws AccessDeniedException when a selected ship belongs to another member
   * @throws BadRequestException when the target is not a direct membership of the member
   */
  @Transactional
  public @NotNull ShipBulkOrgUnitResultDto bulkChangeShipOrgUnitByAdmin(
      @NotNull UUID memberId, @NotNull List<UUID> shipIds, @Nullable UUID orgUnitId) {
    BulkMove move = moveShips(memberId, shipIds, orgUnitId);
    adminNotifier.shipsChanged(
        memberId,
        move.movedShips(),
        HangarChangeCode.ORG_UNIT_CHANGED,
        (count, actor) -> HangarNotices.shipsOrgUnitChanged(memberId, count, actor));
    return move.result();
  }

  /**
   * Moves the selected ships of {@code userId} to the target unit under sorted row locks and
   * records one summary event when anything moved.
   *
   * @param userId the ships' owner
   * @param shipIds the selected ships
   * @param orgUnitId the new org unit, or {@code null} for none
   * @return the ships that moved and the counts
   */
  private @NotNull BulkMove moveShips(
      @NotNull UUID userId, @NotNull List<UUID> shipIds, @Nullable UUID orgUnitId) {
    BulkShipSelection selection =
        BulkShipSelection.lock(
            shipRepository,
            userId,
            shipIds,
            ship -> !Objects.equals(orgUnitIdOf(ship.getOwningOrgUnit()), orgUnitId));
    List<Ship> moving = selection.changing();
    int skipped = selection.skipped();
    if (moving.isEmpty()) {
      return new BulkMove(List.of(), new ShipBulkOrgUnitResultDto(0, skipped));
    }
    OrgUnit target =
        orgUnitStampingService.resolveOwnerMembershipTarget(
            moving.getFirst().getOwner(), orgUnitId);
    List<OrgUnit> touched = new ArrayList<>();
    touched.add(target);
    moving.forEach(ship -> touched.add(ship.getOwningOrgUnit()));
    String from =
        moving.stream()
            .map(ship -> orgUnitRef(ship.getOwningOrgUnit()))
            .distinct()
            .sorted()
            .collect(Collectors.joining(","));
    for (Ship ship : moving) {
      ship.setOwningOrgUnit(target);
      ship.setOwningOrgUnitVersion(ship.getOwningOrgUnitVersion() + 1);
    }
    shipRepository.flush();
    auditRecorder.record(
        HangarAuditEventType.HANGAR_SHIPS_BULK_ORG_UNIT_CHANGED,
        null,
        null,
        userId,
        LoanerAuditMarks.ofShips(
            moving,
            AuditDetails.of("changed", moving.size())
                .with("skipped", skipped)
                .with("from", from)
                .with("to", orgUnitRef(target))));
    unitLiveSync.shipsChanged(touched);
    return new BulkMove(moving, new ShipBulkOrgUnitResultDto(moving.size(), skipped));
  }

  /**
   * The outcome of a single unit change.
   *
   * @param ship the ship as it is after the change
   * @param moved whether its unit changed
   */
  private record ShipMove(@NotNull Ship ship, boolean moved) {}

  /**
   * The outcome of a bulk unit change.
   *
   * @param movedShips the ships whose unit changed
   * @param result the changed and skipped counts
   */
  private record BulkMove(
      @NotNull List<Ship> movedShips, @NotNull ShipBulkOrgUnitResultDto result) {}

  /**
   * Reads an org unit's id without initialising a lazy reference.
   *
   * @param orgUnit the org unit, or {@code null}
   * @return its id, or {@code null} for none
   */
  private static @Nullable UUID orgUnitIdOf(@Nullable OrgUnit orgUnit) {
    return orgUnit == null ? null : orgUnit.getId();
  }

  /**
   * Renders an org unit for an audit detail as {@code kind:id}, or {@code none}.
   *
   * @param orgUnit the org unit, or {@code null}
   * @return the reference, free of names
   */
  private static @NotNull String orgUnitRef(@Nullable OrgUnit orgUnit) {
    return orgUnit == null ? "none" : orgUnit.getKind().name() + ":" + orgUnit.getId();
  }

  /**
   * Deletes a ship owned by {@code userId} after detaching it from any mission units; the member's
   * loaners follow (REQ-HANGAR-036).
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
    Ship ship = requireDeletable(userId, shipId);
    int detached = removeShip(userId, ship);
    memberLoaners.settle(userId, LoanerTrigger.SHIP_WRITE);
    return detached;
  }

  /**
   * Deletes a ship as {@link #deleteShip} does, for a batch of writes whose caller took the
   * member's loaner locks and settles the loaners once after the batch (REQ-HANGAR-036).
   *
   * @param userId calling user's id
   * @param shipId ship primary key
   * @return how many mission units the ship was detached from
   */
  @Transactional
  int deleteShipForBatch(@NotNull UUID userId, @NotNull UUID shipId) {
    return removeShip(userId, requireDeletable(userId, shipId));
  }

  /**
   * Loads a ship a delete names and checks that the caller may delete it.
   *
   * @param userId calling user's id
   * @param shipId ship primary key
   * @return the ship
   */
  private @NotNull Ship requireDeletable(@NotNull UUID userId, @NotNull UUID shipId) {
    Ship ship = Entities.require(shipRepository.findById(shipId), "Ship not found");
    ShipOwnership.requireOwner(ship, userId);
    LoanerWriteRules.requireDeletable(ship);
    return ship;
  }

  /**
   * Deletes a checked ship under the relocation lock and records it.
   *
   * @param userId calling user's id
   * @param ship the ship the caller may delete
   * @return how many mission units the ship was detached from
   */
  private int removeShip(@NotNull UUID userId, @NotNull Ship ship) {
    UUID shipId = ship.getId();
    relocationGuard.requireWritable(List.of(shipId));
    int detached = shipRemoval.remove(List.of(ship), ShipLeaveCause.DELETED);
    auditRecorder.record(
        HangarAuditEventType.HANGAR_SHIP_DELETED,
        shipId,
        ship.getShipType().getName(),
        userId,
        AuditDetails.of("detachedUnits", detached));
    return detached;
  }

  /**
   * Removes every ship a member owns („Hangar leeren"), with the unit-detach-then-delete sequence
   * of {@link #deleteShip}; the member's loaners leave with their granting ships (REQ-HANGAR-036).
   *
   * @param userId owning user's id
   */
  @Transactional
  public void deleteAllShipsForUser(@NotNull UUID userId) {
    memberLoaners.lock(userId);
    List<Ship> ships =
        shipRepository.findByOwnerId(userId).stream().filter(ship -> !ship.isLoaner()).toList();
    if (ships.isEmpty()) {
      log.debug("deleteAllShipsForUser: no ships found for user {}", userId);
    } else {
      log.info("deleteAllShipsForUser: unlinking {} ships for user {}", ships.size(), userId);
      int detached = shipRemoval.remove(ships, ShipLeaveCause.DELETED);
      auditRecorder.record(
          HangarAuditEventType.HANGAR_EMPTIED,
          null,
          null,
          userId,
          AuditDetails.of("ships", ships.size()).with("detachedUnits", detached));
      log.info("deleteAllShipsForUser: deleted {} ships for user {}", ships.size(), userId);
    }
    memberLoaners.settle(userId, LoanerTrigger.SHIP_WRITE);
  }

  /**
   * Clears the {@code fitted} flag on every ship of the units in the caller's scope in which the
   * caller holds officer reach; in the admin all-squadrons mode on every ship. Ships a pending
   * relocation locks for the caller stay as they are (REQ-PATCH-023).
   */
  @Transactional
  public void resetAllFittedStatus() {
    ScopePredicate scope = officerResetScope(requestScopeResolver.currentScopePredicate());
    List<ShipRepository.OwnerShipCount> fittedOwners = countFitted(scope, LockedShips.NONE);
    LockedShips locked =
        relocationGuard.lockedFor(
            fittedOwners.stream().map(ShipRepository.OwnerShipCount::getOwnerId).toList());
    List<ShipRepository.OwnerShipCount> perOwner =
        locked.owners().isEmpty() ? fittedOwners : countFitted(scope, locked);
    List<UUID> units =
        shipRepository.findFittedOrgUnitIdsScoped(
            scope.adminAllScope(),
            scope.activeOrgUnitId(),
            scope.memberOrgUnitIds(),
            locked.owners(),
            locked.before());
    int reset =
        shipRepository.resetAllFittedScoped(
            scope.adminAllScope(),
            scope.activeOrgUnitId(),
            scope.memberOrgUnitIds(),
            locked.owners(),
            locked.before());
    if (reset > 0) {
      auditRecorder.record(
          HangarAuditEventType.HANGAR_FITTED_RESET,
          null,
          null,
          null,
          AuditDetails.of("ships", reset).with("allUnits", scope.adminAllScope()));
      ActorRef actor = userService.currentActor();
      for (ShipRepository.OwnerShipCount owner : perOwner) {
        eventPublisher.publishEvent(
            HangarNotices.fittedReset(owner.getOwnerId(), owner.getShipCount(), actor));
      }
      unitLiveSync.unitsChanged(units);
    }
  }

  /**
   * Counts the fitted ships per owner that a fitted reset in {@code scope} clears.
   *
   * @param scope the reset's scope
   * @param locked the ships the reset leaves out
   * @return one row per owner with at least one such ship
   */
  private @NotNull List<ShipRepository.OwnerShipCount> countFitted(
      @NotNull ScopePredicate scope, @NotNull LockedShips locked) {
    return shipRepository.countFittedByOwnerScoped(
        scope.adminAllScope(),
        scope.activeOrgUnitId(),
        scope.memberOrgUnitIds(),
        locked.owners(),
        locked.before());
  }

  /**
   * Narrows {@code scope} to the units in which the caller holds officer reach; the admin all-scope
   * stays as it is.
   */
  private @NotNull ScopePredicate officerResetScope(@NotNull ScopePredicate scope) {
    if (scope.adminAllScope()) {
      return scope;
    }
    Set<UUID> candidates =
        scope.activeOrgUnitId() == null
            ? scope.memberOrgUnitIds()
            : Set.of(scope.activeOrgUnitId());
    return new ScopePredicate(
        false,
        null,
        candidates.stream()
            .filter(accessGateService::canActAsOfficerIn)
            .collect(Collectors.toSet()));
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
   *     the location is hidden or reference-only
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
