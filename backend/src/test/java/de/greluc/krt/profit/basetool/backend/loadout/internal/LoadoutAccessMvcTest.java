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

package de.greluc.krt.profit.basetool.backend.loadout.internal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;

import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipType;
import de.greluc.krt.profit.basetool.backend.identity.api.User;
import de.greluc.krt.profit.basetool.backend.kernel.Roles;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutCreateRequest;
import de.greluc.krt.profit.basetool.backend.sharing.api.ShareCodes;
import de.greluc.krt.profit.basetool.backend.sharing.api.ShareKind;
import de.greluc.krt.profit.basetool.backend.sharing.api.ShareTarget;
import de.greluc.krt.profit.basetool.backend.support.HangarFixtures;
import java.util.UUID;
import java.util.function.Function;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.context.WebApplicationContext;

/**
 * An endpoint answers another member's ship or loadout exactly as one that does not exist, so no
 * answer tells that an id is taken (REQ-LOADOUT-001).
 */
@SpringBootTest
@Transactional
class LoadoutAccessMvcTest {

  private static final String LOADOUTS = "/api/v1/loadouts/{id}";
  private static final String NOTES = LOADOUTS + "/notes";
  private static final UUID NOTE = UUID.fromString("7e5b0000-0000-4000-8000-0000000000d1");
  private static final String SHIPS = "/api/v1/loadouts/ships/{id}";
  private static final Pattern CORRELATION_ID = Pattern.compile("\"correlationId\":\"[^\"]+\"");

  @Autowired private WebApplicationContext context;
  @Autowired private LoadoutService loadouts;
  @Autowired private ShareCodes shareCodes;

  private MockMvc mockMvc;
  private User stranger;
  private User owner;
  private UUID ship;
  private UUID loadout;
  private UUID strangersShip;

  @BeforeEach
  void seed() {
    mockMvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
    HangarFixtures hangar = HangarFixtures.of(context).withTag("LoadoutAccess");
    ShipType type = LoadoutFixtures.of(context).withPorts(hangar.shipType("Gladius", true));
    owner = hangar.user("owner");
    stranger = hangar.user("stranger");
    ship = hangar.ship(owner, type).getId();
    strangersShip = hangar.ship(stranger, type).getId();
    loadout = loadouts.create(owner.getId(), ship, new LoadoutCreateRequest("Escort", null)).id();
  }

  /**
   * Lists every endpoint that names a loadout.
   *
   * @return the endpoint's name and its request for a loadout id
   */
  static @NotNull Stream<Arguments> loadoutRequests() {
    return Stream.of(
        request("copy", id -> json(post(LOADOUTS + "/copies", id), "{\"name\":\"Other\"}")),
        request(
            "label",
            id -> json(put(LOADOUTS + "/label", id), "{\"name\":\"Other\",\"labelVersion\":0}")),
        request("read equipment", id -> get(LOADOUTS + "/equipment", id)),
        request("resolved", id -> get(LOADOUTS + "/resolved", id)),
        request(
            "save equipment",
            id ->
                json(
                    put(LOADOUTS + "/equipment", id),
                    "{\"equipmentVersion\":0,\"entries\":[],\"assignments\":[]}")),
        request("read notes", id -> get(NOTES, id)),
        request(
            "create note",
            id -> json(post(NOTES, id), "{\"slot\":\"hardpoint_shield\",\"text\":\"Note\"}")),
        request(
            "change note",
            id -> json(put(NOTES + "/" + NOTE, id), "{\"text\":\"Note\",\"version\":0}")),
        request("delete note", id -> delete(NOTES + "/" + NOTE + "?version=0", id)),
        request(
            "move note",
            id -> json(put(NOTES + "/" + NOTE + "/slot", id), "{\"slot\":\"nose\",\"version\":0}")),
        request(
            "plan swap",
            id ->
                json(
                    post(LOADOUTS + "/swap-plan", id),
                    "{\"entries\":[],\"swap\":{\"slot\":\"nose\"}}")),
        request(
            "move entry",
            id ->
                json(
                    post(LOADOUTS + "/moves", id),
                    "{\"equipmentVersion\":0,\"from\":\"nose\",\"to\":\"tail\",\"replace\":false}")),
        request("share", id -> put(LOADOUTS + "/share", id)),
        request("end share", id -> delete(LOADOUTS + "/share", id)),
        request("delete", id -> delete(LOADOUTS, id)));
  }

  /**
   * Lists every endpoint that names a ship.
   *
   * @return the endpoint's name and its request for a ship id
   */
  static @NotNull Stream<Arguments> shipRequests() {
    return Stream.of(
        request("list", id -> get(SHIPS, id)),
        request("create", id -> json(post(SHIPS, id), "{\"name\":\"Other\"}")),
        request(
            "preview",
            id -> json(post(SHIPS + "/preview", id), "{\"entries\":[],\"assignments\":[]}")),
        request(
            "list candidates",
            id -> json(post(SHIPS + "/candidates", id), "{\"slot\":\"nose\",\"entries\":[]}")),
        request("list paints", id -> get(SHIPS + "/paints", id)),
        request(
            "calculate",
            id -> json(post(SHIPS + "/calculation", id), "{\"entries\":[],\"assignments\":[]}")),
        request("list comparable", id -> get(SHIPS + "/comparison", id)),
        request(
            "compare",
            id ->
                json(
                    post(SHIPS + "/comparison", id),
                    "{\"basis\":\"DEFAULT\",\"entries\":[],\"assignments\":[]}")),
        request("mark", id -> json(put(SHIPS + "/active", id), "{\"activeVersion\":0}")));
  }

  @ParameterizedTest(name = "{0}")
  @MethodSource("loadoutRequests")
  void anotherMembersLoadout_isAnsweredLikeAnUnknownOne(
      String endpoint, Function<UUID, MockHttpServletRequestBuilder> request) throws Exception {
    assertAnsweredAlike(request, loadout);
  }

  @ParameterizedTest(name = "{0}")
  @MethodSource("shipRequests")
  void anotherMembersShip_isAnsweredLikeAnUnknownOne(
      String endpoint, Function<UUID, MockHttpServletRequestBuilder> request) throws Exception {
    assertAnsweredAlike(request, ship);
  }

  @ParameterizedTest(name = "{0}")
  @MethodSource("loadoutsInABody")
  void anotherMembersLoadout_namedInABody_isAnsweredLikeAnUnknownOne(
      String endpoint, Function<UUID, Function<UUID, MockHttpServletRequestBuilder>> request)
      throws Exception {
    assertAnsweredAlike(request.apply(strangersShip), loadout);
  }

  @Test
  void anotherMembersShip_isNoPlaceToTakeAShareOverTo_likeAnUnknownOne() throws Exception {
    String code =
        shareCodes.share(new ShareTarget(ShareKind.LOADOUT, loadout), owner.getId()).value();
    assertAnsweredAlike(
        id ->
            json(
                post("/api/v1/loadouts/shared/take-over"),
                "{\"code\":\"" + code + "\",\"shipId\":\"" + id + "\",\"name\":\"Other\"}"),
        ship);
  }

  /**
   * Lists the endpoints that name a loadout in their body, for one of the caller's ships.
   *
   * @return the endpoint's name and its request for a ship and a loadout id
   */
  static @NotNull Stream<Arguments> loadoutsInABody() {
    Function<UUID, Function<UUID, MockHttpServletRequestBuilder>> mark =
        own ->
            id ->
                json(
                    put(SHIPS + "/active", own),
                    "{\"activeVersion\":0,\"loadoutId\":\"" + id + "\"}");
    Function<UUID, Function<UUID, MockHttpServletRequestBuilder>> compare =
        own ->
            id ->
                json(
                    post(SHIPS + "/comparison", own),
                    "{\"basis\":\"LOADOUT\",\"entries\":[],\"assignments\":[],\"loadoutId\":\""
                        + id
                        + "\"}");
    return Stream.of(Arguments.of("mark", mark), Arguments.of("compare", compare));
  }

  private void assertAnsweredAlike(
      @NotNull Function<UUID, MockHttpServletRequestBuilder> request, @NotNull UUID taken)
      throws Exception {
    UUID unknown = UUID.randomUUID();
    MockHttpServletResponse answer = answer(request.apply(taken));
    MockHttpServletResponse unknownAnswer = answer(request.apply(unknown));

    assertThat(answer.getStatus()).isEqualTo(404);
    assertThat(unknownAnswer.getStatus()).isEqualTo(404);
    assertThat(comparable(answer, taken))
        .contains("NOT_FOUND")
        .isEqualTo(comparable(unknownAnswer, unknown));
  }

  /**
   * Masks what differs between two answers of any kind: the id asked for and the correlation id.
   *
   * @param answer the answer
   * @param asked the id asked for
   * @return the problem body without the two
   */
  private static @NotNull String comparable(
      @NotNull MockHttpServletResponse answer, @NotNull UUID asked) throws Exception {
    return CORRELATION_ID
        .matcher(answer.getContentAsString().replace(asked.toString(), "ID"))
        .replaceAll("");
  }

  private @NotNull MockHttpServletResponse answer(@NotNull MockHttpServletRequestBuilder request)
      throws Exception {
    return mockMvc
        .perform(
            request.with(
                jwt()
                    .jwt(token -> token.subject(stranger.getId().toString()))
                    .authorities(new SimpleGrantedAuthority("ROLE_" + Roles.KRT_MEMBER))))
        .andReturn()
        .getResponse();
  }

  private static @NotNull Arguments request(
      @NotNull String endpoint, @NotNull Function<UUID, MockHttpServletRequestBuilder> request) {
    return Arguments.of(endpoint, request);
  }

  private static @NotNull MockHttpServletRequestBuilder json(
      @NotNull MockHttpServletRequestBuilder request, @NotNull String body) {
    return request.contentType(MediaType.APPLICATION_JSON).content(body);
  }
}
