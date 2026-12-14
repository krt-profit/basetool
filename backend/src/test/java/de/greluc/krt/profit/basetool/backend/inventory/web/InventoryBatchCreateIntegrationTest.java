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

package de.greluc.krt.profit.basetool.backend.inventory.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.startsWith;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import de.greluc.krt.profit.basetool.backend.catalogue.api.CityRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.api.Location;
import de.greluc.krt.profit.basetool.backend.catalogue.api.LocationRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.api.Material;
import de.greluc.krt.profit.basetool.backend.catalogue.api.MaterialRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.api.MaterialType;
import de.greluc.krt.profit.basetool.backend.catalogue.api.QuantityType;
import de.greluc.krt.profit.basetool.backend.identity.api.User;
import de.greluc.krt.profit.basetool.backend.identity.api.UserRepository;
import de.greluc.krt.profit.basetool.backend.inventory.internal.InventoryItemBatchCreateDto;
import de.greluc.krt.profit.basetool.backend.inventory.internal.InventoryItemCreateDto;
import de.greluc.krt.profit.basetool.backend.kernel.OrgUnitKind;
import de.greluc.krt.profit.basetool.backend.orgunit.api.OrgUnitMembership;
import de.greluc.krt.profit.basetool.backend.orgunit.api.OrgUnitMembershipId;
import de.greluc.krt.profit.basetool.backend.orgunit.api.OrgUnitMembershipRepository;
import de.greluc.krt.profit.basetool.backend.orgunit.api.OrgUnitRepository;
import de.greluc.krt.profit.basetool.backend.orgunit.api.Squadron;
import de.greluc.krt.profit.basetool.backend.orgunit.api.SquadronRepository;
import de.greluc.krt.profit.basetool.backend.support.CommittedRows;
import de.greluc.krt.profit.basetool.backend.support.OrgUnitFixtures;
import de.greluc.krt.profit.basetool.backend.support.TestPlaces;
import java.time.Instant;
import java.util.Collections;
import java.util.List;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.context.WebApplicationContext;
import tools.jackson.databind.json.JsonMapper;

/**
 * Books several Lager entries in one call and commits them together or not at all (REQ-INV-073).
 *
 * <p>The booking runs without a test transaction, so a refused entry has to roll back the rows the
 * entries before it already wrote; the committed fixture rows are removed after each test.
 */
@SpringBootTest
class InventoryBatchCreateIntegrationTest {

  private static final String BATCH = "/api/v1/inventory/batch";

  @Autowired private WebApplicationContext context;
  @Autowired private TransactionTemplate transactionTemplate;
  @Autowired private JdbcTemplate jdbc;
  @Autowired private SquadronRepository squadronRepository;
  @Autowired private OrgUnitRepository orgUnitRepository;
  @Autowired private UserRepository userRepository;
  @Autowired private OrgUnitMembershipRepository orgUnitMembershipRepository;
  @Autowired private MaterialRepository materialRepository;
  @Autowired private LocationRepository locationRepository;
  @Autowired private CityRepository cityRepository;

  /** Removes the unit, the members, the materials and the place with the stock booked on them. */
  @RegisterExtension private final CommittedRows committed = new CommittedRows();

  private final JsonMapper json = JsonMapper.builder().build();

  private MockMvc mockMvc;
  private UUID squadronId;
  private UUID memberId;
  private UUID otherMemberId;
  private UUID outsiderId;
  private UUID oreId;
  private UUID gasId;
  private UUID hiddenId;
  private UUID locationId;

  @BeforeEach
  void seed() {
    mockMvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
    transactionTemplate.executeWithoutResult(_ -> {
      String tag = UUID.randomUUID().toString().substring(0, 8);
      Squadron squadron =
          OrgUnitFixtures.persistedProfitSquadron(
              squadronRepository, orgUnitRepository, "Batch-" + tag, "BT" + tag);
      squadronId = committed.orgUnit(squadron.getId());
      memberId = member("batch-member-" + tag, squadron);
      otherMemberId = member("batch-other-" + tag, squadron);
      outsiderId = user("batch-outsider-" + tag);
      oreId = material("Batch Ore " + tag, true);
      gasId = material("Batch Gas " + tag, true);
      hiddenId = material("Batch Hidden " + tag, false);
      Location place = new Location();
      place.setName("Batch Depot " + tag);
      Location saved = locationRepository.save(TestPlaces.onOwnCity(place, cityRepository));
      committed.city(saved.getCity().getId());
      locationId = saved.getId();
    });
  }

  @Test
  void booksEveryEntryOfTheBookingWithTheSharedFields() throws Exception {
    batch(
            asMember(memberId),
            entry(oreId, locationId, 500, 3.5),
            entry(gasId, locationId, 640, 2.0))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.length()").value(2))
        .andExpect(jsonPath("$[0].material.id").value(oreId.toString()))
        .andExpect(jsonPath("$[0].amount").value(3.5))
        .andExpect(jsonPath("$[1].material.id").value(gasId.toString()))
        .andExpect(jsonPath("$[1].quality").value(640));

    assertThat(bookedRows(memberId))
        .as("both entries are committed for the member, in the member's Staffel")
        .containsExactlyInAnyOrder(oreId + "@" + squadronId, gasId + "@" + squadronId);
    assertThat(createdEvents(memberId)).as("each entry records its own audit event").isEqualTo(2);
  }

  @Test
  void aRefusedEntryBooksNoneAndNamesItsPosition() throws Exception {
    batch(
            asMember(memberId),
            entry(oreId, locationId, 500, 3.5),
            entry(gasId, locationId, 640, 2.0),
            entry(hiddenId, locationId, 700, 1.0))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.code").value("CATALOGUE_MATERIAL_RETIRED"))
        .andExpect(jsonPath("$.materialId").value(hiddenId.toString()))
        .andExpect(jsonPath("$.entry").value(3));

    assertThat(bookedRows(memberId))
        .as("the two entries before the refused one are rolled back")
        .isEmpty();
    assertThat(createdEvents(memberId)).as("no audit event outlives the rollback").isZero();
  }

  @Test
  void anUnknownLocationOnTheFirstEntryNamesEntryOne() throws Exception {
    batch(
            asMember(memberId),
            entry(oreId, UUID.randomUUID(), 500, 3.5),
            entry(gasId, locationId, 640, 2.0))
        .andExpect(status().isNotFound())
        .andExpect(jsonPath("$.code").value("NOT_FOUND"))
        .andExpect(jsonPath("$.entry").value(1));

    assertThat(bookedRows(memberId)).isEmpty();
  }

  @Test
  void anInvalidEntryIsRefusedWithItsFieldPathBeforeAnythingIsBooked() throws Exception {
    batch(
            asMember(memberId),
            entry(oreId, locationId, 500, 3.5),
            entry(gasId, locationId, null, 2.0))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"))
        .andExpect(jsonPath("$.fieldErrors[0].field").value(startsWith("items[1].")));

    assertThat(bookedRows(memberId)).isEmpty();
  }

  @Test
  void refusesMoreEntriesThanTheLimit() throws Exception {
    InventoryItemCreateDto one = entry(oreId, locationId, 500, 1.0);
    batch(
            asMember(memberId),
            Collections.nCopies(InventoryItemBatchCreateDto.MAX_ITEMS + 1, one)
                .toArray(InventoryItemCreateDto[]::new))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));

    assertThat(bookedRows(memberId)).isEmpty();
  }

  @Test
  void booksExactlyTheLimit() throws Exception {
    InventoryItemCreateDto one = entry(oreId, locationId, 500, 1.0);
    batch(
            asMember(memberId),
            Collections.nCopies(InventoryItemBatchCreateDto.MAX_ITEMS, one)
                .toArray(InventoryItemCreateDto[]::new))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.length()").value(InventoryItemBatchCreateDto.MAX_ITEMS));

    assertThat(bookedRows(memberId)).hasSize(InventoryItemBatchCreateDto.MAX_ITEMS);
  }

  @Test
  void refusesAnEmptyBooking() throws Exception {
    batch(asMember(memberId))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
  }

  @Test
  void bookingForAFellowMemberOfTheStaffelBooksIntoTheirLager() throws Exception {
    InventoryItemCreateDto forFellow = entryFor(otherMemberId, oreId, 500);

    batch(asMember(memberId), forFellow, entryFor(otherMemberId, gasId, 640))
        .andExpect(status().isOk());

    assertThat(bookedRows(otherMemberId)).hasSize(2);
    assertThat(bookedRows(memberId)).isEmpty();
  }

  @Test
  void aMemberCannotBookSeveralEntriesForSomeoneOutsideTheirUnits() throws Exception {
    batch(asMember(memberId), entryFor(outsiderId, oreId, 500), entryFor(outsiderId, gasId, 640))
        .andExpect(status().isForbidden());

    assertThat(bookedRows(outsiderId)).isEmpty();
  }

  @Test
  void entriesOfOneLotMergeIntoTheStockTheMemberAlreadyHolds() throws Exception {
    mockMvc
        .perform(
            post("/api/v1/inventory")
                .with(asMember(memberId))
                .contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsString(entry(oreId, locationId, 500, 1.0))))
        .andExpect(status().isOk());

    batch(
            asMember(memberId),
            merging(entry(oreId, locationId, 500, 2.0)),
            merging(entry(oreId, locationId, 500, 4.0)),
            entry(gasId, locationId, 640, 1.5))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.length()").value(3));

    assertThat(bookedRows(memberId))
        .as("both ore entries joined the held ore, the gas entry is a row of its own")
        .containsExactlyInAnyOrder(oreId + "@" + squadronId, gasId + "@" + squadronId);
    assertThat(
            jdbc.queryForObject(
                "SELECT amount FROM inventory_item WHERE user_id = ? AND material_id = ?",
                Double.class,
                memberId,
                oreId))
        .isEqualTo(7.0);
  }

  @Test
  void anEntryAllocatedToAnOrderOrMissionIsRefused() throws Exception {
    InventoryItemCreateDto plain = entry(oreId, locationId, 500, 3.5);
    InventoryItemCreateDto allocated =
        new InventoryItemCreateDto(
            null,
            gasId,
            null,
            locationId,
            640,
            2.0,
            false,
            false,
            UUID.randomUUID(),
            null,
            squadronId,
            false,
            null,
            null);

    batch(asMember(memberId), plain, allocated)
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"))
        .andExpect(jsonPath("$.fieldErrors[0].field").value("freeOfAllocations"));

    assertThat(bookedRows(memberId)).isEmpty();
  }

  /**
   * Posts a booking.
   *
   * @param caller the token of the caller
   * @param entries the entries in order
   * @return the result of the call
   * @throws Exception when the call cannot be made
   */
  private @NotNull ResultActions batch(
      @NotNull RequestPostProcessor caller, InventoryItemCreateDto... entries) throws Exception {
    return mockMvc.perform(
        post(BATCH)
            .with(caller)
            .contentType(MediaType.APPLICATION_JSON)
            .content(json.writeValueAsString(new InventoryItemBatchCreateDto(List.of(entries)))));
  }

  /**
   * Builds one shared material entry of the caller in the fixture Staffel.
   *
   * @param materialId the material
   * @param location the location
   * @param quality the quality, or {@code null} for an invalid entry
   * @param amount the amount
   * @return the entry
   */
  private @NotNull InventoryItemCreateDto entry(
      @NotNull UUID materialId, @NotNull UUID location, @Nullable Integer quality, double amount) {
    return new InventoryItemCreateDto(
        null,
        materialId,
        null,
        location,
        quality,
        amount,
        false,
        false,
        null,
        null,
        squadronId,
        false,
        null,
        null);
  }

  /**
   * Builds one material entry booked into another member's Lager, stamped automatically.
   *
   * @param holder the member who receives the stock
   * @param materialId the material
   * @param quality the quality
   * @return the entry
   */
  private @NotNull InventoryItemCreateDto entryFor(
      @NotNull UUID holder, @NotNull UUID materialId, int quality) {
    return new InventoryItemCreateDto(
        holder,
        materialId,
        null,
        locationId,
        quality,
        3.5,
        false,
        false,
        null,
        null,
        null,
        false,
        null,
        null);
  }

  /**
   * Opts an entry into merging with matching stock.
   *
   * @param entry the entry
   * @return the same entry with the merge opt-in set
   */
  private static @NotNull InventoryItemCreateDto merging(@NotNull InventoryItemCreateDto entry) {
    return new InventoryItemCreateDto(
        entry.userId(),
        entry.materialId(),
        entry.gameItemId(),
        entry.locationId(),
        entry.quality(),
        entry.amount(),
        entry.personal(),
        entry.stolen(),
        entry.missionId(),
        entry.jobOrderId(),
        entry.owningOrgUnitId(),
        true,
        entry.jobOrderAllocations(),
        entry.missionAllocations());
  }

  /**
   * Lists the committed rows of a member as {@code materialId@owningOrgUnitId}.
   *
   * @param userId the member
   * @return one value per row
   */
  private @NotNull List<String> bookedRows(@NotNull UUID userId) {
    return jdbc.queryForList(
        "SELECT material_id || '@' || owning_org_unit_id FROM inventory_item WHERE user_id = ?",
        String.class,
        userId);
  }

  /**
   * Counts the committed creation events a member recorded.
   *
   * @param userId the acting member
   * @return the number of {@code INVENTORY_ITEM_CREATED} events
   */
  private int createdEvents(@NotNull UUID userId) {
    Integer count =
        jdbc.queryForObject(
            "SELECT count(*) FROM audit_event WHERE actor_user_id = ?"
                + " AND event_type = 'INVENTORY_ITEM_CREATED'",
            Integer.class,
            userId);
    return count == null ? 0 : count;
  }

  /**
   * Creates a committed member of the Staffel.
   *
   * @param username the login
   * @param squadron the Staffel
   * @return the member's id
   */
  private @NotNull UUID member(@NotNull String username, @NotNull Squadron squadron) {
    User saved = userRepository.getReferenceById(user(username));
    OrgUnitMembership membership = new OrgUnitMembership();
    membership.setId(new OrgUnitMembershipId(saved.getId(), squadron.getId()));
    membership.setUser(saved);
    membership.setKind(OrgUnitKind.SQUADRON);
    membership.setJoinedAt(Instant.now());
    orgUnitMembershipRepository.save(membership);
    return saved.getId();
  }

  /**
   * Creates a committed user without any membership.
   *
   * @param username the login
   * @return the user's id
   */
  private @NotNull UUID user(@NotNull String username) {
    User user = new User();
    user.setId(committed.user(UUID.randomUUID()));
    user.setUsername(username);
    return userRepository.save(user).getId();
  }

  /**
   * Creates a committed SCU material.
   *
   * @param name the name
   * @param visible whether members may book it
   * @return the material's id
   */
  private @NotNull UUID material(@NotNull String name, boolean visible) {
    Material material = new Material();
    material.setName(name);
    material.setType(MaterialType.REFINED);
    material.setQuantityType(QuantityType.SCU);
    material.setIsVisible(visible);
    return committed.material(materialRepository.save(material).getId());
  }

  /**
   * Builds the token of a plain member.
   *
   * @param userId the member
   * @return the token
   */
  private @NotNull RequestPostProcessor asMember(@NotNull UUID userId) {
    return jwt()
        .jwt(builder -> builder.subject(userId.toString()))
        .authorities(new SimpleGrantedAuthority("ROLE_KRT_MEMBER"));
  }
}
