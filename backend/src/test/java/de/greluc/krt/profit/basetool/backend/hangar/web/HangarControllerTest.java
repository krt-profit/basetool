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

package de.greluc.krt.profit.basetool.backend.hangar.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import de.greluc.krt.profit.basetool.backend.catalogue.api.LocationReferenceDto;
import de.greluc.krt.profit.basetool.backend.hangar.api.LoanerVisibility;
import de.greluc.krt.profit.basetool.backend.hangar.api.Ship;
import de.greluc.krt.profit.basetool.backend.hangar.api.ShipDto;
import de.greluc.krt.profit.basetool.backend.hangar.api.ShipKind;
import de.greluc.krt.profit.basetool.backend.hangar.api.ShipMapper;
import de.greluc.krt.profit.basetool.backend.hangar.api.ShipOrigin;
import de.greluc.krt.profit.basetool.backend.hangar.api.ShipReadinessDto;
import de.greluc.krt.profit.basetool.backend.hangar.api.ShipRequestDto;
import de.greluc.krt.profit.basetool.backend.hangar.api.ShipUpdate;
import de.greluc.krt.profit.basetool.backend.hangar.internal.FleetviewImportResponseDto;
import de.greluc.krt.profit.basetool.backend.hangar.internal.HangarAccessPolicy;
import de.greluc.krt.profit.basetool.backend.hangar.internal.HangarFittedResetService;
import de.greluc.krt.profit.basetool.backend.hangar.internal.HangarImportChoiceDto;
import de.greluc.krt.profit.basetool.backend.hangar.internal.HangarImportChoicesDto;
import de.greluc.krt.profit.basetool.backend.hangar.internal.HangarImportService;
import de.greluc.krt.profit.basetool.backend.hangar.internal.HangarLoanerLinks;
import de.greluc.krt.profit.basetool.backend.hangar.internal.HangarLoanerVisibility;
import de.greluc.krt.profit.basetool.backend.hangar.internal.HangarService;
import de.greluc.krt.profit.basetool.backend.hangar.internal.HangarShipOrgUnitService;
import de.greluc.krt.profit.basetool.backend.hangar.internal.HangarShipOriginService;
import de.greluc.krt.profit.basetool.backend.hangar.internal.HangarUnitOverviewService;
import de.greluc.krt.profit.basetool.backend.hangar.internal.OwnShipFilter;
import de.greluc.krt.profit.basetool.backend.hangar.internal.SetHomeLocationRequestDto;
import de.greluc.krt.profit.basetool.backend.hangar.internal.SetHomeLocationResponseDto;
import de.greluc.krt.profit.basetool.backend.hangar.internal.ShipBulkOriginRequestDto;
import de.greluc.krt.profit.basetool.backend.hangar.internal.ShipBulkOriginResultDto;
import de.greluc.krt.profit.basetool.backend.hangar.internal.SquadronShipOverviewDto;
import de.greluc.krt.profit.basetool.backend.identity.api.UserService;
import de.greluc.krt.profit.basetool.backend.kernel.PageResponse;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.multipart.MultipartFile;

/**
 * Pure-Mockito unit tests for {@link HangarController}: the {@code /my-ships} endpoints take the
 * owner from the JWT, never from the URL, and {@code /squadron-overview} passes {@code
 * includeOwnerDetails} as the access policy answers for the caller's officer reach.
 */
@ExtendWith(MockitoExtension.class)
class HangarControllerTest {

  @Mock private HangarService hangarService;
  @Mock private HangarShipOrgUnitService shipOrgUnitService;
  @Mock private HangarFittedResetService fittedResetService;
  @Mock private HangarUnitOverviewService overviewService;
  @Mock private HangarShipOriginService shipOriginService;
  @Mock private HangarImportService hangarImportService;
  @Mock private UserService userService;
  @Mock private ShipMapper shipMapper;
  @Mock private HangarAccessPolicy hangarAccessPolicy;
  @Mock private HangarLoanerLinks loanerLinks;
  @Mock private HangarLoanerVisibility loanerVisibility;

  private HangarController controller;

  @BeforeEach
  void setUp() {
    controller =
        new HangarController(
            hangarService,
            shipOrgUnitService,
            fittedResetService,
            overviewService,
            shipOriginService,
            hangarImportService,
            userService,
            shipMapper,
            hangarAccessPolicy,
            loanerLinks,
            loanerVisibility);
  }

  @Test
  void getMyShips_passesTheOriginFilterThrough() {
    Jwt jwt = jwt("alice-sub");
    UUID ownerId = UUID.randomUUID();
    when(userService.getUserIdFromJwt(jwt)).thenReturn(ownerId);
    when(hangarService.getMyShipsFiltered(
            eq(ownerId),
            eq(new OwnShipFilter(null, null, ShipOrigin.UNKNOWN, null, null, null)),
            any(Pageable.class)))
        .thenReturn(new PageImpl<>(List.of()));

    controller.getMyShips(jwt, 0, 1, null, null, ShipOrigin.UNKNOWN, null, null, null);

    verify(hangarService)
        .getMyShipsFiltered(
            eq(ownerId),
            eq(new OwnShipFilter(null, null, ShipOrigin.UNKNOWN, null, null, null)),
            any(Pageable.class));
  }

  @Test
  void bulkChangeMyShipsOrigin_takesTheOwnerFromTheJwt() {
    Jwt jwt = jwt("alice-sub");
    UUID ownerId = UUID.randomUUID();
    List<UUID> ships = List.of(UUID.randomUUID());
    when(userService.getUserIdFromJwt(jwt)).thenReturn(ownerId);
    when(shipOriginService.bulkChangeOrigin(ownerId, ships, ShipOrigin.IN_GAME))
        .thenReturn(new ShipBulkOriginResultDto(1, 0));

    ShipBulkOriginResultDto result =
        controller.bulkChangeMyShipsOrigin(
            jwt, new ShipBulkOriginRequestDto(ships, ShipOrigin.IN_GAME));

    assertThat(result).isEqualTo(new ShipBulkOriginResultDto(1, 0));
  }

  private static ShipDto shipDto(String name) {
    return new ShipDto(
        UUID.randomUUID(),
        name,
        null,
        "LTI",
        null,
        true,
        null,
        null,
        1L,
        0L,
        null,
        null,
        false,
        false,
        null,
        false);
  }

  private static Jwt jwt(String sub) {
    return Jwt.withTokenValue("token")
        .header("alg", "RS256")
        .subject(sub)
        .claim("sub", sub)
        .build();
  }

  @Test
  void getMyShips_resolvesOwnerFromJwt_andWrapsPageThroughMapper() {
    Jwt jwt = jwt("alice-sub");
    UUID ownerId = UUID.randomUUID();
    when(userService.getUserIdFromJwt(jwt)).thenReturn(ownerId);
    Ship s1 = new Ship();
    s1.setId(UUID.randomUUID());
    Ship s2 = new Ship();
    s2.setId(UUID.randomUUID());
    ShipDto d1 = shipDto("Aurora");
    ShipDto d2 = shipDto("Cutlass");
    Page<Ship> page = new PageImpl<>(List.of(s1, s2), PageRequest.of(0, 20), 2);
    when(hangarService.getMyShipsFiltered(
            eq(ownerId),
            eq(new OwnShipFilter(null, null, null, null, null, null)),
            any(Pageable.class)))
        .thenReturn(page);
    when(shipMapper.toOwnerDto(s1)).thenReturn(d1);
    when(shipMapper.toOwnerDto(s2)).thenReturn(d2);

    PageResponse<ShipDto> result =
        controller.getMyShips(jwt, 0, 20, null, null, null, null, null, null);

    ArgumentCaptor<UUID> ownerCaptor = ArgumentCaptor.forClass(UUID.class);
    verify(hangarService)
        .getMyShipsFiltered(
            ownerCaptor.capture(),
            eq(new OwnShipFilter(null, null, null, null, null, null)),
            any(Pageable.class));
    assertThat(ownerCaptor.getValue()).isEqualTo(ownerId);
    assertThat(result.content()).containsExactly(d1, d2);
    assertThat(result.totalElements()).isEqualTo(2L);
  }

  @Test
  void getMyReadiness_resolvesOwnerFromJwt() {
    Jwt jwt = jwt("alice-sub");
    UUID ownerId = UUID.randomUUID();
    when(userService.getUserIdFromJwt(jwt)).thenReturn(ownerId);
    when(hangarService.getMyReadiness(ownerId, null))
        .thenReturn(new de.greluc.krt.profit.basetool.backend.hangar.api.ShipReadinessDto(5, 2));

    var result = controller.getMyReadiness(jwt, null);

    assertThat(result.total()).isEqualTo(5L);
    assertThat(result.fitted()).isEqualTo(2L);
  }

  /** The location filter reaches the list, the readiness and the offered places. */
  @Test
  void theLocationFilterReachesTheService() {
    Jwt jwt = jwt("alice-sub");
    UUID ownerId = UUID.randomUUID();
    UUID locationId = UUID.randomUUID();
    List<LocationReferenceDto> places = List.of(new LocationReferenceDto(locationId, "Orison"));
    when(userService.getUserIdFromJwt(jwt)).thenReturn(ownerId);
    when(hangarService.getMyShipsFiltered(
            eq(ownerId),
            eq(new OwnShipFilter(null, null, null, null, null, locationId)),
            any(Pageable.class)))
        .thenReturn(new PageImpl<>(List.of(), PageRequest.of(0, 1), 3));
    when(hangarService.getMyReadiness(ownerId, locationId)).thenReturn(new ShipReadinessDto(3, 1));
    when(hangarService.getMyShipLocations(ownerId, LoanerVisibility.ALL)).thenReturn(places);

    assertThat(
            controller
                .getMyShips(jwt, 0, 1, null, null, null, null, null, locationId)
                .totalElements())
        .isEqualTo(3L);
    assertThat(controller.getMyReadiness(jwt, locationId)).isEqualTo(new ShipReadinessDto(3, 1));
    assertThat(controller.getMyShipLocations(jwt, LoanerVisibility.ALL)).isEqualTo(places);
  }

  @Test
  void getMyShips_forwardsSearchTermToService() {
    Jwt jwt = jwt("alice-sub");
    UUID ownerId = UUID.randomUUID();
    when(userService.getUserIdFromJwt(jwt)).thenReturn(ownerId);
    Page<Ship> page = new PageImpl<>(List.of());
    when(hangarService.getMyShipsFiltered(
            eq(ownerId),
            eq(new OwnShipFilter("Cutlass", null, null, null, null, null)),
            any(Pageable.class)))
        .thenReturn(page);

    controller.getMyShips(jwt, 0, 50, "Cutlass", null, null, null, null, null);

    verify(hangarService)
        .getMyShipsFiltered(
            eq(ownerId),
            eq(new OwnShipFilter("Cutlass", null, null, null, null, null)),
            any(Pageable.class));
  }

  /** The optional fitted filter reaches the service unchanged next to the search term. */
  @Test
  void getMyShips_forwardsFittedFilterToService() {
    Jwt jwt = jwt("alice-sub");
    UUID ownerId = UUID.randomUUID();
    when(userService.getUserIdFromJwt(jwt)).thenReturn(ownerId);
    Page<Ship> page = new PageImpl<>(List.of());
    when(hangarService.getMyShipsFiltered(
            eq(ownerId),
            eq(new OwnShipFilter(null, Boolean.FALSE, null, null, null, null)),
            any(Pageable.class)))
        .thenReturn(page);

    controller.getMyShips(jwt, 0, 50, null, Boolean.FALSE, null, null, null, null);

    verify(hangarService)
        .getMyShipsFiltered(
            eq(ownerId),
            eq(new OwnShipFilter(null, Boolean.FALSE, null, null, null, null)),
            any(Pageable.class));
  }

  @Test
  void getSquadronOverview_includesOwnerDetailsWhenTheCallerHasOfficerReach() {
    when(hangarAccessPolicy.canSeeOwnerDetails()).thenReturn(true);
    when(overviewService.getSquadronOverview(any(Pageable.class), eq(true), isNull()))
        .thenReturn(new PageImpl<>(List.of()));

    controller.getSquadronOverview(0, 20, null, null);

    verify(overviewService).getSquadronOverview(any(Pageable.class), eq(true), isNull());
  }

  @Test
  void getSquadronOverview_omitsOwnerDetailsWithoutOfficerReach() {
    when(hangarAccessPolicy.canSeeOwnerDetails()).thenReturn(false);
    when(overviewService.getSquadronOverview(any(Pageable.class), eq(false), isNull()))
        .thenReturn(new PageImpl<>(List.of()));

    controller.getSquadronOverview(0, 20, null, null);

    verify(overviewService).getSquadronOverview(any(Pageable.class), eq(false), isNull());
  }

  @Test
  void addShip_forwardsJwtDerivedOwnerToService() {
    Jwt jwt = jwt("alice-sub");
    UUID ownerId = UUID.randomUUID();
    ShipRequestDto request =
        new ShipRequestDto("Cutlass", UUID.randomUUID(), "LTI", null, true, 0L, null, null);
    Ship created = new Ship();
    ShipDto dto = shipDto("Cutlass");
    when(userService.getUserIdFromJwt(jwt)).thenReturn(ownerId);
    when(hangarService.addShip(ownerId, request)).thenReturn(created);
    when(shipMapper.toOwnerDto(created)).thenReturn(dto);

    ShipDto result = controller.addShip(jwt, request);

    assertThat(result).isSameAs(dto);
    verify(hangarService).addShip(ownerId, request);
  }

  @Test
  void updateMyShip_forwardsJwtDerivedOwnerAndShipIdToService() {
    Jwt jwt = jwt("alice-sub");
    UUID ownerId = UUID.randomUUID();
    UUID shipId = UUID.randomUUID();
    ShipRequestDto request =
        new ShipRequestDto("Cutlass II", UUID.randomUUID(), "1", null, false, 5L, null, null);
    Ship updated = new Ship();
    ShipDto dto = shipDto("Cutlass II");
    when(userService.getUserIdFromJwt(jwt)).thenReturn(ownerId);
    when(hangarService.updateShip(ownerId, shipId, request)).thenReturn(new ShipUpdate(updated, 0));
    when(shipMapper.toOwnerDto(updated)).thenReturn(dto);

    ShipDto result = controller.updateMyShip(jwt, shipId, request);

    assertThat(result).isSameAs(dto);
    verify(hangarService).updateShip(ownerId, shipId, request);
  }

  @Test
  void deleteMyShip_forwardsJwtDerivedOwnerAndShipIdToService() {
    Jwt jwt = jwt("alice-sub");
    UUID ownerId = UUID.randomUUID();
    UUID shipId = UUID.randomUUID();
    when(userService.getUserIdFromJwt(jwt)).thenReturn(ownerId);

    controller.deleteMyShip(jwt, shipId);

    verify(hangarService).deleteShip(ownerId, shipId);
  }

  @Test
  void deleteAllMyShips_returns204_andUsesJwtDerivedOwner() {
    Jwt jwt = jwt("alice-sub");
    UUID ownerId = UUID.randomUUID();
    when(userService.getUserIdFromJwt(jwt)).thenReturn(ownerId);

    var response = controller.deleteAllMyShips(jwt);

    assertThat(response.getStatusCode().value()).isEqualTo(204);
    assertThat(response.getBody()).isNull();
    verify(hangarService).deleteAllShipsForUser(ownerId);
  }

  @Test
  void getUserShips_admin_usesPathUserId_notJwt() {
    UUID targetUser = UUID.randomUUID();
    Ship s = new Ship();
    ShipDto d = shipDto("Carrack");
    Page<Ship> page = new PageImpl<>(List.of(s), PageRequest.of(0, 20), 1);
    when(hangarService.getMyShipsFiltered(
            eq(targetUser),
            eq(new OwnShipFilter(null, null, null, null, null, null)),
            any(Pageable.class)))
        .thenReturn(page);
    when(shipMapper.toOwnerDto(s)).thenReturn(d);

    PageResponse<ShipDto> result = controller.getUserShips(targetUser, 0, 20, null, null, null);

    verify(hangarService)
        .getMyShipsFiltered(
            eq(targetUser),
            eq(new OwnShipFilter(null, null, null, null, null, null)),
            any(Pageable.class));
    verify(userService, never()).getUserIdFromJwt(any());
    assertThat(result.content()).containsExactly(d);
  }

  /**
   * The admin member hangar's search reaches the service with the kind filter, as on „Meine
   * Schiffe" (REQ-HANGAR-011).
   */
  @Test
  void getUserShips_forwardsTheSearchTermBesideTheKindToTheService() {
    UUID targetUser = UUID.randomUUID();
    when(hangarService.getMyShipsFiltered(
            eq(targetUser),
            eq(new OwnShipFilter("Cutlass", null, null, ShipKind.LOANER, null, null)),
            any(Pageable.class)))
        .thenReturn(new PageImpl<>(List.of()));

    controller.getUserShips(targetUser, 0, 50, "Cutlass", ShipKind.LOANER, null);

    verify(hangarService)
        .getMyShipsFiltered(
            eq(targetUser),
            eq(new OwnShipFilter("Cutlass", null, null, ShipKind.LOANER, null, null)),
            any(Pageable.class));
  }

  @Test
  void addUserShip_admin_passesPathUserIdAndRequestToService() {
    UUID targetUser = UUID.randomUUID();
    ShipRequestDto request =
        new ShipRequestDto("Cutlass", UUID.randomUUID(), "LTI", null, true, 0L, null, null);
    Ship created = new Ship();
    ShipDto dto = shipDto("Cutlass");
    when(hangarService.addShipByAdmin(targetUser, request)).thenReturn(created);
    when(shipMapper.toOwnerDto(created)).thenReturn(dto);

    ShipDto result = controller.addUserShip(targetUser, request);

    assertThat(result).isSameAs(dto);
    verify(hangarService).addShipByAdmin(targetUser, request);
  }

  @Test
  void updateUserShip_admin_passesPathUserIdShipIdAndRequest() {
    UUID targetUser = UUID.randomUUID();
    UUID shipId = UUID.randomUUID();
    ShipRequestDto request =
        new ShipRequestDto("Cutlass", UUID.randomUUID(), "LTI", null, true, 1L, null, null);
    Ship updated = new Ship();
    ShipDto dto = shipDto("Cutlass");
    when(hangarService.updateShipByAdmin(targetUser, shipId, request)).thenReturn(updated);
    when(shipMapper.toOwnerDto(updated)).thenReturn(dto);

    ShipDto result = controller.updateUserShip(targetUser, shipId, request);

    assertThat(result).isSameAs(dto);
    verify(hangarService).updateShipByAdmin(targetUser, shipId, request);
  }

  @Test
  void deleteUserShip_admin_passesPathUserIdAndShipId() {
    UUID targetUser = UUID.randomUUID();
    UUID shipId = UUID.randomUUID();

    controller.deleteUserShip(targetUser, shipId);

    verify(hangarService).deleteShipByAdmin(targetUser, shipId);
  }

  @Test
  void importShips_forwardsJwtDerivedOwnerAndFileToService() {
    Jwt jwt = jwt("alice-sub");
    UUID ownerId = UUID.randomUUID();
    MultipartFile file =
        new MockMultipartFile("file", "ships.json", "application/json", "[]".getBytes());
    FleetviewImportResponseDto response =
        new FleetviewImportResponseDto(
            3, 0, 0, List.of(), List.of(), 0, List.of(), List.of(), List.of(), List.of());
    when(userService.getUserIdFromJwt(jwt)).thenReturn(ownerId);
    when(hangarImportService.importShips(ownerId, file, HangarImportChoicesDto.NONE))
        .thenReturn(response);

    FleetviewImportResponseDto result = controller.importShips(jwt, file, null);

    assertThat(result).isSameAs(response);
    verify(hangarImportService).importShips(ownerId, file, HangarImportChoicesDto.NONE);
  }

  @Test
  void importShips_forwardsTheMembersChoicesToService() {
    Jwt jwt = jwt("alice-sub");
    UUID ownerId = UUID.randomUUID();
    MultipartFile file =
        new MockMultipartFile("file", "ships.json", "application/json", "[]".getBytes());
    List<HangarImportChoiceDto> choices =
        List.of(new HangarImportChoiceDto("Talon", UUID.randomUUID()));
    when(userService.getUserIdFromJwt(jwt)).thenReturn(ownerId);

    HangarImportChoicesDto sent = new HangarImportChoicesDto(choices, List.of(UUID.randomUUID()));

    controller.importShips(jwt, file, sent);

    verify(hangarImportService).importShips(ownerId, file, sent);
  }

  @Test
  void resetAllFittedStatus_delegatesToService() {
    controller.resetAllFittedStatus();

    verify(fittedResetService).resetAllFittedStatus();
  }

  @Test
  void setHomeLocationForMyShips_forwardsJwtDerivedOwnerAndLocation_andWrapsCount() {
    Jwt jwt = jwt("alice-sub");
    UUID ownerId = UUID.randomUUID();
    UUID locationId = UUID.randomUUID();
    when(userService.getUserIdFromJwt(jwt)).thenReturn(ownerId);
    when(hangarService.setHomeLocationForMyShips(ownerId, locationId)).thenReturn(4);

    SetHomeLocationResponseDto result =
        controller.setHomeLocationForMyShips(jwt, new SetHomeLocationRequestDto(locationId));

    assertThat(result.updatedCount()).isEqualTo(4);
    verify(hangarService).setHomeLocationForMyShips(ownerId, locationId);
  }

  @Test
  void getSquadronOverview_paginationDefaults_neverFailIncludeFlagPropagation() {
    Page<SquadronShipOverviewDto> page = new PageImpl<>(List.of());
    when(overviewService.getSquadronOverview(any(Pageable.class), anyBoolean(), isNull()))
        .thenReturn(page);

    controller.getSquadronOverview(null, null, null, null);

    verify(overviewService).getSquadronOverview(any(Pageable.class), eq(false), isNull());
  }

  @Test
  void getSquadronOverview_forwardsSearchTermToService() {
    Page<SquadronShipOverviewDto> page = new PageImpl<>(List.of());
    when(overviewService.getSquadronOverview(any(Pageable.class), anyBoolean(), eq("Cutlass")))
        .thenReturn(page);

    controller.getSquadronOverview(0, 10, null, "Cutlass");

    verify(overviewService).getSquadronOverview(any(Pageable.class), eq(false), eq("Cutlass"));
  }

  @Test
  void getSquadronConceptShips_includesOwnerDetailsOnlyForOfficerReachAndForwardsTheSearch() {
    when(hangarAccessPolicy.canSeeOwnerDetails()).thenReturn(true, false);

    controller.getSquadronConceptShips("Kraken");
    controller.getSquadronConceptShips(null);

    verify(overviewService).getConceptShips(true, "Kraken");
    verify(overviewService).getConceptShips(false, null);
  }
}
