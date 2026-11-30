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

package de.greluc.krt.profit.basetool.backend.refinery.internal;

import static de.greluc.krt.profit.basetool.backend.support.OrgUnitFixtures.squadron;
import static org.junit.jupiter.api.Assertions.*;

import de.greluc.krt.profit.basetool.backend.catalogue.api.Location;
import de.greluc.krt.profit.basetool.backend.catalogue.api.LocationMapperImpl;
import de.greluc.krt.profit.basetool.backend.catalogue.api.Material;
import de.greluc.krt.profit.basetool.backend.catalogue.api.MaterialCategoryMapperImpl;
import de.greluc.krt.profit.basetool.backend.catalogue.api.MaterialMapperImpl;
import de.greluc.krt.profit.basetool.backend.catalogue.api.MaterialType;
import de.greluc.krt.profit.basetool.backend.catalogue.api.RefiningMethodMapperImpl;
import de.greluc.krt.profit.basetool.backend.mission.api.MissionReferenceDto;
import de.greluc.krt.profit.basetool.backend.orgunit.api.SpecialCommand;
import de.greluc.krt.profit.basetool.backend.orgunit.api.Squadron;
import de.greluc.krt.profit.basetool.backend.orgunit.api.SquadronMapper;
import de.greluc.krt.profit.basetool.backend.orgunit.api.UserMapper;
import de.greluc.krt.profit.basetool.backend.refinery.api.RefineryGoodDto;
import de.greluc.krt.profit.basetool.backend.refinery.api.RefineryOrderDto;
import de.greluc.krt.profit.basetool.backend.refinery.api.RefineryOrderProvenanceDto;
import de.greluc.krt.profit.basetool.backend.refinery.api.RefineryOrderStatus;
import de.greluc.krt.profit.basetool.backend.refinery.api.RefineryYieldBonusDto;
import java.time.Instant;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mapstruct.factory.Mappers;

class RefineryOrderMapperTest {

  private final Map<UUID, MissionReferenceDto> missions = new HashMap<>();

  private RefineryOrderMapper mapper;

  @BeforeEach
  void setUp() {
    missions.clear();
    mapper =
        new RefineryOrderMapperImpl(
            Mappers.getMapper(UserMapper.class),
            new MaterialMapperImpl(new MaterialCategoryMapperImpl()),
            Mappers.getMapper(SquadronMapper.class),
            new LocationMapperImpl(),
            new RefiningMethodMapperImpl(),
            missions::get,
            order -> order == null ? null : PROVENANCE);
  }

  /** The provenance the stub lookup answers for every order. */
  private static final RefineryOrderProvenanceDto PROVENANCE =
      new RefineryOrderProvenanceDto(
          "VerseKit", null, Instant.parse("2026-11-01T10:00:00Z"), null, null, null);

  /** The detail, the yield-enriched detail and the list row carry the order's provenance. */
  @Test
  void everyProjectionCarriesTheProvenance() {
    RefineryOrder order = new RefineryOrder();
    order.setId(UUID.randomUUID());

    assertEquals(PROVENANCE, mapper.toDto(order).provenance());
    assertEquals(
        PROVENANCE,
        mapper
            .toDto(order, Map.of(UUID.randomUUID(), new RefineryYieldBonusDto(5, null, null)))
            .provenance());
    assertEquals(PROVENANCE, mapper.toListDto(order, true).provenance());
  }

  @Test
  void computeProfit_shouldBeSalesMinusExpensesMinusOtherExpenses() {
    RefineryOrder order = new RefineryOrder();
    order.setOreSales(1000.0);
    order.setExpenses(200.0);
    order.setOtherExpenses(50.0);

    double profit = mapper.computeProfit(order);

    assertEquals(750.0, profit, 0.0001);
  }

  @Test
  void computeProfit_withNullFields_shouldTreatAsZero() {
    RefineryOrder order = new RefineryOrder();
    order.setOreSales(null);
    order.setExpenses(null);
    order.setOtherExpenses(null);

    double profit = mapper.computeProfit(order);

    assertEquals(0.0, profit, 0.0001);
  }

  @Test
  void computeProfit_withOnlySales_shouldEqualSales() {
    RefineryOrder order = new RefineryOrder();
    order.setOreSales(500.0);
    order.setExpenses(null);
    order.setOtherExpenses(null);

    double profit = mapper.computeProfit(order);

    assertEquals(500.0, profit, 0.0001);
  }

  @Test
  void computeProfit_withLossScenario_shouldBeNegative() {
    RefineryOrder order = new RefineryOrder();
    order.setOreSales(100.0);
    order.setExpenses(150.0);
    order.setOtherExpenses(25.0);

    double profit = mapper.computeProfit(order);

    assertEquals(-75.0, profit, 0.0001);
  }

  @Test
  void computeProfit_nullEntity_shouldReturnZero() {
    assertEquals(0.0, mapper.computeProfit(null), 0.0001);
  }

  @Test
  void toDto_shouldIncludeComputedProfit() {
    UUID id = UUID.randomUUID();
    RefineryOrder order = new RefineryOrder();
    order.setId(id);
    order.setOreSales(500.0);
    order.setExpenses(100.0);
    order.setOtherExpenses(25.0);
    order.setDurationMinutes(120L);

    Location loc = new Location();
    loc.setId(UUID.randomUUID());
    loc.setName("ARC-L1");
    order.setLocation(loc);

    var dto = mapper.toDto(order);

    assertNotNull(dto);
    assertEquals(id, dto.id());
    assertEquals(375.0, dto.profit(), 0.0001);
    assertEquals(120L, dto.durationMinutes());
    assertNotNull(dto.location());
    assertEquals("ARC-L1", dto.location().name());
  }

  @Test
  void toListDto_carriesTheCallersEditRightOntoTheRow() {
    RefineryOrder order = new RefineryOrder();
    order.setId(UUID.randomUUID());

    assertEquals(Boolean.TRUE, mapper.toListDto(order, true).canEdit());
    assertEquals(Boolean.FALSE, mapper.toListDto(order, false).canEdit());
  }

  @Test
  void toListDto_shouldIncludeComputedProfit() {
    UUID id = UUID.randomUUID();
    RefineryOrder order = new RefineryOrder();
    order.setId(id);
    order.setOreSales(1200.0);
    order.setExpenses(300.0);
    order.setOtherExpenses(null);

    var dto = mapper.toListDto(order, false);

    assertNotNull(dto);
    assertEquals(id, dto.id());
    assertEquals(900.0, dto.profit(), 0.0001);
  }

  @Test
  void toListDto_shouldProjectStaffelOwnerIntoOwningSquadron() {
    Squadron squadron = squadron(UUID.randomUUID(), "ALPHA", "ALP");
    RefineryOrder order = new RefineryOrder();
    order.setId(UUID.randomUUID());
    order.setOwningOrgUnit(squadron);

    var dto = mapper.toListDto(order, false);

    assertNotNull(dto);
    assertNotNull(dto.owningSquadron(), "Staffel owner must surface on the list row");
    assertEquals(squadron.getId(), dto.owningSquadron().id());
    assertEquals("ALP", dto.owningSquadron().shorthand());
  }

  @Test
  void toListDto_shouldProjectSpecialCommandOwnerIntoOwningSquadron() {
    SpecialCommand sk = new SpecialCommand();
    sk.setId(UUID.randomUUID());
    sk.setName("Special Command Alpha");
    sk.setShorthand("SKA");
    RefineryOrder order = new RefineryOrder();
    order.setId(UUID.randomUUID());
    order.setOwningOrgUnit(sk);

    var dto = mapper.toListDto(order, false);

    assertNotNull(dto);
    assertNotNull(dto.owningSquadron(), "SK owner must surface on the list row");
    assertEquals(sk.getId(), dto.owningSquadron().id());
    assertEquals("SKA", dto.owningSquadron().shorthand());
  }

  @Test
  void toEntity_linksTheMissionByItsId() {
    UUID missionId = UUID.randomUUID();
    RefineryOrderCreateRequest request =
        new RefineryOrderCreateRequest(
            null,
            new MissionReferenceDto(missionId, "Op Sunfire", "PLANNED", Instant.now()),
            null,
            null,
            null,
            null,
            null,
            null,
            java.util.List.of(),
            null);

    RefineryOrder entity = mapper.toEntity(request);

    assertEquals(missionId, entity.getMissionId());
  }

  @Test
  void toEntity_addsTheCreateRequestsGoodsWithTheirBackReference() {
    RefineryOrderCreateRequest request =
        new RefineryOrderCreateRequest(
            null,
            null,
            null,
            null,
            null,
            null,
            null,
            null,
            List.of(good(null, 10), good(null, 20)),
            null);

    RefineryOrder entity = mapper.toEntity(request);

    assertEquals(2, entity.getGoods().size());
    for (RefineryGood good : entity.getGoods()) {
      assertSame(entity, good.getRefineryOrder());
    }
  }

  @Test
  void toUpdate_carriesTheRequestsGoodsInTheirOrder() {
    UUID heldId = UUID.randomUUID();

    RefineryOrderUpdate update =
        mapper.toUpdate(updateRequest("OPEN", List.of(good(heldId, 10), good(null, 20))));

    List<RefineryGood> goods = update.goods();
    assertNotNull(goods);
    assertEquals(List.of(10, 20), goods.stream().map(RefineryGood::getInputQuantity).toList());
    assertEquals(heldId, goods.getFirst().getId());
    assertNull(goods.getLast().getId());
    assertNull(goods.getFirst().getRefineryOrder());
  }

  @Test
  void toUpdate_withoutGoods_suppliesNone() {
    assertNull(mapper.toUpdate(updateRequest("OPEN", null)).goods());
  }

  @Test
  void toUpdate_withoutAStatus_carriesNone() {
    assertNull(mapper.toUpdate(updateRequest(null, List.of())).status());
  }

  @Test
  void toUpdate_linksTheMissionByItsId() {
    UUID missionId = UUID.randomUUID();
    RefineryOrderUpdateRequest request =
        new RefineryOrderUpdateRequest(
            null,
            new MissionReferenceDto(missionId, "Op Sunfire", "PLANNED", Instant.now()),
            null,
            30L,
            1.0,
            2.0,
            3.0,
            null,
            null,
            java.util.List.of(),
            java.util.Set.of(),
            null,
            null);

    assertEquals(missionId, mapper.toUpdate(request).missionId());
  }

  @Test
  void toUpdate_withoutAMissionReference_leavesTheOrderUnlinked() {
    RefineryOrderUpdateRequest request =
        new RefineryOrderUpdateRequest(
            null,
            null,
            null,
            30L,
            1.0,
            2.0,
            3.0,
            null,
            null,
            java.util.List.of(),
            java.util.Set.of(),
            null,
            null);

    assertNull(mapper.toUpdate(request).missionId());
  }

  @Test
  void toUpdate_marksAMissionReferenceWithoutAnId() {
    RefineryOrderUpdateRequest withoutId =
        new RefineryOrderUpdateRequest(
            null,
            new MissionReferenceDto(null, "Op Sunfire", null, null),
            null,
            30L,
            1.0,
            2.0,
            3.0,
            null,
            null,
            java.util.List.of(),
            java.util.Set.of(),
            null,
            null);
    RefineryOrderUpdateRequest absent =
        new RefineryOrderUpdateRequest(
            null,
            null,
            null,
            30L,
            1.0,
            2.0,
            3.0,
            null,
            null,
            java.util.List.of(),
            java.util.Set.of(),
            null,
            null);
    RefineryOrderUpdateRequest withId =
        new RefineryOrderUpdateRequest(
            null,
            new MissionReferenceDto(UUID.randomUUID(), null, null, null),
            null,
            30L,
            1.0,
            2.0,
            3.0,
            null,
            null,
            java.util.List.of(),
            java.util.Set.of(),
            null,
            null);

    assertTrue(mapper.toUpdate(withoutId).missionReferenceWithoutId());
    assertFalse(mapper.toUpdate(absent).missionReferenceWithoutId());
    assertFalse(mapper.toUpdate(withId).missionReferenceWithoutId());
  }

  @Test
  void toDto_resolvesTheLinkedMissionThroughTheLookup() {
    UUID missionId = UUID.randomUUID();
    Instant planned = Instant.parse("2026-10-01T18:00:00Z");
    missions.put(missionId, new MissionReferenceDto(missionId, "Op Sunfire", "ACTIVE", planned));
    RefineryOrder order = new RefineryOrder();
    order.setId(UUID.randomUUID());
    order.setMissionId(missionId);

    assertEquals(
        new MissionReferenceDto(missionId, "Op Sunfire", "ACTIVE", planned),
        mapper.toDto(order).mission());
    assertEquals(
        new MissionReferenceDto(missionId, "Op Sunfire", "ACTIVE", planned),
        mapper.toListDto(order, false).mission());
  }

  @Test
  void toDto_withoutALinkedMission_hasNoMissionReference() {
    RefineryOrder order = new RefineryOrder();
    order.setId(UUID.randomUUID());

    assertNull(mapper.toDto(order).mission());
    assertNull(mapper.toListDto(order, false).mission());
  }

  @Test
  void toEntity_fromACreateRequest_leavesTheServerManagedFieldsUnset() {
    RefineryOrderCreateRequest request =
        new RefineryOrderCreateRequest(
            null, null, null, 30L, 1.0, 2.0, 3.0, null, java.util.List.of(), UUID.randomUUID());

    RefineryOrder entity = mapper.toEntity(request);

    assertNull(entity.getId());
    assertNull(entity.getVersion());
    assertNull(entity.getOwner());
    assertNull(entity.getOwningOrgUnit());
    assertEquals(30L, entity.getDurationMinutes());
    assertEquals(3.0, entity.getOreSales());
  }

  @Test
  void toUpdate_carriesTheValuesStatusAndCounters() {
    RefineryOrderUpdateRequest request =
        new RefineryOrderUpdateRequest(
            null, null, null, 30L, 1.0, 2.0, 3.0, null, "IN_PROGRESS", List.of(), Set.of(), 7L, 3L);

    RefineryOrderUpdate update = mapper.toUpdate(request);

    assertEquals(30L, update.durationMinutes());
    assertEquals(1.0, update.expenses());
    assertEquals(2.0, update.otherExpenses());
    assertEquals(3.0, update.oreSales());
    assertEquals(RefineryOrderStatus.IN_PROGRESS, update.status());
    assertEquals(List.of(), update.goods());
    assertEquals(7L, update.gameDataVersion());
    assertEquals(3L, update.financesVersion());
  }

  @Test
  void nullSafety_shouldReturnNull_whenSourceNull() {
    assertNull(mapper.toDto((RefineryOrder) null));
    assertNull(mapper.toListDto(null, false));
    assertNull(mapper.toEntity((RefineryOrderCreateRequest) null));
    assertNull(mapper.toUpdate(null));
  }

  @Test
  void toDtoWithYieldMap_populatesYieldBonusPercent_onMatchingGoods() {
    UUID matA = UUID.randomUUID();
    UUID matB = UUID.randomUUID();

    Material a = newRawMaterial(matA, "Quantanium");
    Material b = newRawMaterial(matB, "Laranite");

    RefineryOrder order = new RefineryOrder();
    order.setId(UUID.randomUUID());
    order.setOreSales(0d);
    order.setExpenses(0d);

    RefineryGood g1 = new RefineryGood();
    g1.setInputMaterial(a);
    g1.setInputQuantity(100);
    RefineryGood g2 = new RefineryGood();
    g2.setInputMaterial(b);
    g2.setInputQuantity(50);

    order.addGood(g1);
    order.addGood(g2);

    RefineryOrderDto dto =
        mapper.toDto(
            order,
            Map.of(
                matA,
                new RefineryYieldBonusDto(5, 4, 3),
                matB,
                new RefineryYieldBonusDto(-3, null, null)));

    assertNotNull(dto);
    assertNotNull(dto.goods());
    assertEquals(2, dto.goods().size());
    for (RefineryGoodDto good : dto.goods()) {
      Integer expected = good.inputMaterial().id().equals(matA) ? 5 : -3;
      assertEquals(expected, good.yieldBonusPercent());
    }
  }

  @Test
  void toDtoWithYieldMap_leavesYieldNull_whenMaterialMissingFromMap() {
    UUID matA = UUID.randomUUID();
    Material a = newRawMaterial(matA, "Quantanium");

    RefineryOrder order = new RefineryOrder();
    order.setId(UUID.randomUUID());

    RefineryGood g = new RefineryGood();
    g.setInputMaterial(a);
    g.setInputQuantity(100);
    order.addGood(g);

    RefineryOrderDto dto =
        mapper.toDto(order, Map.of(UUID.randomUUID(), new RefineryYieldBonusDto(5, null, null)));

    assertNotNull(dto);
    assertEquals(1, dto.goods().size());
    assertNull(dto.goods().iterator().next().yieldBonusPercent());
  }

  @Test
  void toDtoWithYieldMap_emptyMap_returnsSameAsBaseDto() {
    UUID matA = UUID.randomUUID();
    Material a = newRawMaterial(matA, "Quantanium");

    RefineryOrder order = new RefineryOrder();
    order.setId(UUID.randomUUID());
    RefineryGood g = new RefineryGood();
    g.setInputMaterial(a);
    g.setInputQuantity(100);
    order.addGood(g);

    RefineryOrderDto dto = mapper.toDto(order, Map.of());

    assertNotNull(dto);
    assertNull(dto.goods().iterator().next().yieldBonusPercent());
  }

  @Test
  void toDtoWithYieldMap_nullEntity_returnsNull() {
    assertNull(
        mapper.toDto(null, Map.of(UUID.randomUUID(), new RefineryYieldBonusDto(5, null, null))));
  }

  private static Material newRawMaterial(UUID id, String name) {
    Material m = new Material();
    m.setId(id);
    m.setName(name);
    m.setType(MaterialType.RAW);
    return m;
  }

  /**
   * An inbound good without materials.
   *
   * @param id the id of a held good, or {@code null} for a new one
   * @param inputQuantity the input amount
   * @return the good
   */
  private static RefineryGoodDto good(UUID id, int inputQuantity) {
    return new RefineryGoodDto(id, null, inputQuantity, null, 1, 500, null);
  }

  /**
   * An update request without location, mission or method that writes every part.
   *
   * @param status the status name, or {@code null}
   * @param goods the goods, or {@code null}
   * @return the request
   */
  private static RefineryOrderUpdateRequest updateRequest(
      String status, List<RefineryGoodDto> goods) {
    return new RefineryOrderUpdateRequest(
        null,
        null,
        null,
        30L,
        null,
        null,
        null,
        null,
        status,
        goods,
        EnumSet.allOf(RefineryOrderPart.class),
        0L,
        0L);
  }
}
