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

package de.greluc.krt.profit.basetool.backend.catalogue.web;

import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.empty;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.is;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import de.greluc.krt.profit.basetool.backend.catalogue.api.GameItem;
import de.greluc.krt.profit.basetool.backend.catalogue.api.GameItemRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipType;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipTypeRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.GameItemLoadoutPort;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.GameItemLoadoutPortRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.GameItemTags;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.GameItemTagsRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.ShipTypeLoadoutPort;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.ShipTypeLoadoutPortRepository;
import de.greluc.krt.profit.basetool.backend.kernel.Roles;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.context.WebApplicationContext;

/**
 * A ship type's default loadout and the items each port takes by the fit rule, over HTTP
 * (REQ-P4K-103).
 */
@SpringBootTest
@Transactional
class ShipLoadoutControllerMvcTest {

  private static final String BASE = "/api/v1/ship-types/{id}/loadout";

  /** An item type no other fixture uses, so the fitting items are this fixture's own. */
  private static final String GUN = "KrtFitTestGun";

  @Autowired private WebApplicationContext context;
  @Autowired private ShipTypeRepository shipTypeRepository;
  @Autowired private GameItemRepository gameItemRepository;
  @Autowired private GameItemTagsRepository tagsRepository;
  @Autowired private ShipTypeLoadoutPortRepository portRepository;
  @Autowired private GameItemLoadoutPortRepository itemPortRepository;
  @Autowired private JdbcTemplate jdbcTemplate;

  private MockMvc mockMvc;
  private final UUID memberId = UUID.randomUUID();
  private UUID shipTypeId;
  private GameItem occupant;

  @BeforeEach
  void setUp() {
    jdbcTemplate.update(
        "INSERT INTO app_user (id, username, version) VALUES (?, ?, 0)",
        memberId,
        "loadout-mvc-" + memberId);
    mockMvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
    ShipType shipType = new ShipType();
    shipType.setName("Krt Loadout Hull " + memberId);
    shipType.setItemPortTags(List.of("KRT_Scythe"));
    shipType.setRequiredItemTags(List.of());
    shipTypeId = shipTypeRepository.save(shipType).getId();
    occupant = item("Krt Factory Gun", "Gun", 5, null);
    item("Krt Alpha Gun", "Gun", 2, List.of());
    item("Krt Beta Gun", "UNDEFINED", 1, List.of("$krt_hull"));
    item("Krt Gamma Gun", "Gun", 3, List.of("Krt_Other_Base"));
    item("Krt Delta Gun", "Gun", 2, null);
    item("Krt Epsilon Gun", "Gun", 2, List.of("krt_scythe"));
    item("Krt Big Gun", "Gun", 4, List.of());
    item("Krt Rocket", "Rocket", 2, List.of());
    item("Krt Hidden Gun", "Gun", 2, List.of()).setP4kHiddenAt(Instant.now());
    gameItemRepository.flush();
    ShipTypeLoadoutPort nose = port(null, 0, "hardpoint_nose", List.of(GUN + ".Gun"), List.of());
    nose.setMinSize(1);
    nose.setMaxSize(3);
    nose.setPortTags(List.of("$Krt_Hull"));
    nose.setDisplayNameEn("Nose Hardpoint");
    nose.setDisplayNameDe("Bug-Waffenpunkt");
    nose.setItemGuid(UUID.randomUUID());
    nose.setGameItemId(occupant.getId());
    portRepository.saveAll(
        List.of(
            nose,
            port(nose, 0, "mount", List.of(GUN), List.of("uneditable")),
            port(null, 1, "hardpoint_hidden", List.of(GUN), List.of("invisible")),
            port(null, 2, "attach_typeless", List.of(), List.of())));
    portRepository.flush();
  }

  /**
   * Saves a catalogue item of the fixture's gun type.
   *
   * @param name the name
   * @param subType the subtype in the game files
   * @param size the size in the game files
   * @param requiredTags the tags it requires, or {@code null} to store no tags of it
   * @return the saved item
   */
  @NotNull
  private GameItem item(
      @NotNull String name,
      @NotNull String subType,
      int size,
      @Nullable List<String> requiredTags) {
    GameItem item = new GameItem();
    item.setName(name);
    item.setP4kType(GUN);
    item.setP4kSubType(subType);
    item.setP4kSize(size);
    GameItem saved = gameItemRepository.save(item);
    if (requiredTags != null) {
      tagsRepository.save(new GameItemTags(saved.getId(), List.of(GUN), requiredTags, null));
    }
    return saved;
  }

  /**
   * Builds one port of the fixture ship.
   *
   * @param parent the parent port, or {@code null} for a top-level port
   * @param position the place among its siblings
   * @param name the port name
   * @param types the item types it takes
   * @param flags the port flags
   * @return the unsaved port
   */
  @NotNull
  private ShipTypeLoadoutPort port(
      @Nullable ShipTypeLoadoutPort parent,
      int position,
      @NotNull String name,
      @NotNull List<String> types,
      @NotNull List<String> flags) {
    ShipTypeLoadoutPort port = new ShipTypeLoadoutPort();
    port.setId(UUID.randomUUID());
    port.setShipTypeId(shipTypeId);
    port.setParentId(parent == null ? null : parent.getId());
    port.setPosition(position);
    port.setName(name);
    port.setTypes(types);
    port.setFlags(flags);
    port.setPortTags(List.of());
    port.setRequiredTags(List.of());
    return port;
  }

  /**
   * Signs the request in as a member.
   *
   * @param request the request
   * @return the signed-in request
   */
  @NotNull
  private MockHttpServletRequestBuilder asMember(@NotNull MockHttpServletRequestBuilder request) {
    return request.with(
        jwt()
            .jwt(token -> token.subject(memberId.toString()))
            .authorities(new SimpleGrantedAuthority("ROLE_" + Roles.KRT_MEMBER)));
  }

  @Test
  void aMember_readsTheShownPorts_withTheirPathsConstraintsAndOccupants() throws Exception {
    mockMvc
        .perform(asMember(get(BASE, shipTypeId)))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.shipTypeId", is(shipTypeId.toString())))
        .andExpect(jsonPath("$.itemPortTags", contains("KRT_Scythe")))
        .andExpect(jsonPath("$.requiredItemTags", empty()))
        .andExpect(jsonPath("$.ports[*].path", contains("hardpoint_nose")))
        .andExpect(jsonPath("$.ports[0].displayName", is("Nose Hardpoint")))
        .andExpect(jsonPath("$.ports[0].displayNameDe", is("Bug-Waffenpunkt")))
        .andExpect(jsonPath("$.ports[0].minSize", is(1)))
        .andExpect(jsonPath("$.ports[0].maxSize", is(3)))
        .andExpect(jsonPath("$.ports[0].types", contains(GUN + ".Gun")))
        .andExpect(jsonPath("$.ports[0].portTags", contains("$Krt_Hull")))
        .andExpect(jsonPath("$.ports[0].requiredTags", empty()))
        .andExpect(jsonPath("$.ports[0].fixed", is(false)))
        .andExpect(jsonPath("$.ports[0].occupant.itemId", is(occupant.getId().toString())))
        .andExpect(jsonPath("$.ports[0].occupant.name", is("Krt Factory Gun")))
        .andExpect(jsonPath("$.ports[0].ports[*].path", contains("hardpoint_nose/mount")))
        .andExpect(jsonPath("$.ports[0].ports[0].fixed", is(true)));
  }

  @Test
  void theFittingItems_listTheOccupantFirst_thenTheItemsThatFit_thenTheUnverifiedOnes()
      throws Exception {
    mockMvc
        .perform(asMember(get(BASE + "/fitting-items", shipTypeId).param("path", "HARDPOINT_NOSE")))
        .andExpect(status().isOk())
        .andExpect(
            jsonPath(
                "$.content[*].name",
                contains(
                    "Krt Factory Gun",
                    "Krt Alpha Gun",
                    "Krt Beta Gun",
                    "Krt Epsilon Gun",
                    "Krt Delta Gun")))
        .andExpect(jsonPath("$.totalElements", is(5)))
        .andExpect(jsonPath("$.content[0].factoryOccupant", is(true)))
        .andExpect(jsonPath("$.content[0].verdict", is("FITS")))
        .andExpect(jsonPath("$.content[1].reasons", empty()))
        .andExpect(jsonPath("$.content[3].verdict", is("FITS")))
        .andExpect(jsonPath("$.content[3].size", is(2)))
        .andExpect(jsonPath("$.content[3].type", is(GUN)))
        .andExpect(jsonPath("$.content[4].verdict", is("UNVERIFIED")))
        .andExpect(jsonPath("$.content[4].reasons", contains("ITEM_TAGS_UNKNOWN")));
  }

  @Test
  void withoutTheVehicleTags_everyItemButTheOccupantIsUnverified() throws Exception {
    ShipType shipType = shipTypeRepository.findById(shipTypeId).orElseThrow();
    shipType.setItemPortTags(null);
    shipType.setRequiredItemTags(null);
    shipTypeRepository.flush();

    mockMvc
        .perform(asMember(get(BASE + "/fitting-items", shipTypeId).param("path", "hardpoint_nose")))
        .andExpect(status().isOk())
        .andExpect(
            jsonPath(
                "$.content[*].name",
                contains(
                    "Krt Factory Gun",
                    "Krt Alpha Gun",
                    "Krt Beta Gun",
                    "Krt Delta Gun",
                    "Krt Epsilon Gun",
                    "Krt Gamma Gun")))
        .andExpect(jsonPath("$.content[0].verdict", is("FITS")))
        .andExpect(jsonPath("$.content[1].reasons", contains("VEHICLE_TAGS_UNKNOWN")))
        .andExpect(
            jsonPath(
                "$.content[5].reasons", contains("VEHICLE_TAGS_UNKNOWN", "PORT_TAGS_INCOMPLETE")));
  }

  @Test
  void theFittingItems_arePaged() throws Exception {
    mockMvc
        .perform(
            asMember(
                get(BASE + "/fitting-items", shipTypeId)
                    .param("path", "hardpoint_nose")
                    .param("page", "1")
                    .param("size", "2")))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.content[*].name", contains("Krt Beta Gun", "Krt Epsilon Gun")))
        .andExpect(jsonPath("$.totalElements", is(5)))
        .andExpect(jsonPath("$.totalPages", is(3)));
  }

  @Test
  void aFixedNestedPort_takesOnlyItsOccupant_soWithoutOneItListsNothing() throws Exception {
    mockMvc
        .perform(
            asMember(
                get(BASE + "/fitting-items", shipTypeId).param("path", "hardpoint_nose/mount")))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.content", empty()));
  }

  @Test
  void aHiddenPortOfTheSixTypes_isRead_andTakesAFittingItem_whileAnotherHiddenOneTakesNone()
      throws Exception {
    portRepository.saveAllAndFlush(
        List.of(port(null, 3, "radar", List.of("Radar"), List.of("invisible"))));
    GameItem radar = item("Krt Radar", "MidRangeRadar", 1, List.of());
    radar.setP4kType("Radar");
    gameItemRepository.flush();

    mockMvc
        .perform(asMember(get(BASE, shipTypeId)))
        .andExpect(jsonPath("$.ports[*].path", contains("hardpoint_nose", "radar")));
    mockMvc
        .perform(
            asMember(
                get(BASE + "/fitting-items", shipTypeId)
                    .param("path", "radar")
                    .param("size", "50")))
        .andExpect(jsonPath("$.content[*].name", hasItem("Krt Radar")));
    mockMvc
        .perform(
            asMember(get(BASE + "/fitting-items", shipTypeId).param("path", "hardpoint_hidden")))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.content", empty()));
  }

  @Test
  void belowASwappedPart_itsOwnPortsDecide_andTheVehiclesTagsOnlyLeaveTheFitUnverified()
      throws Exception {
    GameItem swapped = item("Krt Swapped Mount", "Mount", 2, List.of());
    gameItemRepository.flush();
    GameItemLoadoutPort mount = new GameItemLoadoutPort();
    mount.setId(UUID.randomUUID());
    mount.setOwnerItemId(swapped.getId());
    mount.setName("mount");
    mount.setTypes(List.of(GUN + ".Rocket"));
    mount.setFlags(List.of());
    mount.setPortTags(List.of());
    mount.setRequiredTags(List.of());
    itemPortRepository.saveAndFlush(mount);
    item("Krt Vehicle Rocket", "Rocket", 2, List.of("krt_scythe"));
    gameItemRepository.flush();

    mockMvc
        .perform(fittingItemsBelow(swapped.getId(), "hardpoint_nose/MOUNT"))
        .andExpect(status().isOk())
        .andExpect(
            jsonPath(
                "$.content[*].name", contains("Krt Rocket", "Krt Beta Gun", "Krt Vehicle Rocket")))
        .andExpect(jsonPath("$.content[0].verdict", is("FITS")))
        .andExpect(jsonPath("$.content[2].verdict", is("UNVERIFIED")))
        .andExpect(jsonPath("$.content[2].reasons", contains("PORT_TAGS_INCOMPLETE")));
    mockMvc
        .perform(fittingItemsBelow(occupant.getId(), "hardpoint_nose/mount"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.content", empty()));
    mockMvc
        .perform(fittingItemsBelow(swapped.getId(), "hardpoint_nose/no_such_port"))
        .andExpect(status().isNotFound());
    mockMvc
        .perform(fittingItemsBelow(swapped.getId(), "hardpoint_nose"))
        .andExpect(status().isNotFound());
    mockMvc
        .perform(fittingItemsBelow(swapped.getId(), "no_such_port/mount"))
        .andExpect(status().isNotFound());
  }

  /**
   * Asks for the fitting items of a port below a mounted item.
   *
   * @param mountedItemId the item mounted above
   * @param path the port's path
   * @return the request of a member
   */
  @NotNull
  private MockHttpServletRequestBuilder fittingItemsBelow(
      @NotNull UUID mountedItemId, @NotNull String path) {
    return asMember(
        get(BASE + "/fitting-items", shipTypeId)
            .param("path", path)
            .param("mountedItemId", mountedItemId.toString()));
  }

  @Test
  void aPathTwoPortsShare_isReportedAndTakesOnlyTheirFactoryOccupants() throws Exception {
    ShipTypeLoadoutPort twin = port(null, 3, "Hardpoint_Nose", List.of(GUN), List.of());
    GameItem other = item("Krt Other Factory Gun", "Gun", 9, List.of());
    gameItemRepository.flush();
    twin.setItemGuid(UUID.randomUUID());
    twin.setGameItemId(other.getId());
    portRepository.saveAndFlush(twin);

    mockMvc
        .perform(asMember(get(BASE, shipTypeId)))
        .andExpect(jsonPath("$.ports[*].pathShared", contains(true, true)))
        .andExpect(jsonPath("$.ports[0].ports[0].pathShared", is(false)));
    mockMvc
        .perform(asMember(get(BASE + "/fitting-items", shipTypeId).param("path", "hardpoint_nose")))
        .andExpect(status().isOk())
        .andExpect(
            jsonPath("$.content[*].name", contains("Krt Factory Gun", "Krt Other Factory Gun")))
        .andExpect(jsonPath("$.content[*].factoryOccupant", contains(true, true)));
  }

  @Test
  void anUnknownPortOrShipType_isNotFound() throws Exception {
    mockMvc
        .perform(asMember(get(BASE + "/fitting-items", shipTypeId).param("path", "no_such_port")))
        .andExpect(status().isNotFound());
    mockMvc.perform(asMember(get(BASE, UUID.randomUUID()))).andExpect(status().isNotFound());
  }

  @Test
  void aSignedInUserWithoutAMemberRole_isRefused() throws Exception {
    mockMvc
        .perform(get(BASE, shipTypeId).with(jwt().jwt(token -> token.subject(memberId.toString()))))
        .andExpect(status().isForbidden());
  }
}
