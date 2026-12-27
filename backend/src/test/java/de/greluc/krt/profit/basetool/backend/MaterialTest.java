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

package de.greluc.krt.profit.basetool.backend;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import de.greluc.krt.profit.basetool.backend.catalogue.api.Material;
import de.greluc.krt.profit.basetool.backend.catalogue.api.MaterialPrice;
import de.greluc.krt.profit.basetool.backend.catalogue.api.MaterialRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.api.MaterialType;
import de.greluc.krt.profit.basetool.backend.catalogue.api.QuantityType;
import de.greluc.krt.profit.basetool.backend.catalogue.api.Terminal;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.MaterialPriceRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.TerminalRepository;
import de.greluc.krt.profit.basetool.backend.identity.api.User;
import de.greluc.krt.profit.basetool.backend.identity.api.UserRepository;
import java.math.BigDecimal;
import java.util.UUID;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.context.WebApplicationContext;
import tools.jackson.databind.json.JsonMapper;

@SpringBootTest
@Transactional
class MaterialTest {

  @Autowired private WebApplicationContext context;

  private MockMvc mockMvc;

  @Autowired private MaterialRepository materialRepository;

  @Autowired private TerminalRepository terminalRepository;

  @Autowired private MaterialPriceRepository materialPriceRepository;

  @Autowired private UserRepository userRepository;

  private final JsonMapper objectMapper = JsonMapper.builder().build();

  private User adminUser;
  private User officerUser;
  private User roleLessUser;

  @BeforeEach
  void setUp() {
    mockMvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();

    adminUser = new User();
    adminUser.setId(UUID.randomUUID());
    adminUser.setUsername("adminMat");
    userRepository.save(adminUser);

    officerUser = new User();
    officerUser.setId(UUID.randomUUID());
    officerUser.setUsername("officerMat");
    userRepository.save(officerUser);

    roleLessUser = new User();
    roleLessUser.setId(UUID.randomUUID());
    roleLessUser.setUsername("guestMat");
    userRepository.save(roleLessUser);
  }

  @Test
  void pricesOverview_servesTheBestExpectedPrices_sortedAndPagedToASignedInMember()
      throws Exception {
    String name = "Overview " + UUID.randomUUID();
    Terminal terminal = new Terminal();
    terminal.setName("Terminal " + UUID.randomUUID());
    terminalRepository.save(terminal);
    price(terminal, name + " A", "10", "600", "12.5", "540");
    price(terminal, name + " B", "20", "560", null, null);

    mockMvc
        .perform(
            overview(name, "0").with(jwt().authorities(new SimpleGrantedAuthority("ROLE_MEMBER"))))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.totalElements").value(2))
        .andExpect(jsonPath("$.content.length()").value(1))
        .andExpect(jsonPath("$.content[0].name").value(name + " B"))
        .andExpect(jsonPath("$.content[0].minPriceBuy").value(20))
        .andExpect(jsonPath("$.content[0].maxPriceSell").value(560));
    mockMvc
        .perform(
            overview(name, "1").with(jwt().authorities(new SimpleGrantedAuthority("ROLE_MEMBER"))))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.content[0].name").value(name + " A"))
        .andExpect(jsonPath("$.content[0].minPriceBuy").value(12.5))
        .andExpect(jsonPath("$.content[0].maxPriceSell").value(540));
    mockMvc.perform(overview(name, "0")).andExpect(status().isUnauthorized());
  }

  private static MockHttpServletRequestBuilder overview(String name, String page) {
    return get("/api/v1/materials/prices-overview")
        .param("name", name)
        .param("sort", "maxPriceSell,desc")
        .param("page", page)
        .param("size", "1");
  }

  private void price(
      Terminal terminal,
      String name,
      String buy,
      String sell,
      @Nullable String buyAverage,
      @Nullable String sellAverage) {
    Material material = new Material();
    material.setName(name);
    material.setType(MaterialType.RAW);
    MaterialPrice price = new MaterialPrice();
    price.setMaterial(materialRepository.save(material));
    price.setTerminal(terminal);
    price.setPriceBuy(new BigDecimal(buy));
    price.setPriceSell(new BigDecimal(sell));
    price.setPriceBuyAvg(buyAverage == null ? null : new BigDecimal(buyAverage));
    price.setPriceSellAvg(sellAverage == null ? null : new BigDecimal(sellAverage));
    materialPriceRepository.save(price);
  }

  @Test
  void testCreateMaterial_Admin_Allowed() throws Exception {
    Material material = new Material();
    material.setName("New Material " + UUID.randomUUID());
    material.setDescription("Valuable");
    material.setType(MaterialType.RAW);
    material.setQuantityType(QuantityType.SCU);

    String response =
        mockMvc
            .perform(
                post("/api/v1/materials")
                    .with(
                        jwt()
                            .jwt(builder -> builder.subject(adminUser.getId().toString()))
                            .authorities(
                                new SimpleGrantedAuthority("ROLE_ADMIN"),
                                new SimpleGrantedAuthority("USER_MANAGE"),
                                new SimpleGrantedAuthority("MISSION_MANAGE"),
                                new SimpleGrantedAuthority("HANGAR_MANAGE"),
                                new SimpleGrantedAuthority("REFINERY_MANAGE")))
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(objectMapper.writeValueAsString(material)))
            .andExpect(status().isOk())
            .andReturn()
            .getResponse()
            .getContentAsString();

    UUID createdId = UUID.fromString(objectMapper.readTree(response).path("id").asString());
    Material created = materialRepository.findById(createdId).orElseThrow();
    assertEquals(material.getName(), created.getName());
    assertEquals(material.getDescription(), created.getDescription());
    assertEquals(MaterialType.RAW, created.getType());
    assertEquals(QuantityType.SCU, created.getQuantityType());
  }

  @Test
  void testCreateMaterial_Officer_Forbidden() throws Exception {
    Material material = new Material();
    material.setName("Illegal Material");
    material.setType(MaterialType.REFINED);
    material.setQuantityType(QuantityType.SCU);

    mockMvc
        .perform(
            post("/api/v1/materials")
                .with(
                    jwt()
                        .jwt(builder -> builder.subject(officerUser.getId().toString()))
                        .authorities(new SimpleGrantedAuthority("ROLE_OFFICER")))
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(material)))
        .andExpect(status().isForbidden());
  }

  @Test
  void testCreateMaterial_RoleLess_Forbidden() throws Exception {
    Material material = new Material();
    material.setName("Illegal Material");
    material.setType(MaterialType.REFINED);
    material.setQuantityType(QuantityType.SCU);

    mockMvc
        .perform(
            post("/api/v1/materials")
                .with(
                    jwt()
                        .jwt(builder -> builder.subject(roleLessUser.getId().toString()))
                        .authorities(new SimpleGrantedAuthority("ROLE_NO_ROLE")))
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(material)))
        .andExpect(status().isForbidden());
  }

  @Test
  void testUpdateMaterial_Admin_Allowed() throws Exception {
    Material material = new Material();
    material.setName("Old Material");
    material.setType(MaterialType.NO_REFINE);
    material.setIsManualRawMaterial(false);
    material = materialRepository.save(material);

    material.setName("Updated Material");
    material.setIsManualRawMaterial(true);

    mockMvc
        .perform(
            put("/api/v1/materials/" + material.getId())
                .with(
                    jwt()
                        .jwt(builder -> builder.subject(adminUser.getId().toString()))
                        .authorities(
                            new SimpleGrantedAuthority("ROLE_ADMIN"),
                            new SimpleGrantedAuthority("USER_MANAGE"),
                            new SimpleGrantedAuthority("MISSION_MANAGE"),
                            new SimpleGrantedAuthority("HANGAR_MANAGE"),
                            new SimpleGrantedAuthority("REFINERY_MANAGE")))
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(material)))
        .andExpect(status().isOk());

    Material loaded = materialRepository.findById(material.getId()).orElseThrow();
    assertEquals("Updated Material", loaded.getName());
    assertEquals(true, loaded.getIsManualRawMaterial());
  }

  @Test
  void testDeleteMaterial_Admin_Allowed() throws Exception {
    Material material = new Material();
    material.setName("To Delete");
    material.setType(MaterialType.RAW);
    material = materialRepository.save(material);

    mockMvc
        .perform(
            delete("/api/v1/materials/" + material.getId())
                .with(
                    jwt()
                        .jwt(builder -> builder.subject(adminUser.getId().toString()))
                        .authorities(
                            new SimpleGrantedAuthority("ROLE_ADMIN"),
                            new SimpleGrantedAuthority("USER_MANAGE"),
                            new SimpleGrantedAuthority("MISSION_MANAGE"),
                            new SimpleGrantedAuthority("HANGAR_MANAGE"),
                            new SimpleGrantedAuthority("REFINERY_MANAGE"))))
        .andExpect(status().isOk());

    assertTrue(materialRepository.findById(material.getId()).isEmpty());
  }
}
