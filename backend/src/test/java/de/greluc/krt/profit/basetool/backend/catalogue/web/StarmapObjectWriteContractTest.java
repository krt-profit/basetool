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

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;

import de.greluc.krt.profit.basetool.backend.kernel.Permissions;
import de.greluc.krt.profit.basetool.backend.kernel.Roles;
import de.greluc.krt.profit.basetool.backend.support.TestPlaces;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.context.WebApplicationContext;
import tools.jackson.databind.json.JsonMapper;

/**
 * Every admin write that names a starmap object needs the P4K GUID the admin saw: without it the
 * request is malformed, with another one it is a conflict, with the current one it is written
 * (REQ-P4K-117).
 */
@SpringBootTest
@Transactional
class StarmapObjectWriteContractTest {

  private static final String STARMAP = "/api/v1/catalog/admin/starmap";

  @Autowired private WebApplicationContext context;
  @Autowired private JdbcTemplate jdbc;
  @Autowired private JsonMapper jsonMapper;

  private MockMvc mockMvc;
  private UUID adminId;
  private UUID objectId;
  private UUID cityId;

  @BeforeEach
  void setUp() {
    mockMvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
    adminId = UUID.randomUUID();
    jdbc.update("INSERT INTO app_user (id) VALUES (?)", adminId);
    objectId = TestPlaces.visibleNode(jdbc);
    cityId = UUID.randomUUID();
    jdbc.update(
        "INSERT INTO city (id, version, created_at, updated_at, name) VALUES (?, 0, now(), now(),"
            + " ?)",
        cityId,
        "Krt Contract City");
  }

  @Test
  void aNewStoragePlace_needsTheGuidTheAdminSaw() throws Exception {
    Map<String, Object> body = new HashMap<>();
    body.put("name", "Krt Contract Depot");
    body.put("hidden", false);
    body.put("homeLocation", false);
    body.put("starmapObjectId", objectId);

    assertGuidIsRequired(() -> post("/api/v1/locations"), body);
  }

  @Test
  void aDismissal_needsTheGuidTheAdminSaw() throws Exception {
    jdbc.update(
        "UPDATE starmap_object SET storage_slots = 1, storage_visible_to_player = TRUE"
            + " WHERE id = ?",
        objectId);

    assertGuidIsRequired(
        () -> post(STARMAP + "/storage-proposals/{id}/dismissal", objectId), new HashMap<>());
  }

  @Test
  void aLink_needsTheGuidTheAdminSaw() throws Exception {
    assertGuidIsRequired(this::link, linkBody());
  }

  @Test
  void aMovedPlace_needsTheGuidTheAdminSaw() throws Exception {
    Map<String, Object> body = linkBody();
    body.put("starmapObjectGuid", TestPlaces.guidOf(jdbc, objectId));
    body.put("expectedStoragePlaceId", TestPlaces.visibleNode(jdbc));

    assertThat(statusOf(link(), body)).isEqualTo(HttpStatus.BAD_REQUEST);
  }

  @NotNull
  private MockHttpServletRequestBuilder link() {
    return put(STARMAP + "/places/CITY/{id}/link", cityId);
  }

  @NotNull
  private Map<String, Object> linkBody() {
    Map<String, Object> body = new HashMap<>();
    body.put("action", "SET");
    body.put("starmapObjectId", objectId);
    body.put("expectedManual", false);
    return body;
  }

  /**
   * Asserts that a write is malformed without the GUID, a conflict with another object's one and
   * accepted with the current one.
   *
   * @param request builds the request
   * @param body the body without the GUID
   */
  private void assertGuidIsRequired(@NotNull Write request, @NotNull Map<String, Object> body)
      throws Exception {
    assertThat(statusOf(request.build(), body)).isEqualTo(HttpStatus.BAD_REQUEST);
    body.put("starmapObjectGuid", UUID.randomUUID());
    assertThat(statusOf(request.build(), body)).isEqualTo(HttpStatus.CONFLICT);
    body.put("starmapObjectGuid", TestPlaces.guidOf(jdbc, objectId));
    assertThat(statusOf(request.build(), body).is2xxSuccessful()).isTrue();
  }

  @NotNull
  private HttpStatus statusOf(
      @NotNull MockHttpServletRequestBuilder request, @NotNull Map<String, Object> body)
      throws Exception {
    return HttpStatus.valueOf(
        mockMvc
            .perform(
                request
                    .with(
                        jwt()
                            .jwt(token -> token.subject(adminId.toString()))
                            .authorities(
                                new SimpleGrantedAuthority(
                                    Roles.authority(Roles.CATALOGUE_CURATOR)),
                                new SimpleGrantedAuthority(Permissions.CATALOGUE_CORRECT)))
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(jsonMapper.writeValueAsString(body)))
            .andReturn()
            .getResponse()
            .getStatus());
  }

  /** Builds one write request. */
  @FunctionalInterface
  private interface Write {

    /**
     * Builds the request.
     *
     * @return a new request
     */
    @NotNull
    MockHttpServletRequestBuilder build();
  }
}
