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
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import de.greluc.krt.profit.basetool.backend.catalogue.api.LoanerGrants;
import de.greluc.krt.profit.basetool.backend.catalogue.api.LoanerPair;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipType;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipTypeDto;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipTypeMapper;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipTypeRepository;
import de.greluc.krt.profit.basetool.backend.hangar.api.Ship;
import de.greluc.krt.profit.basetool.backend.hangar.api.ShipOrigin;
import de.greluc.krt.profit.basetool.backend.hangar.api.ShipRepository;
import de.greluc.krt.profit.basetool.backend.hangar.api.ShipRepository.ShipTypeCount;
import de.greluc.krt.profit.basetool.backend.hangar.api.ShipRepository.ShipTypeCounts;
import de.greluc.krt.profit.basetool.backend.identity.api.User;
import de.greluc.krt.profit.basetool.backend.scope.api.AccessGateService;
import de.greluc.krt.profit.basetool.backend.scope.api.RequestScopeResolver;
import de.greluc.krt.profit.basetool.backend.scope.api.ScopePredicate;
import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;

/**
 * The unit overview's reads (REQ-HANGAR-001, -003): the type rows and the box „Nicht flugbereit"
 * read the unit-overview scope, and the owner rows list only the ships of units in which the caller
 * holds officer reach, under the same predicate as the counts.
 */
@ExtendWith(MockitoExtension.class)
class HangarUnitOverviewServiceTest {

  @Mock private ShipRepository shipRepository;
  @Mock private UnitOverviewShipRepository overviewShips;
  @Mock private ShipTypeRepository shipTypeRepository;
  @Mock private ShipTypeMapper shipTypeMapper;
  @Mock private LoanerGrants loanerGrants;
  @Mock private RequestScopeResolver requestScopeResolver;
  @Mock private AccessGateService accessGateService;
  @Mock private HangarRelocationGuard relocationGuard;

  private HangarUnitOverviewService overviewService;

  @BeforeEach
  void setUp() {
    overviewService =
        new HangarUnitOverviewService(
            shipRepository,
            overviewShips,
            shipTypeRepository,
            shipTypeMapper,
            loanerGrants,
            requestScopeResolver,
            accessGateService,
            relocationGuard);
  }

  @Test
  void getSquadronOverview_namesTheLoanersOfATypeRow_andMarksALoanerInTheOwnerRows() {
    UUID squadronId = UUID.randomUUID();
    Pageable pageable = PageRequest.of(0, 20);
    when(requestScopeResolver.currentUnitOverviewScope())
        .thenReturn(new ScopePredicate(false, squadronId, Set.of()));
    ShipType arrow = shipType("Arrow");
    when(shipRepository.countShipsByType(false, squadronId, Set.of(), null, pageable))
        .thenReturn(new PageImpl<>(List.of(new ShipTypeCounts(arrow, 2L, 1L, 1L)), pageable, 1));
    Ship own = shipOf(arrow, "ada", squadronId);
    Ship loaner = shipOf(arrow, "bob", squadronId);
    loaner.setOrigin(ShipOrigin.LOANER);
    when(accessGateService.canActAsOfficerInOwner(squadronId)).thenReturn(true);
    when(shipRepository.findByShipTypeInScoped(List.of(arrow), false, squadronId, Set.of()))
        .thenReturn(List.of(own, loaner));

    SquadronShipOverviewDto row =
        overviewService.getSquadronOverview(pageable, true, null).getContent().getFirst();

    assertThat(row.count()).as("an own Arrow and a loaner").isEqualTo(2L);
    assertThat(row.loanerCount()).isEqualTo(1L);
    assertThat(row.details())
        .extracting(SquadronShipDetailDto::ownerName, SquadronShipDetailDto::loaner)
        .containsExactly(tuple("ada", false), tuple("bob", true));
  }

  @Test
  void getConceptShips_namesTheLoanersEachConceptTypeGrants_inNameOrder() {
    UUID squadronId = UUID.randomUUID();
    when(requestScopeResolver.currentUnitOverviewScope())
        .thenReturn(new ScopePredicate(false, squadronId, Set.of()));
    ShipType kraken = shipType("Kraken");
    ShipType odin = shipType("Odin");
    ShipType idris = shipType("Idris");
    ShipType polaris = shipType("Polaris");
    ShipType mole = shipType("Mole");
    when(shipRepository.countConceptShipsByType(false, squadronId, Set.of(), null))
        .thenReturn(
            List.of(
                new ShipTypeCount(idris, 1L),
                new ShipTypeCount(kraken, 2L),
                new ShipTypeCount(odin, 1L)));
    when(loanerGrants.grantedBy(List.of(idris.getId(), kraken.getId(), odin.getId())))
        .thenReturn(
            Set.of(
                new LoanerPair(kraken.getId(), polaris.getId()),
                new LoanerPair(kraken.getId(), mole.getId()),
                new LoanerPair(odin.getId(), polaris.getId())));
    when(shipTypeRepository.findAllById(Set.of(polaris.getId(), mole.getId())))
        .thenReturn(List.of(polaris, mole));
    ShipTypeDto polarisDto = dto(polaris);
    ShipTypeDto moleDto = dto(mole);
    when(shipTypeMapper.toDto(polaris)).thenReturn(polarisDto);
    when(shipTypeMapper.toDto(mole)).thenReturn(moleDto);

    List<SquadronConceptShipDto> rows = overviewService.getConceptShips(false, null);

    assertThat(rows)
        .extracting(SquadronConceptShipDto::grants)
        .containsExactly(List.of(), List.of(moleDto, polarisDto), List.of(polarisDto));
  }

  @Test
  void getSquadronOverview_withOwnerDetails_scopesDetailLookupBySamePredicateAsCounts() {
    UUID squadronId = UUID.randomUUID();
    Pageable pageable = PageRequest.of(0, 20);
    when(requestScopeResolver.currentUnitOverviewScope())
        .thenReturn(new ScopePredicate(false, squadronId, Set.of()));
    ShipType fighter = shipType("Fighter");
    Page<ShipTypeCounts> counts =
        new PageImpl<>(List.of(new ShipTypeCounts(fighter, 1L, 1L, 0L)), pageable, 1);
    when(shipRepository.countShipsByType(false, squadronId, Set.of(), null, pageable))
        .thenReturn(counts);
    Ship inScopeShip = shipOf(fighter, "pilot", squadronId);
    inScopeShip.setFitted(true);
    when(accessGateService.canActAsOfficerInOwner(squadronId)).thenReturn(true);
    when(shipRepository.findByShipTypeInScoped(List.of(fighter), false, squadronId, Set.of()))
        .thenReturn(List.of(inScopeShip));

    var page = overviewService.getSquadronOverview(pageable, true, null);

    verify(shipRepository).findByShipTypeInScoped(List.of(fighter), false, squadronId, Set.of());
    assertThat(page.getContent()).hasSize(1);
    assertThat(page.getContent().get(0).count()).isEqualTo(1L);
    assertThat(page.getContent().get(0).details())
        .extracting(SquadronShipDetailDto::ownerName)
        .containsExactly("pilot");
  }

  @Test
  void theShipsForAnotherModule_followTheOwnerRows() {
    UUID reachedUnit = UUID.randomUUID();
    UUID foreignUnit = UUID.randomUUID();
    Set<UUID> units = Set.of(reachedUnit, foreignUnit);
    when(requestScopeResolver.currentUnitOverviewScope())
        .thenReturn(new ScopePredicate(false, null, units));
    ShipType fighter = shipType("Fighter");
    Ship reached = shipOf(fighter, "reached", reachedUnit);
    Ship foreign = shipOf(fighter, "foreign", foreignUnit);
    reached.setId(UUID.randomUUID());
    foreign.setId(UUID.randomUUID());
    UUID unknown = UUID.randomUUID();
    when(accessGateService.canActAsOfficerInOwner(reachedUnit)).thenReturn(true);
    when(accessGateService.canActAsOfficerInOwner(foreignUnit)).thenReturn(false);
    when(shipTypeRepository.getReferenceById(fighter.getId())).thenReturn(fighter);
    when(shipRepository.findByShipTypeInScoped(List.of(fighter), false, null, units))
        .thenReturn(List.of(reached, foreign));
    when(overviewShips.findScoped(reached.getId(), false, null, units))
        .thenReturn(Optional.of(reached));
    when(overviewShips.findScoped(foreign.getId(), false, null, units))
        .thenReturn(Optional.of(foreign));
    when(overviewShips.findScoped(unknown, false, null, units)).thenReturn(Optional.empty());

    assertThat(overviewService.ofType(fighter.getId())).containsExactly(reached);
    assertThat(overviewService.find(reached.getId())).contains(reached);
    assertThat(overviewService.find(foreign.getId())).isEmpty();
    assertThat(overviewService.find(unknown)).isEmpty();
  }

  @Test
  void aShipWithoutAUnit_isKeptFromAnOlMemberWhoCountsIt() {
    when(requestScopeResolver.currentUnitOverviewScope())
        .thenReturn(new ScopePredicate(true, null, Set.of()));
    Ship unitless = shipOf(shipType("Fighter"), "unitless", null);
    unitless.setId(UUID.randomUUID());
    when(overviewShips.findScoped(unitless.getId(), true, null, Set.of()))
        .thenReturn(Optional.of(unitless));
    when(accessGateService.canActAsOfficerInOwner(null)).thenReturn(false);

    assertThat(overviewService.find(unitless.getId())).isEmpty();
  }

  @Test
  void getSquadronOverview_withOwnerDetails_omitsShipsOfUnitsWithoutOfficerReach() {
    UUID reachedUnit = UUID.randomUUID();
    UUID foreignUnit = UUID.randomUUID();
    Pageable pageable = PageRequest.of(0, 20);
    when(requestScopeResolver.currentUnitOverviewScope())
        .thenReturn(new ScopePredicate(false, null, Set.of(reachedUnit, foreignUnit)));
    ShipType fighter = shipType("Fighter");
    when(shipRepository.countShipsByType(
            eq(false), isNull(), eq(Set.of(reachedUnit, foreignUnit)), isNull(), eq(pageable)))
        .thenReturn(new PageImpl<>(List.of(new ShipTypeCounts(fighter, 3L, 0L, 0L)), pageable, 1));
    Ship reached = shipOf(fighter, "reached", reachedUnit);
    Ship foreign = shipOf(fighter, "foreign", foreignUnit);
    Ship ownerless = shipOf(fighter, "ownerless", null);
    when(shipRepository.findByShipTypeInScoped(
            eq(List.of(fighter)), eq(false), isNull(), eq(Set.of(reachedUnit, foreignUnit))))
        .thenReturn(List.of(reached, foreign, ownerless));
    when(accessGateService.canActAsOfficerInOwner(reachedUnit)).thenReturn(true);
    when(accessGateService.canActAsOfficerInOwner(foreignUnit)).thenReturn(false);
    when(accessGateService.canActAsOfficerInOwner(null)).thenReturn(false);

    var row = overviewService.getSquadronOverview(pageable, true, null).getContent().get(0);

    assertThat(row.count()).isEqualTo(3L);
    assertThat(row.details())
        .extracting(SquadronShipDetailDto::ownerName)
        .containsExactly("reached");
  }

  @Test
  void getSquadronOverview_normalizesBlankQueryToNullAndTrimsTerms() {
    UUID squadronId = UUID.randomUUID();
    Pageable pageable = PageRequest.of(0, 10);
    when(requestScopeResolver.currentUnitOverviewScope())
        .thenReturn(new ScopePredicate(false, squadronId, Set.of()));
    Page<ShipTypeCounts> empty = new PageImpl<>(List.of(), pageable, 0);
    when(shipRepository.countShipsByType(
            eq(false), eq(squadronId), eq(Set.of()), any(), eq(pageable)))
        .thenReturn(empty);

    overviewService.getSquadronOverview(pageable, false, "   ");
    overviewService.getSquadronOverview(pageable, false, "  Cutlass ");

    verify(shipRepository).countShipsByType(false, squadronId, Set.of(), null, pageable);
    verify(shipRepository).countShipsByType(false, squadronId, Set.of(), "Cutlass", pageable);
  }

  @Test
  void getConceptShips_countsEachConceptTypeWithoutOwnerRowsForAMember() {
    UUID squadronId = UUID.randomUUID();
    when(requestScopeResolver.currentUnitOverviewScope())
        .thenReturn(new ScopePredicate(false, squadronId, Set.of()));
    ShipType kraken = shipType("Kraken");
    ShipType odin = shipType("Odin");
    when(shipRepository.countConceptShipsByType(false, squadronId, Set.of(), "Kra"))
        .thenReturn(List.of(new ShipTypeCount(kraken, 2L), new ShipTypeCount(odin, 1L)));

    List<SquadronConceptShipDto> rows = overviewService.getConceptShips(false, " Kra ");

    assertThat(rows).extracting(SquadronConceptShipDto::count).containsExactly(2L, 1L);
    assertThat(rows).extracting(SquadronConceptShipDto::details).containsOnlyNulls();
    verify(shipRepository, never())
        .findByShipTypeInScoped(anyList(), anyBoolean(), any(), anyCollection());
  }

  @Test
  void getConceptShips_withOwnerDetails_listsOnlyTheOwnersOfUnitsWithOfficerReach() {
    UUID reachedUnit = UUID.randomUUID();
    UUID foreignUnit = UUID.randomUUID();
    when(requestScopeResolver.currentUnitOverviewScope())
        .thenReturn(new ScopePredicate(false, null, Set.of(reachedUnit, foreignUnit)));
    ShipType kraken = shipType("Kraken");
    ShipType odin = shipType("Odin");
    when(shipRepository.countConceptShipsByType(
            false, null, Set.of(reachedUnit, foreignUnit), null))
        .thenReturn(List.of(new ShipTypeCount(kraken, 2L), new ShipTypeCount(odin, 1L)));
    when(shipRepository.findByShipTypeInScoped(
            List.of(kraken, odin), false, null, Set.of(reachedUnit, foreignUnit)))
        .thenReturn(
            List.of(
                shipOf(kraken, "reached", reachedUnit),
                shipOf(kraken, "foreign", foreignUnit),
                shipOf(odin, "foreign", foreignUnit)));
    when(accessGateService.canActAsOfficerInOwner(reachedUnit)).thenReturn(true);
    when(accessGateService.canActAsOfficerInOwner(foreignUnit)).thenReturn(false);

    List<SquadronConceptShipDto> rows = overviewService.getConceptShips(true, null);

    assertThat(rows.get(0).details())
        .extracting(SquadronShipDetailDto::ownerName)
        .containsExactly("reached");
    assertThat(rows.get(1).details()).isEmpty();
  }

  @Test
  void getConceptShips_withoutAConceptShipInScopeReadsNoOwnerRows() {
    when(requestScopeResolver.currentUnitOverviewScope())
        .thenReturn(new ScopePredicate(true, null, Set.of()));
    when(shipRepository.countConceptShipsByType(true, null, Set.of(), null)).thenReturn(List.of());

    assertThat(overviewService.getConceptShips(true, null)).isEmpty();
    verify(shipRepository, never())
        .findByShipTypeInScoped(anyList(), anyBoolean(), any(), anyCollection());
    verify(loanerGrants, never()).grantedBy(anyCollection());
  }

  private static @NotNull ShipType shipType(@NotNull String name) {
    ShipType type = new ShipType();
    type.setId(UUID.randomUUID());
    type.setP4kUuid(UUID.randomUUID());
    type.setName(name);
    return type;
  }

  private static @NotNull ShipTypeDto dto(@NotNull ShipType type) {
    return new ShipTypeDto(type.getId(), type.getName(), null, null, BigDecimal.ZERO, false);
  }

  private static @NotNull Ship shipOf(
      @NotNull ShipType type, @NotNull String ownerName, @Nullable UUID unitId) {
    User owner = new User();
    owner.setId(UUID.randomUUID());
    owner.setUsername(ownerName);
    Ship ship = new Ship();
    ship.setShipType(type);
    ship.setOwner(owner);
    ship.setOwningOrgUnit(unitId == null ? null : squadron(unitId));
    return ship;
  }
}
