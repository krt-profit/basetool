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

package de.greluc.krt.profit.basetool.backend.blueprint;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import de.greluc.krt.profit.basetool.backend.blueprint.api.ParsedEntry;
import de.greluc.krt.profit.basetool.backend.blueprint.internal.BlueprintAliasDecision;
import de.greluc.krt.profit.basetool.backend.blueprint.internal.BlueprintAliasDecisionRequest;
import de.greluc.krt.profit.basetool.backend.blueprint.internal.BlueprintAliasReviewRow;
import de.greluc.krt.profit.basetool.backend.blueprint.internal.BlueprintAliasReviews;
import de.greluc.krt.profit.basetool.backend.blueprint.internal.BlueprintImportApplyRequest;
import de.greluc.krt.profit.basetool.backend.blueprint.internal.BlueprintImportResolutionDto;
import de.greluc.krt.profit.basetool.backend.blueprint.internal.BlueprintImportService;
import de.greluc.krt.profit.basetool.backend.blueprint.internal.BlueprintUploadPreviewService;
import de.greluc.krt.profit.basetool.backend.catalogue.api.Blueprint;
import de.greluc.krt.profit.basetool.backend.catalogue.api.BlueprintNameNormalizer;
import de.greluc.krt.profit.basetool.backend.catalogue.api.BlueprintRepository;
import de.greluc.krt.profit.basetool.backend.identity.api.User;
import de.greluc.krt.profit.basetool.backend.identity.api.UserRepository;
import jakarta.persistence.EntityManager;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.context.WebApplicationContext;
import tools.jackson.databind.ObjectMapper;

/**
 * Pins the blueprint module's externally visible contract: adding, updating and removing a personal
 * blueprint record their audit events in the command's transaction (REQ-AUDIT-001), another member
 * reaches none of them, and a plain member is refused on the org-unit blueprint overview.
 */
@SpringBootTest
@Transactional
class BlueprintModuleContractTest {

  private static final String OWN = "/api/v1/personal-blueprints";

  private static final String REVIEWS = "/api/v1/blueprint-alias-reviews";

  private static final String MEMBER = "ROLE_KRT_MEMBER";

  @Autowired private WebApplicationContext context;
  @Autowired private UserRepository userRepository;
  @Autowired private BlueprintRepository blueprintRepository;
  @Autowired private BlueprintNameNormalizer normalizer;
  @Autowired private ObjectMapper objectMapper;
  @Autowired private JdbcTemplate jdbc;
  @Autowired private BlueprintImportService imports;
  @Autowired private BlueprintUploadPreviewService uploadPreview;
  @Autowired private BlueprintAliasReviews reviews;
  @Autowired private EntityManager entityManager;

  private MockMvc mockMvc;

  private User owner;

  private User other;

  private String productKey;

  @BeforeEach
  void setUp() {
    mockMvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
    owner = user("bp-owner");
    other = user("bp-other");
    productKey = product("Rifle");
  }

  private String product(String kind) {
    Blueprint blueprint = new Blueprint();
    blueprint.setScwikiUuid(UUID.randomUUID());
    blueprint.setScwikiKey("bp_" + UUID.randomUUID());
    blueprint.setOutputName(
        "Contract " + kind + " " + UUID.randomUUID().toString().substring(0, 8));
    blueprint.setIsAvailableByDefault(false);
    return normalizer.normalize(blueprintRepository.saveAndFlush(blueprint).getOutputName());
  }

  @Test
  void thePersonalBlueprintCommandsRecordTheirAuditEvents() throws Exception {
    UUID id = add();
    assertThat(events(id)).contains("BLUEPRINT_ADDED");

    mockMvc.perform(update(id, "Kiste 3").with(as(owner))).andExpect(status().is2xxSuccessful());
    assertThat(events(id)).contains("BLUEPRINT_UPDATED");

    mockMvc.perform(delete(OWN + "/" + id).with(as(owner))).andExpect(status().is2xxSuccessful());
    assertThat(events(id)).contains("BLUEPRINT_REMOVED");
  }

  @Test
  void anotherMemberReachesNoneOfTheOwnersBlueprints() throws Exception {
    UUID id = add();

    for (MockHttpServletRequestBuilder request :
        List.of(
            update(id, "fremd"),
            delete(OWN + "/" + id),
            get(OWN + "/" + id + "/recipe"),
            get(OWN + "/" + id + "/correction-markers"),
            recipeQuality(id))) {
      mockMvc.perform(request.with(as(other))).andExpect(status().isNotFound());
    }
    assertThat(events(id)).containsExactly("BLUEPRINT_ADDED");
  }

  @Test
  void onlyTheOwnerCanReadTheSelectedRowsCorrections() throws Exception {
    UUID id = add();
    String route = OWN + "/{id}/correction-markers";
    mockMvc.perform(get(route, id)).andExpect(status().isUnauthorized());
    mockMvc.perform(get(route, UUID.randomUUID()).with(as(owner))).andExpect(status().isNotFound());
    mockMvc
        .perform(get(route, id).with(as(owner)))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.byRecord").isEmpty());
    assertThat(events(id)).containsExactly("BLUEPRINT_ADDED");
  }

  @Test
  void theOwnerComputesTheRecipeValuesAtQualitiesWithoutAnAuditEvent() throws Exception {
    UUID id = add();

    mockMvc
        .perform(recipeQuality(id).with(as(owner)))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.formulaVersion").value(1))
        .andExpect(jsonPath("$.rejection").doesNotExist());
    assertThat(events(id)).containsExactly("BLUEPRINT_ADDED");
  }

  @Test
  void aPlainMemberIsRefusedOnTheOrgUnitOverview() throws Exception {
    for (String path : List.of(OWN + "/overview", OWN + "/overview/owners?productKey=x")) {
      mockMvc.perform(get(path).with(as(other))).andExpect(status().isForbidden());
    }
  }

  @Test
  void proposalsStayPersonalUntilAnAdministratorPublishesThem() throws Exception {
    String name = "Uncatalogued " + UUID.randomUUID();
    User third = user("bp-third");
    apply(owner, name, productKey);
    assertThat(resolvedFor(owner, name)).isEqualTo(productKey);
    assertThat(resolvedFor(other, name)).isNull();
    assertThat(imports.resolveNames(List.of(name)).getFirst().product()).isNull();
    apply(other, name.toUpperCase(Locale.ROOT), productKey);
    apply(other, name, productKey);

    BlueprintAliasReviewRow proposal = proposal(owner, name);
    assertThat(proposal.proposerHandle()).isEqualTo(owner.getUsername());
    assertThat(proposal.memberCount()).isEqualTo(2);
    mockMvc.perform(get(REVIEWS).with(as(other))).andExpect(status().isForbidden());
    mockMvc
        .perform(decision(proposal, "APPROVE", null).with(as(other)))
        .andExpect(status().isForbidden());
    assertThat(resolvedFor(third, name)).isNull();

    mockMvc
        .perform(decision(proposal, "APPROVE", null).with(asAdmin()))
        .andExpect(status().isNoContent());
    entityManager.flush();
    entityManager.clear();
    assertThat(resolvedFor(third, name)).isEqualTo(productKey);
    assertThat(imports.resolveNames(List.of(name)).getFirst().product().productKey())
        .isEqualTo(productKey);
    assertThat(events(proposal.id())).containsExactly("BLUEPRINT_ALIAS_APPROVED");
    assertThat(
            jdbc.queryForObject(
                "SELECT count(*) FROM blueprint_external_alias WHERE lower(external_name) ="
                    + " lower(?) AND review_status = 'PENDING'",
                Integer.class,
                name))
        .isZero();
  }

  @Test
  void delegatedChoicesIdentifyTheActualSubmitterAndFollowOnlyTheOwnersImports() throws Exception {
    String name = "Uncatalogued " + UUID.randomUUID();
    apply(other, name, productKey);
    String newKey = product("Replacement");
    var replacement = new BlueprintImportResolutionDto(name, newKey, null, null);
    mockMvc
        .perform(
            post(OWN + "/admin/" + other.getId() + "/import/apply")
                .contentType(MediaType.APPLICATION_JSON)
                .content(
                    objectMapper.writeValueAsString(
                        new BlueprintImportApplyRequest(List.of(replacement))))
                .with(asAdmin()))
        .andExpect(status().isOk());
    entityManager.flush();
    entityManager.clear();
    BlueprintAliasReviewRow row = proposal(owner, name);
    assertThat(row.proposerHandle()).isEqualTo(owner.getUsername());
    assertThat(row.memberCount()).isOne();
    assertThat(resolvedFor(other, name)).isEqualTo(newKey);
    assertThat(resolvedFor(owner, name)).isNull();
  }

  @Test
  void decliningAPublicMappingKeepsTheMemberChoice() throws Exception {
    String name = "Uncatalogued " + UUID.randomUUID();
    apply(owner, name, productKey);
    BlueprintAliasReviewRow proposal = proposal(owner, name);
    mockMvc
        .perform(decision(proposal, "REJECT", null).with(asAdmin()))
        .andExpect(status().isNoContent());
    entityManager.flush();
    entityManager.clear();
    assertThat(resolvedFor(owner, name)).isEqualTo(productKey);
    assertThat(resolvedFor(other, name)).isNull();
    assertThat(events(proposal.id())).containsExactly("BLUEPRINT_ALIAS_REJECTED");
    assertThat(
            imports
                .applyImport(
                    owner.getId(),
                    List.of(new BlueprintImportResolutionDto(name, productKey, null, null)))
                .aliasesLearned())
        .isZero();
  }

  @Test
  void retargetingGlobalNamesChecksVersionsAndPreservesCompetingMemberChoices() throws Exception {
    String name = "Uncatalogued " + UUID.randomUUID();
    String secondKey = product("Second");
    User third = user("bp-third");
    apply(owner, name, productKey);
    apply(other, name, secondKey);
    BlueprintAliasReviewRow initial = proposal(owner, name);
    BlueprintAliasReviewRow competing = proposal(other, name);

    mockMvc
        .perform(decision(initial, "RETARGET", secondKey).with(asAdmin()))
        .andExpect(status().isNoContent());
    entityManager.flush();
    entityManager.clear();
    assertThat(resolvedFor(owner, name)).isEqualTo(productKey);
    assertThat(resolvedFor(third, name)).isEqualTo(secondKey);
    MockMultipartFile envelope =
        new MockMultipartFile(
            "file",
            "blueprints.json",
            "application/json",
            ("""
            {"format":"basetool.blueprints","formatVersion":"1.0","items":[{"ref":{"name":"%s"}}]}
            """)
                .formatted(name)
                .getBytes(StandardCharsets.UTF_8));
    assertThat(uploadPreview.preview(owner.getId(), envelope).entries().getFirst().productKey())
        .isEqualTo(productKey);
    assertThat(uploadPreview.preview(third.getId(), envelope).entries().getFirst().productKey())
        .isEqualTo(secondKey);
    assertThat(events(initial.id())).containsExactly("BLUEPRINT_ALIAS_RETARGETED");
    mockMvc
        .perform(decision(competing, "APPROVE", null).with(asAdmin()))
        .andExpect(status().isConflict());
  }

  @Test
  void verifiedCatalogueNamesWinEvenWhenTheApplyPayloadDisagrees() {
    String wrongTarget = product("Second");
    apply(owner, productKey, wrongTarget);
    assertThat(resolvedFor(owner, productKey)).isEqualTo(productKey);
    assertThat(resolvedFor(other, productKey)).isEqualTo(productKey);
    assertThat(
            jdbc.queryForObject(
                "SELECT count(*) FROM blueprint_external_alias WHERE lower(external_name) ="
                    + " lower(?)",
                Integer.class,
                productKey))
        .isZero();
  }

  private BlueprintAliasReviewRow proposal(User member, String name) {
    return reviews.pending(PageRequest.of(0, 1000)).stream()
        .filter(row ->
            member.getId().equals(row.proposerId()) && row.externalName().equalsIgnoreCase(name))
        .findFirst()
        .orElseThrow();
  }

  private String resolvedFor(User member, String name) {
    return imports
        .previewEntries(member.getId(), List.of(new ParsedEntry(name, null, null)))
        .entries()
        .getFirst()
        .productKey();
  }

  private void apply(User member, String name, String key) {
    imports.applyImport(
        member.getId(), List.of(new BlueprintImportResolutionDto(name, key, null, null)));
    entityManager.flush();
  }

  private MockHttpServletRequestBuilder decision(
      BlueprintAliasReviewRow proposal, String action, String target) {
    return post(REVIEWS + "/" + proposal.id() + "/decision")
        .contentType(MediaType.APPLICATION_JSON)
        .content(
            objectMapper.writeValueAsString(
                new BlueprintAliasDecisionRequest(
                    proposal.version(), BlueprintAliasDecision.valueOf(action), target)));
  }

  private RequestPostProcessor asAdmin() {
    return jwt()
        .jwt(builder -> builder.subject(owner.getId().toString()))
        .authorities(new SimpleGrantedAuthority("ROLE_ADMIN"));
  }

  private UUID add() throws Exception {
    String response =
        mockMvc
            .perform(
                post(OWN)
                    .with(as(owner))
                    .contentType(MediaType.APPLICATION_JSON)
                    .content("{\"productKey\":\"%s\"}".formatted(productKey)))
            .andExpect(status().is2xxSuccessful())
            .andReturn()
            .getResponse()
            .getContentAsString();
    entityManager.flush();
    return UUID.fromString(objectMapper.readTree(response).get("id").asString());
  }

  private MockHttpServletRequestBuilder update(UUID id, String note) {
    entityManager.flush();
    long version =
        jdbc.queryForObject("SELECT version FROM personal_blueprint WHERE id = ?", Long.class, id);
    return put(OWN + "/" + id)
        .contentType(MediaType.APPLICATION_JSON)
        .content("{\"note\":\"%s\",\"version\":%d}".formatted(note, version));
  }

  private MockHttpServletRequestBuilder recipeQuality(UUID id) {
    return post(OWN + "/" + id + "/recipe/quality")
        .contentType(MediaType.APPLICATION_JSON)
        .content("{\"chosenGroups\":[],\"qualities\":[]}");
  }

  private List<String> events(UUID id) {
    entityManager.flush();
    return jdbc.queryForList(
        "SELECT event_type FROM audit_event WHERE subject_id = ? ORDER BY occurred_at",
        String.class,
        id);
  }

  private User user(String username) {
    User user = new User();
    user.setId(UUID.randomUUID());
    user.setUsername(username + "-" + UUID.randomUUID().toString().substring(0, 6));
    return userRepository.save(user);
  }

  private static RequestPostProcessor as(User user) {
    return jwt()
        .jwt(builder -> builder.subject(user.getId().toString()))
        .authorities(new SimpleGrantedAuthority(MEMBER));
  }
}
