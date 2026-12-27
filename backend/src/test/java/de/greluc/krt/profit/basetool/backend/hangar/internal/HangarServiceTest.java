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

import static de.greluc.krt.profit.basetool.backend.support.OrgUnitFixtures.squadron;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.*;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;

import de.greluc.krt.profit.basetool.backend.audit.api.AuditService;
import de.greluc.krt.profit.basetool.backend.audit.api.HangarAuditEventType;
import de.greluc.krt.profit.basetool.backend.catalogue.api.Location;
import de.greluc.krt.profit.basetool.backend.catalogue.api.LocationNotOfferedException;
import de.greluc.krt.profit.basetool.backend.catalogue.api.LocationReferenceDto;
import de.greluc.krt.profit.basetool.backend.catalogue.api.LocationRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.api.PlaceFixtures;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipType;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipTypeRepository;
import de.greluc.krt.profit.basetool.backend.hangar.api.LoanerVisibility;
import de.greluc.krt.profit.basetool.backend.hangar.api.Ship;
import de.greluc.krt.profit.basetool.backend.hangar.api.ShipLeaveCause;
import de.greluc.krt.profit.basetool.backend.hangar.api.ShipLeavesMissionsObserver;
import de.greluc.krt.profit.basetool.backend.hangar.api.ShipLoadoutCount;
import de.greluc.krt.profit.basetool.backend.hangar.api.ShipLoadoutObserver;
import de.greluc.krt.profit.basetool.backend.hangar.api.ShipOrigin;
import de.greluc.krt.profit.basetool.backend.hangar.api.ShipReadinessDto;
import de.greluc.krt.profit.basetool.backend.hangar.api.ShipRepository;
import de.greluc.krt.profit.basetool.backend.hangar.api.ShipRequestDto;
import de.greluc.krt.profit.basetool.backend.hangar.api.ShipUpdate;
import de.greluc.krt.profit.basetool.backend.identity.api.User;
import de.greluc.krt.profit.basetool.backend.identity.api.UserService;
import de.greluc.krt.profit.basetool.backend.kernel.BadRequestException;
import de.greluc.krt.profit.basetool.backend.notification.api.events.ActorRef;
import de.greluc.krt.profit.basetool.backend.notification.api.events.NoticeEvent;
import de.greluc.krt.profit.basetool.backend.scope.api.OrgUnitStampingService;
import de.greluc.krt.profit.basetool.backend.support.GrantedShipLocks;
import jakarta.persistence.EntityManager;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.orm.ObjectOptimisticLockingFailureException;

@ExtendWith(MockitoExtension.class)
class HangarServiceTest {

  @Mock private ShipRepository shipRepository;
  @Mock private ShipTypeRepository shipTypeRepository;
  @Mock private LocationRepository locationRepository;
  @Mock private ShipLeavesMissionsObserver shipLeavesMissionsObserver;
  @Mock private ShipLoadoutObserver shipLoadoutObserver;
  @Mock private EntityManager entityManager;
  @Mock private de.greluc.krt.profit.basetool.backend.identity.api.UserRepository userRepository;
  @Mock private OrgUnitStampingService orgUnitStampingService;
  @Mock private AuditService auditService;
  @Mock private ApplicationEventPublisher eventPublisher;
  @Mock private UserService userService;
  @Mock private HangarUnitLiveSync unitLiveSync;
  @Mock private HangarRelocationGuard relocationGuard;
  @Mock private MemberLoaners memberLoaners;

  private HangarService hangarService;

  @BeforeEach
  void setUp() {
    lenient().when(shipLoadoutObserver.shipsLeave(any())).thenReturn(Map.of());
    lenient().when(shipLoadoutObserver.typeChanged(any())).thenReturn(ShipLoadoutCount.NONE);
    hangarService =
        new HangarService(
            shipRepository,
            new GrantedShipLocks(),
            userRepository,
            shipTypeRepository,
            locationRepository,
            new HangarShipRemoval(
                shipLeavesMissionsObserver,
                shipLoadoutObserver,
                entityManager,
                shipRepository,
                unitLiveSync,
                new LostLoadoutNotices(userService, eventPublisher)),
            shipLeavesMissionsObserver,
            shipLoadoutObserver,
            orgUnitStampingService,
            auditService,
            unitLiveSync,
            new HangarAdminNotifier(userService, eventPublisher),
            relocationGuard,
            memberLoaners);
  }

  @Test
  void testUpdateShipOptimisticLocking_ThrowsWhenVersionsDiffer() {
    UUID userId = UUID.randomUUID();
    UUID shipId = UUID.randomUUID();

    User owner = new User();
    owner.setId(userId);

    Ship ship = new Ship();
    ship.setId(shipId);
    ship.setVersion(1L);
    ship.setOwner(owner);

    when(shipRepository.findById(shipId)).thenReturn(Optional.of(ship));

    ShipRequestDto request =
        new ShipRequestDto("Test", UUID.randomUUID(), "LTI", null, false, 0L, null, null);

    assertThrows(
        ObjectOptimisticLockingFailureException.class,
        () -> hangarService.updateShip(userId, shipId, request));
  }

  @Test
  void getMyShipsFiltered_delegatesToRepositoryWithTrimmedSearchAndFittedFilter() {
    UUID userId = UUID.randomUUID();
    Pageable pageable = PageRequest.of(0, 50);
    Page<Ship> page = new PageImpl<>(List.of(new Ship()));
    when(shipRepository.findByOwnerIdFiltered(
            userId, "Cutlass", true, null, null, false, null, pageable))
        .thenReturn(page);

    Page<Ship> result =
        hangarService.getMyShipsFiltered(
            userId, new OwnShipFilter("  Cutlass  ", true, null, null, null, null), pageable);

    assertEquals(page, result);
    verify(shipRepository)
        .findByOwnerIdFiltered(userId, "Cutlass", true, null, null, false, null, pageable);
  }

  @Test
  void getMyShipsFiltered_normalisesBlankSearchToNull() {
    UUID userId = UUID.randomUUID();
    Pageable pageable = PageRequest.of(0, 50);
    Page<Ship> page = new PageImpl<>(List.of());
    when(shipRepository.findByOwnerIdFiltered(
            userId, null, null, null, null, false, null, pageable))
        .thenReturn(page);

    hangarService.getMyShipsFiltered(
        userId, new OwnShipFilter("   ", null, null, null, null, null), pageable);

    verify(shipRepository)
        .findByOwnerIdFiltered(userId, null, null, null, null, false, null, pageable);
  }

  /** The location filter reaches the list, the readiness and the offered places unchanged. */
  @Test
  void theLocationFilterReachesTheRepository() {
    UUID userId = UUID.randomUUID();
    UUID locationId = UUID.randomUUID();
    Pageable pageable = PageRequest.of(0, 50);
    Page<Ship> page = new PageImpl<>(List.of(new Ship()));
    List<LocationReferenceDto> places = List.of(new LocationReferenceDto(locationId, "Orison"));
    when(shipRepository.findByOwnerIdFiltered(
            userId, null, null, null, null, false, locationId, pageable))
        .thenReturn(page);
    when(shipRepository.readinessOf(userId, locationId)).thenReturn(new ShipReadinessDto(3, 1));
    when(shipRepository.findLocationsByOwnerId(userId, false)).thenReturn(places);
    when(shipRepository.findLocationsByOwnerId(userId, null)).thenReturn(List.of());

    assertEquals(
        page,
        hangarService.getMyShipsFiltered(
            userId, new OwnShipFilter(null, null, null, null, null, locationId), pageable));
    assertEquals(3, hangarService.getMyReadiness(userId, locationId).total());
    assertEquals(places, hangarService.getMyShipLocations(userId, null));
    assertEquals(List.of(), hangarService.getMyShipLocations(userId, LoanerVisibility.ALL));
  }

  @Test
  void getMyReadiness_readsTheOwnersCountsFromOneAggregate() {
    UUID userId = UUID.randomUUID();
    when(shipRepository.readinessOf(userId, null)).thenReturn(new ShipReadinessDto(13, 9));

    ShipReadinessDto result = hangarService.getMyReadiness(userId, null);

    assertEquals(13, result.total());
    assertEquals(9, result.fitted());
    verify(shipRepository).readinessOf(userId, null);
  }

  @Test
  void deleteAllShipsForUser_DeletesAllShipsAndUnlinksUnits() {
    UUID userId = UUID.randomUUID();
    UUID shipId1 = UUID.randomUUID();
    UUID shipId2 = UUID.randomUUID();

    Ship ship1 = new Ship();
    ship1.setId(shipId1);
    Ship ship2 = new Ship();
    ship2.setId(shipId2);

    when(shipRepository.lockAllOwnedByOrderById(userId)).thenReturn(List.of(ship1, ship2));
    List<UUID> shipIds = List.of(shipId1, shipId2);
    when(shipLeavesMissionsObserver.shipsLeave(shipIds, ShipLeaveCause.DELETED)).thenReturn(1);

    hangarService.deleteAllShipsForUser(userId);

    verify(shipLeavesMissionsObserver).shipsLeave(shipIds, ShipLeaveCause.DELETED);
    verify(entityManager, times(1)).flush();
    verify(shipRepository, times(1)).deleteAll(List.of(ship1, ship2));
    verify(auditService)
        .record(
            eq(HangarAuditEventType.HANGAR_EMPTIED),
            isNull(),
            isNull(),
            eq(userId),
            argThat(d -> d.toString().contains("detachedUnits=1")));
  }

  @Test
  void deleteAllShipsForUser_NoShips_DoesNothing() {
    UUID userId = UUID.randomUUID();
    when(shipRepository.lockAllOwnedByOrderById(userId)).thenReturn(List.of());

    hangarService.deleteAllShipsForUser(userId);

    verify(shipLeavesMissionsObserver, never()).shipsLeave(any(), any());
    verify(shipRepository, never()).deleteAll(anyList());
    verify(entityManager, never()).flush();
    verifyNoInteractions(auditService);
  }

  @Test
  void deleteAllShipsForUser_OnlyDeletesOwnShips() {
    UUID userId = UUID.randomUUID();
    UUID otherUserId = UUID.randomUUID();
    UUID shipId = UUID.randomUUID();

    Ship ship = new Ship();
    ship.setId(shipId);

    when(shipRepository.lockAllOwnedByOrderById(userId)).thenReturn(List.of(ship));

    hangarService.deleteAllShipsForUser(userId);

    verify(shipRepository, times(1)).lockAllOwnedByOrderById(userId);
    verify(shipRepository, never()).lockAllOwnedByOrderById(otherUserId);
    verify(shipRepository, times(1)).deleteAll(List.of(ship));
  }

  @Test
  void testUpdateShipOptimisticLocking_SucceedsWhenVersionsMatch() {
    UUID userId = UUID.randomUUID();
    UUID shipId = UUID.randomUUID();
    UUID typeId = UUID.randomUUID();

    User owner = new User();
    owner.setId(userId);

    Ship ship = new Ship();
    ship.setId(shipId);
    ship.setVersion(1L);
    ship.setOwner(owner);

    ShipType type = new ShipType();
    type.setP4kUuid(UUID.randomUUID());
    type.setId(typeId);
    ship.setShipType(type);

    when(shipRepository.findById(shipId)).thenReturn(Optional.of(ship));
    when(shipTypeRepository.findById(typeId)).thenReturn(Optional.of(type));
    when(shipRepository.save(any(Ship.class))).thenReturn(ship);

    ShipRequestDto request = new ShipRequestDto("Test", typeId, "LTI", null, false, 1L, null, null);

    hangarService.updateShip(userId, shipId, request);

    verify(shipRepository, times(1)).save(ship);
    verify(auditService)
        .record(eq(HangarAuditEventType.HANGAR_SHIP_UPDATED), eq(shipId), any(), eq(userId), any());
  }

  @Test
  void updateShip_withNoChangedField_recordsNothing() {
    UUID userId = UUID.randomUUID();
    UUID shipId = UUID.randomUUID();
    UUID typeId = UUID.randomUUID();
    User owner = new User();
    owner.setId(userId);
    ShipType type = new ShipType();
    type.setP4kUuid(UUID.randomUUID());
    type.setId(typeId);
    Ship ship = new Ship();
    ship.setId(shipId);
    ship.setOwner(owner);
    ship.setShipType(type);
    ship.setName("Test");
    ship.setInsurance("LTI");
    when(shipRepository.findById(shipId)).thenReturn(Optional.of(ship));
    when(shipTypeRepository.findById(typeId)).thenReturn(Optional.of(type));
    when(shipRepository.save(any(Ship.class))).thenReturn(ship);

    hangarService.updateShip(
        userId, shipId, new ShipRequestDto("Test", typeId, "LTI", null, false, null, null, null));

    verifyNoInteractions(auditService);
    verifyNoInteractions(unitLiveSync);
  }

  @Test
  void deleteShip_detachesUnitsAndRecordsBothTrails() {
    UUID userId = UUID.randomUUID();
    UUID shipId = UUID.randomUUID();
    User owner = new User();
    owner.setId(userId);
    ShipType type = new ShipType();
    type.setP4kUuid(UUID.randomUUID());
    type.setName("Cutlass Black");
    Ship ship = new Ship();
    ship.setId(shipId);
    ship.setOwner(owner);
    ship.setShipType(type);
    ship.setName("Private free-text name");
    de.greluc.krt.profit.basetool.backend.orgunit.api.Squadron unit = squadron(UUID.randomUUID());
    ship.setOwningOrgUnit(unit);
    when(shipRepository.lockAllByIdOrderById(List.of(shipId))).thenReturn(List.of(ship));
    when(shipLeavesMissionsObserver.shipsLeave(List.of(shipId), ShipLeaveCause.DELETED))
        .thenReturn(1);

    hangarService.deleteShip(userId, shipId);

    verify(unitLiveSync).shipsChanged(List.of(unit));

    verify(shipLeavesMissionsObserver).shipsLeave(List.of(shipId), ShipLeaveCause.DELETED);
    verify(auditService)
        .record(
            eq(HangarAuditEventType.HANGAR_SHIP_DELETED),
            eq(shipId),
            eq("Cutlass Black"),
            eq(userId),
            argThat(d -> d.toString().contains("detachedUnits=1")));
  }

  private static final ActorRef ACTOR = new ActorRef(UUID.randomUUID(), "Ada");

  private List<NoticeEvent> published(int expected) {
    ArgumentCaptor<Object> captured = ArgumentCaptor.forClass(Object.class);
    verify(eventPublisher, times(expected)).publishEvent(captured.capture());
    return captured.getAllValues().stream().map(NoticeEvent.class::cast).toList();
  }

  @Test
  void anAdminsShipChangesTellTheMember() {
    UUID member = UUID.randomUUID();
    UUID shipId = UUID.randomUUID();
    ShipType type = new ShipType();
    type.setP4kUuid(UUID.randomUUID());
    type.setName("Cutlass Black");
    Ship ship = new Ship();
    ship.setId(shipId);
    ship.setShipType(type);
    HangarService spied = org.mockito.Mockito.spy(hangarService);
    org.mockito.Mockito.doReturn(new ShipUpdate(ship, 0))
        .when(spied)
        .updateShip(any(), any(), any());
    org.mockito.Mockito.doReturn(0).when(spied).deleteShip(any(), any());
    when(shipRepository.findById(shipId)).thenReturn(Optional.of(ship));
    when(userService.currentActor()).thenReturn(ACTOR);
    ShipRequestDto dto =
        new ShipRequestDto(
            "Test", UUID.randomUUID(), "LTI", null, false, null, null, ShipOrigin.PLEDGE);
    stubAdminAddFor(member, dto, ship);

    spied.addShipByAdmin(member, dto);
    spied.updateShipByAdmin(member, shipId, dto);
    spied.deleteShipByAdmin(member, shipId);

    List<NoticeEvent> sent = published(3);
    assertEquals(
        List.of("ADDED", "UPDATED", "DELETED"),
        sent.stream().map(e -> e.renderParams().get("changeCode")).toList());
    assertEquals(member, sent.getFirst().contextRecipientUserId());
    assertEquals("Cutlass Black", sent.getFirst().renderParams().get("shipType"));
    assertEquals("Ada", sent.getFirst().renderParams().get("actor"));
  }

  @Test
  void anAdminChangingTheirOwnHangarTellsNobody() {
    UUID shipId = UUID.randomUUID();
    Ship ship = new Ship();
    ship.setId(shipId);
    ShipType type = new ShipType();
    type.setP4kUuid(UUID.randomUUID());
    type.setName("Cutlass Black");
    ship.setShipType(type);
    when(userService.currentActor()).thenReturn(ACTOR);
    ShipRequestDto dto =
        new ShipRequestDto(
            "Test", UUID.randomUUID(), "LTI", null, false, null, null, ShipOrigin.PLEDGE);
    stubAdminAddFor(ACTOR.id(), dto, ship);

    hangarService.addShipByAdmin(ACTOR.id(), dto);

    verify(eventPublisher, never()).publishEvent(any(Object.class));
  }

  @Test
  void anAdminsShipForAMemberTakesTheUnitFromTheMembersMembershipsOnly() {
    UUID member = UUID.randomUUID();
    UUID picked = UUID.randomUUID();
    Ship ship = new Ship();
    ShipType type = new ShipType();
    type.setP4kUuid(UUID.randomUUID());
    type.setName("Cutlass Black");
    ship.setShipType(type);
    when(userService.currentActor()).thenReturn(ACTOR);
    ShipRequestDto dto =
        new ShipRequestDto(
            "Test", UUID.randomUUID(), "LTI", null, false, null, picked, ShipOrigin.PLEDGE);
    User owner = stubAdminAddFor(member, dto, ship);

    hangarService.addShipByAdmin(member, dto);

    verify(orgUnitStampingService).resolveOrgUnitForAdminOnBehalf(owner, picked);
    verify(orgUnitStampingService, never()).resolveOrgUnitForPickerOutputNullable(any(), any());
  }

  /**
   * Stubs the create path of an admin's add for a member: the member, the unit resolved from the
   * member's memberships (none here), the ship type and the save, which returns {@code saved}.
   *
   * @param memberId the hangar's owner
   * @param dto the add request
   * @param saved the ship the save returns
   * @return the stubbed member
   */
  private User stubAdminAddFor(UUID memberId, ShipRequestDto dto, Ship saved) {
    User owner = new User();
    owner.setId(memberId);
    when(userRepository.findPlainById(memberId)).thenReturn(Optional.of(owner));
    when(orgUnitStampingService.resolveOrgUnitForAdminOnBehalf(owner, dto.owningOrgUnitId()))
        .thenReturn(null);
    when(shipTypeRepository.findById(dto.shipTypeId()))
        .thenReturn(Optional.of(saved.getShipType()));
    when(shipRepository.save(any(Ship.class))).thenReturn(saved);
    return owner;
  }

  @Test
  void addShip_delegatesPickerResolutionToOwnerScopeService() {
    java.util.UUID userId = java.util.UUID.randomUUID();
    java.util.UUID shipTypeId = java.util.UUID.randomUUID();
    java.util.UUID pickedOrgUnitId = java.util.UUID.randomUUID();

    de.greluc.krt.profit.basetool.backend.identity.api.User user =
        new de.greluc.krt.profit.basetool.backend.identity.api.User();
    user.setId(userId);

    ShipType shipType = new ShipType();
    shipType.setId(shipTypeId);
    shipType.setP4kUuid(UUID.randomUUID());

    de.greluc.krt.profit.basetool.backend.orgunit.api.Squadron resolved = squadron(pickedOrgUnitId);

    org.mockito.Mockito.when(userRepository.findPlainById(userId))
        .thenReturn(java.util.Optional.of(user));
    org.mockito.Mockito.when(shipTypeRepository.findById(shipTypeId))
        .thenReturn(java.util.Optional.of(shipType));
    org.mockito.Mockito.when(
            orgUnitStampingService.resolveOrgUnitForPickerOutputNullable(user, pickedOrgUnitId))
        .thenReturn(resolved);
    org.mockito.Mockito.when(shipRepository.save(any(Ship.class)))
        .thenAnswer(i -> i.getArguments()[0]);

    ShipRequestDto request =
        new ShipRequestDto(
            "Picker Ship",
            shipTypeId,
            "LTI",
            null,
            false,
            null,
            pickedOrgUnitId,
            ShipOrigin.PLEDGE);

    Ship saved = hangarService.addShip(userId, request);

    org.junit.jupiter.api.Assertions.assertSame(
        resolved,
        saved.getOwningOrgUnit(),
        "picker output must flow through"
            + " OrgUnitStampingService.resolveOrgUnitForPickerOutputNullable");
    verify(unitLiveSync).shipsChanged(List.of(resolved));
  }

  @Test
  void addShip_membershiplessUser_savesOwnerlessShip() {
    UUID userId = UUID.randomUUID();
    UUID shipTypeId = UUID.randomUUID();
    de.greluc.krt.profit.basetool.backend.identity.api.User user =
        new de.greluc.krt.profit.basetool.backend.identity.api.User();
    user.setId(userId);
    ShipType shipType = new ShipType();
    shipType.setId(shipTypeId);
    shipType.setP4kUuid(UUID.randomUUID());

    org.mockito.Mockito.when(userRepository.findPlainById(userId))
        .thenReturn(java.util.Optional.of(user));
    org.mockito.Mockito.when(shipTypeRepository.findById(shipTypeId))
        .thenReturn(java.util.Optional.of(shipType));
    org.mockito.Mockito.when(
            orgUnitStampingService.resolveOrgUnitForPickerOutputNullable(user, null))
        .thenReturn(null);
    org.mockito.Mockito.when(shipRepository.save(any(Ship.class)))
        .thenAnswer(i -> i.getArguments()[0]);

    ShipRequestDto request =
        new ShipRequestDto(
            "Ownerless Ship", shipTypeId, "LTI", null, false, null, null, ShipOrigin.PLEDGE);

    Ship saved = hangarService.addShip(userId, request);

    org.junit.jupiter.api.Assertions.assertNull(
        saved.getOwningOrgUnit(), "a membershipless user's ship must be ownerless (null org unit)");
    verify(unitLiveSync).shipsChanged(java.util.Collections.singletonList(null));
    org.junit.jupiter.api.Assertions.assertSame(
        user, saved.getOwner(), "the ship is still attributable through its per-user owner");
  }

  @Test
  void setHomeLocationForMyShips_validHomeLocation_setsAndReturnsCount() {
    UUID userId = UUID.randomUUID();
    UUID locationId = UUID.randomUUID();
    Location location = new Location();
    location.setId(locationId);
    location.setHomeLocation(true);
    location.setHidden(false);

    when(locationRepository.findById(locationId)).thenReturn(Optional.of(location));
    when(shipRepository.setLocationForOwner(userId, location)).thenReturn(3);

    int updated = hangarService.setHomeLocationForMyShips(userId, locationId);

    assertEquals(3, updated);
    verify(shipRepository, times(1)).setLocationForOwner(userId, location);
    verify(auditService)
        .record(
            eq(HangarAuditEventType.HANGAR_HOME_LOCATION_SET),
            eq(locationId),
            any(),
            eq(userId),
            any());
  }

  @Test
  void setHomeLocationForMyShips_nonHomeLocation_throwsBadRequestAndDoesNotUpdate() {
    UUID userId = UUID.randomUUID();
    UUID locationId = UUID.randomUUID();
    Location location = new Location();
    location.setId(locationId);
    location.setHomeLocation(false);
    location.setHidden(false);

    when(locationRepository.findById(locationId)).thenReturn(Optional.of(location));

    assertThrows(
        BadRequestException.class,
        () -> hangarService.setHomeLocationForMyShips(userId, locationId));
    verify(shipRepository, never()).setLocationForOwner(any(), any());
  }

  @Test
  void setHomeLocationForMyShips_homeLocationNoPickerOffers_isRefused() {
    Location location = PlaceFixtures.hiddenPlace();
    UUID userId = UUID.randomUUID();
    location.setHomeLocation(true);
    when(locationRepository.findById(location.getId())).thenReturn(Optional.of(location));

    assertThrows(
        LocationNotOfferedException.class,
        () -> hangarService.setHomeLocationForMyShips(userId, location.getId()));
    verify(shipRepository, never()).setLocationForOwner(any(), any());
  }

  @Test
  void addShip_onAPlaceNoPickerOffers_isRefused() {
    Location location = PlaceFixtures.hiddenPlace();
    UUID userId = UUID.randomUUID();
    UUID shipTypeId = UUID.randomUUID();
    User user = new User();
    user.setId(userId);
    ShipType shipType = new ShipType();
    shipType.setP4kUuid(UUID.randomUUID());
    shipType.setId(shipTypeId);
    when(userRepository.findPlainById(userId)).thenReturn(Optional.of(user));
    when(shipTypeRepository.findById(shipTypeId)).thenReturn(Optional.of(shipType));
    when(locationRepository.findById(location.getId())).thenReturn(Optional.of(location));

    ShipRequestDto request =
        new ShipRequestDto(
            "Ship", shipTypeId, "LTI", location.getId(), false, null, null, ShipOrigin.PLEDGE);

    assertThrows(LocationNotOfferedException.class, () -> hangarService.addShip(userId, request));
    verify(shipRepository, never()).save(any(Ship.class));
  }

  @Test
  void updateShip_keepingAPlaceNoPickerOffers_saves() {
    Location location = PlaceFixtures.hiddenPlace();
    Ship ship = ownShipOn(location);
    UUID userId = ship.getOwner().getId();
    when(locationRepository.findById(location.getId())).thenReturn(Optional.of(location));
    when(shipRepository.save(any(Ship.class))).thenReturn(ship);

    hangarService.updateShip(
        userId,
        ship.getId(),
        new ShipRequestDto(
            "Test", ship.getShipType().getId(), "LTI", location.getId(), false, null, null, null));

    verify(shipRepository).save(ship);
    assertSame(location, ship.getLocation());
  }

  @Test
  void updateShip_movingOntoAPlaceNoPickerOffers_isRefused() {
    Location location = PlaceFixtures.hiddenPlace();
    Ship ship = ownShipOn(PlaceFixtures.offeredPlace());
    UUID userId = ship.getOwner().getId();
    when(locationRepository.findById(location.getId())).thenReturn(Optional.of(location));

    ShipRequestDto request =
        new ShipRequestDto(
            "Test", ship.getShipType().getId(), "LTI", location.getId(), false, null, null, null);

    assertThrows(
        LocationNotOfferedException.class,
        () -> hangarService.updateShip(userId, ship.getId(), request));
    verify(shipRepository, never()).save(any(Ship.class));
  }

  /**
   * Stubs an owned ship on a place, with its type, for the update tests.
   *
   * @param location the ship's current place
   * @return the ship
   */
  private Ship ownShipOn(Location location) {
    User owner = new User();
    owner.setId(UUID.randomUUID());
    ShipType type = new ShipType();
    type.setP4kUuid(UUID.randomUUID());
    type.setId(UUID.randomUUID());
    Ship ship = new Ship();
    ship.setId(UUID.randomUUID());
    ship.setOwner(owner);
    ship.setShipType(type);
    ship.setName("Test");
    ship.setInsurance("LTI");
    ship.setLocation(location);
    when(shipRepository.findById(ship.getId())).thenReturn(Optional.of(ship));
    when(shipTypeRepository.findById(type.getId())).thenReturn(Optional.of(type));
    return ship;
  }

  @ParameterizedTest
  @org.junit.jupiter.params.provider.NullSource
  @org.junit.jupiter.params.provider.EnumSource(value = ShipOrigin.class, names = "UNKNOWN")
  void addShip_withoutAChosenOrigin_isRefused(ShipOrigin origin) {
    UUID userId = UUID.randomUUID();
    ShipRequestDto request =
        new ShipRequestDto("Ship", UUID.randomUUID(), "LTI", null, false, null, null, origin);

    assertThrows(BadRequestException.class, () -> hangarService.addShip(userId, request));
    assertThrows(BadRequestException.class, () -> hangarService.addShipByAdmin(userId, request));
    verify(shipRepository, never()).save(any(Ship.class));
  }

  @Test
  void addShip_storesTheChosenOrigin() {
    UUID userId = UUID.randomUUID();
    UUID shipTypeId = UUID.randomUUID();
    stubCreateFor(userId, shipTypeId);
    when(orgUnitStampingService.resolveOrgUnitForPickerOutputNullable(any(), isNull()))
        .thenReturn(null);

    Ship saved =
        hangarService.addShip(
            userId,
            new ShipRequestDto(
                "Ship", shipTypeId, "LTI", null, false, null, null, ShipOrigin.IN_GAME));

    assertEquals(ShipOrigin.IN_GAME, saved.effectiveOrigin());
    assertEquals(false, saved.isOriginLocked());
  }

  @Test
  void addShipForClient_withoutAnOrigin_storesUnknown() {
    UUID userId = UUID.randomUUID();
    UUID shipTypeId = UUID.randomUUID();
    stubCreateFor(userId, shipTypeId);

    Ship saved =
        hangarService.addShipForClient(
            userId, new ShipRequestDto("Ship", shipTypeId, "LTI", null, false, null, null, null));

    assertEquals(ShipOrigin.UNKNOWN, saved.effectiveOrigin());
  }

  @Test
  void updateShip_changesTheOrigin_andAuditsTheFieldNameWithoutTheValue() {
    Ship ship = ownShipOn(null);
    when(shipRepository.save(any(Ship.class))).thenReturn(ship);

    hangarService.updateShip(
        ship.getOwner().getId(),
        ship.getId(),
        new ShipRequestDto(
            "Test",
            ship.getShipType().getId(),
            "LTI",
            null,
            false,
            null,
            null,
            ShipOrigin.IN_GAME));

    assertEquals(ShipOrigin.IN_GAME, ship.getOrigin());
    verify(auditService)
        .record(
            eq(HangarAuditEventType.HANGAR_SHIP_UPDATED),
            eq(ship.getId()),
            any(),
            eq(ship.getOwner().getId()),
            argThat(
                d -> d.toString().contains("changed=origin") && !d.toString().contains("IN_GAME")));
  }

  @Test
  void updateShip_withoutAnOrigin_keepsTheStoredOne() {
    Ship ship = ownShipOn(null);
    ship.setOrigin(ShipOrigin.IN_GAME);
    when(shipRepository.save(any(Ship.class))).thenReturn(ship);

    hangarService.updateShip(
        ship.getOwner().getId(),
        ship.getId(),
        new ShipRequestDto(
            "Test", ship.getShipType().getId(), "LTI", null, false, null, null, null));

    assertEquals(ShipOrigin.IN_GAME, ship.getOrigin());
    verifyNoInteractions(auditService);
  }

  @ParameterizedTest
  @org.junit.jupiter.params.provider.EnumSource(
      value = ShipOrigin.class,
      names = {"IN_GAME", "UNKNOWN"})
  void updateShip_onALockedShip_refusesAnotherOrigin(ShipOrigin origin) {
    User owner = new User();
    owner.setId(UUID.randomUUID());
    Ship ship = new Ship();
    ship.setId(UUID.randomUUID());
    ship.setOwner(owner);
    ship.setOriginLocked(true);
    when(shipRepository.findById(ship.getId())).thenReturn(Optional.of(ship));

    ShipRequestDto request =
        new ShipRequestDto("Test", UUID.randomUUID(), "LTI", null, false, null, null, origin);

    assertThrows(
        BadRequestException.class,
        () -> hangarService.updateShip(ship.getOwner().getId(), ship.getId(), request));
    verify(shipRepository, never()).save(any(Ship.class));
  }

  @Test
  void updateShip_onALockedShip_takesPledgeAsNoChange() {
    Ship ship = ownShipOn(null);
    ship.setOriginLocked(true);
    when(shipRepository.save(any(Ship.class))).thenReturn(ship);

    hangarService.updateShip(
        ship.getOwner().getId(),
        ship.getId(),
        new ShipRequestDto(
            "Test", ship.getShipType().getId(), "LTI", null, false, null, null, ShipOrigin.PLEDGE));

    assertEquals(ShipOrigin.UNKNOWN, ship.getOrigin());
    assertEquals(ShipOrigin.PLEDGE, ship.effectiveOrigin());
    verifyNoInteractions(auditService);
  }

  /**
   * Stubs the create path of an add without a unit: the owner, the ship type and a save that
   * returns the saved ship.
   *
   * @param userId the owner
   * @param shipTypeId the ship type
   */
  private void stubCreateFor(UUID userId, UUID shipTypeId) {
    User user = new User();
    user.setId(userId);
    ShipType type = new ShipType();
    type.setP4kUuid(UUID.randomUUID());
    type.setId(shipTypeId);
    when(userRepository.findPlainById(userId)).thenReturn(Optional.of(user));
    when(shipTypeRepository.findById(shipTypeId)).thenReturn(Optional.of(type));
    when(shipRepository.save(any(Ship.class))).thenAnswer(i -> i.getArguments()[0]);
  }

  @Test
  void setHomeLocationForMyShips_missingLocation_throwsBadRequest() {
    UUID userId = UUID.randomUUID();
    UUID locationId = UUID.randomUUID();
    when(locationRepository.findById(locationId)).thenReturn(Optional.empty());

    assertThrows(
        BadRequestException.class,
        () -> hangarService.setHomeLocationForMyShips(userId, locationId));
    verify(shipRepository, never()).setLocationForOwner(any(), any());
  }
}
