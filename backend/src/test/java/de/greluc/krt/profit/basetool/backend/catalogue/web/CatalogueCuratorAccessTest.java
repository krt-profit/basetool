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
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;

import de.greluc.krt.profit.basetool.backend.kernel.Permissions;
import de.greluc.krt.profit.basetool.backend.kernel.Roles;
import java.util.UUID;
import java.util.stream.Stream;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.context.WebApplicationContext;

/**
 * The reach of {@code CATALOGUE_CORRECT} over HTTP (REQ-SEC-095): the curator passes the URL rule
 * and the handler gate of every catalogue upkeep surface, a member passes neither, and the admin
 * surfaces outside catalogue upkeep stay closed to the curator.
 */
@SpringBootTest
@Transactional
class CatalogueCuratorAccessTest {

  private static final String ABSENT = UUID.randomUUID().toString();

  @Autowired private WebApplicationContext context;

  private MockMvc mockMvc;

  @BeforeEach
  void setUp() {
    mockMvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
  }

  static Stream<String> curatorReads() {
    return Stream.of(
        "/api/v1/catalog/admin/import/p4k/runs",
        "/api/v1/catalog/admin/import/p4k/review-cases",
        "/api/v1/catalog/admin/import/p4k/review-workspace",
        "/api/v1/catalog/admin/import/p4k/resource-groups",
        "/api/v1/catalog/admin/import/p4k/materials",
        "/api/v1/catalog/admin/shops",
        "/api/v1/catalog/admin/factions",
        "/api/v1/catalog/admin/starmap/objects",
        "/api/v1/catalog/admin/starmap/storage-proposals",
        "/api/v1/catalog/admin/starmap/waiting-places",
        "/api/v1/catalog/admin/game-items");
  }

  static Stream<String> curatorDeletes() {
    return Stream.of("/api/v1/locations/" + ABSENT);
  }

  static Stream<String> adminOnlyReads() {
    return Stream.of(
        "/api/v1/catalog/admin/import/p4k/jobs",
        "/api/v1/catalog/admin/import/p4k/due",
        "/api/v1/catalog/admin/loaner-matrix",
        "/api/v1/catalog/admin/quality-tiers",
        "/api/v1/catalog/admin/sync-reports",
        "/api/v1/catalog/admin/manufacturer-wiki-duplicates",
        "/api/v1/cities");
  }

  static Stream<String> adminOnlyDeletes() {
    return Stream.of(
        "/api/v1/materials/" + ABSENT,
        "/api/v1/star-systems/" + ABSENT,
        "/api/v1/refining-methods/" + ABSENT,
        "/api/v1/job-types/" + ABSENT);
  }

  @ParameterizedTest
  @MethodSource("curatorReads")
  void aCuratorReadsTheCatalogueUpkeepSurfaces(String path) throws Exception {
    assertThat(statusOf(get(path), curator())).isEqualTo(HttpStatus.OK.value());
    assertThat(statusOf(get(path), member())).isEqualTo(HttpStatus.FORBIDDEN.value());
  }

  @ParameterizedTest
  @MethodSource("curatorDeletes")
  void aCuratorPassesTheMasterDataWriteGates(String path) throws Exception {
    assertThat(statusOf(delete(path), curator())).isNotEqualTo(HttpStatus.FORBIDDEN.value());
    assertThat(statusOf(delete(path), member())).isEqualTo(HttpStatus.FORBIDDEN.value());
  }

  @ParameterizedTest
  @MethodSource("adminOnlyReads")
  void theAdminOnlyReadsStayClosedToACurator(String path) throws Exception {
    assertThat(statusOf(get(path), curator())).isEqualTo(HttpStatus.FORBIDDEN.value());
  }

  @ParameterizedTest
  @MethodSource("adminOnlyDeletes")
  void theAdminOnlyWritesStayClosedToACurator(String path) throws Exception {
    assertThat(statusOf(delete(path), curator())).isEqualTo(HttpStatus.FORBIDDEN.value());
  }

  private int statusOf(
      @NotNull MockHttpServletRequestBuilder request, @NotNull RequestPostProcessor caller)
      throws Exception {
    return mockMvc.perform(request.with(caller)).andReturn().getResponse().getStatus();
  }

  /**
   * A catalogue curator: the role and {@code CATALOGUE_CORRECT}.
   *
   * @return the caller
   */
  private static @NotNull RequestPostProcessor curator() {
    return jwt()
        .jwt(token -> token.subject(UUID.randomUUID().toString()))
        .authorities(
            new SimpleGrantedAuthority(Roles.authority(Roles.CATALOGUE_CURATOR)),
            new SimpleGrantedAuthority(Permissions.CATALOGUE_CORRECT));
  }

  /**
   * A KRT member without catalogue rights.
   *
   * @return the caller
   */
  private static @NotNull RequestPostProcessor member() {
    return jwt()
        .jwt(token -> token.subject(UUID.randomUUID().toString()))
        .authorities(new SimpleGrantedAuthority(Roles.authority(Roles.KRT_MEMBER)));
  }
}
