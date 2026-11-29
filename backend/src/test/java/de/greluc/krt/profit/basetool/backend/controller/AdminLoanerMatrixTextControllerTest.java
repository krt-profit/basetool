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

package de.greluc.krt.profit.basetool.backend.controller;

import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipType;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipTypeRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.web.AdminLoanerMatrixTextController;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.JwtRequestPostProcessor;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

/**
 * {@link AdminLoanerMatrixTextController} is admin-only, answers a stale counter with {@code 409}
 * and a loaner text's mapping to a type that is no flight-ready game type with {@code 400}
 * (REQ-HANGAR-027, REQ-HANGAR-029).
 */
@SpringBootTest
class AdminLoanerMatrixTextControllerTest {

  private static final String BASE = "/api/v1/catalog/admin/loaner-matrix";
  private static final String PREFIX = "Text controller test ";

  @Autowired private WebApplicationContext context;
  @Autowired private ShipTypeRepository shipTypeRepository;
  @Autowired private JdbcTemplate jdbc;

  private MockMvc mockMvc;

  @BeforeEach
  void setUp() {
    clean();
    mockMvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
  }

  @AfterEach
  void tearDown() {
    clean();
  }

  @Test
  void anOfficerCanNeitherReadNorWriteTheTexts() throws Exception {
    UUID text = text("LOANER", "Polaris");
    mockMvc.perform(get(BASE + "/texts").with(officer())).andExpect(status().isForbidden());
    mockMvc
        .perform(get(BASE + "/ship-types").param("kind", "SHIP").with(officer()))
        .andExpect(status().isForbidden());
    mockMvc
        .perform(
            put(BASE + "/texts/{id}/mapping", text)
                .with(officer())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"version\":0,\"shipTypeIds\":[\"" + UUID.randomUUID() + "\"]}"))
        .andExpect(status().isForbidden());
    mockMvc
        .perform(
            post(BASE + "/texts/{id}/ignore", text)
                .with(officer())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"version\":0}"))
        .andExpect(status().isForbidden());
    mockMvc
        .perform(
            post(BASE + "/texts/confirm")
                .with(officer())
                .contentType(MediaType.APPLICATION_JSON)
                .content(
                    "{\"texts\":[{\"id\":\""
                        + text
                        + "\",\"version\":0,\"shipTypeIds\":[\""
                        + UUID.randomUUID()
                        + "\"]}]}"))
        .andExpect(status().isForbidden());
  }

  @Test
  void anAdminMapsATextAndAStaleCounterIsAConflict() throws Exception {
    UUID text = text("LOANER", "Polaris");
    UUID polaris = shipType("Polaris", UUID.randomUUID());

    mockMvc
        .perform(
            put(BASE + "/texts/{id}/mapping", text)
                .with(admin())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"version\":0,\"shipTypeIds\":[\"" + polaris + "\"]}"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.status").value("CONFIRMED"))
        .andExpect(jsonPath("$.version").value(1))
        .andExpect(jsonPath("$.shipTypes[0].name").value(PREFIX + "Polaris"));
    mockMvc
        .perform(
            post(BASE + "/texts/{id}/ignore", text)
                .with(admin())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"version\":0}"))
        .andExpect(status().isConflict());
    mockMvc
        .perform(get(BASE + "/texts").with(admin()).accept(MediaType.APPLICATION_JSON))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.counts.confirmed").isNumber());
  }

  @Test
  void aLoanerTextMappedToATypeTheGameFilesDoNotListIsRefused() throws Exception {
    UUID text = text("LOANER", "Odin");
    UUID odin = shipType("Odin", null);

    mockMvc
        .perform(
            put(BASE + "/texts/{id}/mapping", text)
                .with(admin())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"version\":0,\"shipTypeIds\":[\"" + odin + "\"]}"))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.code").value("CATALOGUE_LOANER_TEXT_MAPPING_REFUSED"));
    mockMvc
        .perform(
            put(BASE + "/texts/{id}/mapping", text)
                .with(admin())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"version\":0,\"shipTypeIds\":[]}"))
        .andExpect(status().isBadRequest());
  }

  private static JwtRequestPostProcessor admin() {
    return jwt().authorities(new SimpleGrantedAuthority("ROLE_ADMIN"));
  }

  private static JwtRequestPostProcessor officer() {
    return jwt().authorities(new SimpleGrantedAuthority("ROLE_OFFICER"));
  }

  private UUID text(String kind, String text) {
    UUID id = UUID.randomUUID();
    jdbc.update(
        "INSERT INTO loaner_matrix_text (id, version, kind, text, resolution)"
            + " VALUES (?, 0, ?, ?, 'OPEN')",
        id,
        kind,
        PREFIX + text);
    return id;
  }

  private UUID shipType(String name, UUID p4kUuid) {
    ShipType shipType = new ShipType();
    shipType.setName(PREFIX + name);
    shipType.setP4kUuid(p4kUuid);
    return shipTypeRepository.saveAndFlush(shipType).getId();
  }

  private void clean() {
    jdbc.update("DELETE FROM loaner_matrix_text WHERE text LIKE '" + PREFIX + "%'");
    jdbc.update("DELETE FROM ship_type WHERE name LIKE '" + PREFIX + "%'");
  }
}
