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

package de.greluc.krt.profit.basetool.backend.mission.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.not;
import static org.hamcrest.Matchers.startsWith;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ConceptOverride;
import de.greluc.krt.profit.basetool.backend.catalogue.api.FrequencyType;
import de.greluc.krt.profit.basetool.backend.catalogue.api.FrequencyTypeRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipType;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipTypeRepository;
import de.greluc.krt.profit.basetool.backend.identity.api.ApprovalStatus;
import de.greluc.krt.profit.basetool.backend.identity.api.RoleRepository;
import de.greluc.krt.profit.basetool.backend.identity.api.User;
import de.greluc.krt.profit.basetool.backend.identity.api.UserRepository;
import de.greluc.krt.profit.basetool.backend.kernel.Roles;
import de.greluc.krt.profit.basetool.backend.orgunit.api.Bereich;
import de.greluc.krt.profit.basetool.backend.orgunit.api.MembershipRole;
import de.greluc.krt.profit.basetool.backend.orgunit.api.OrgUnitMembership;
import de.greluc.krt.profit.basetool.backend.orgunit.api.OrgUnitMembershipId;
import de.greluc.krt.profit.basetool.backend.orgunit.api.OrgUnitMembershipRepository;
import de.greluc.krt.profit.basetool.backend.orgunit.api.OrgUnitRepository;
import de.greluc.krt.profit.basetool.backend.platform.api.OrgUnitContextualAuthority;
import de.greluc.krt.profit.basetool.backend.platform.internal.ApiCacheControlFilter;
import java.time.Instant;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.JwtRequestPostProcessor;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.context.WebApplicationContext;

/** Exercises the mission template lifecycle through the HTTP API and Postgres. */
@SpringBootTest
@Transactional
class MissionTemplateHttpTest {

  private static final String PATH = "/api/v1/mission-templates";
  private static final String CHOICES = "/api/v1/missions/template-choices";

  @Autowired private WebApplicationContext context;
  @Autowired private OrgUnitRepository orgUnits;
  @Autowired private UserRepository users;
  @Autowired private RoleRepository roles;
  @Autowired private PlatformTransactionManager transactionManager;
  @Autowired private OrgUnitMembershipRepository memberships;
  @Autowired private FrequencyTypeRepository frequencyTypes;
  @Autowired private ShipTypeRepository shipTypes;

  private MockMvc mvc;

  @BeforeEach
  void setUp() {
    mvc =
        MockMvcBuilders.webAppContextSetup(context)
            .addFilters(context.getBean(ApiCacheControlFilter.class))
            .apply(springSecurity())
            .build();
  }

  @Test
  void createsAndListsBlankTemplateInItsOwningUnit() throws Exception {
    UUID owner = createOwner();
    mvc.perform(
            post(PATH)
                .with(admin())
                .contentType(MediaType.APPLICATION_JSON)
                .content(blank(owner, "Recovery")))
        .andExpect(status().isCreated())
        .andExpect(jsonPath("$.owningOrgUnitId").value(owner.toString()))
        .andExpect(jsonPath("$.name").value("Recovery"))
        .andExpect(jsonPath("$.version").isNumber())
        .andExpect(jsonPath("$.objectives").isEmpty())
        .andExpect(jsonPath("$.steps").isEmpty())
        .andExpect(jsonPath("$.units").isEmpty())
        .andExpect(jsonPath("$.frequencies").isEmpty())
        .andExpect(jsonPath("$.description").doesNotExist())
        .andExpect(jsonPath("$.meetingPoint").doesNotExist())
        .andExpect(jsonPath("$.isInternal").doesNotExist())
        .andExpect(jsonPath("$.meetingTime").doesNotExist())
        .andExpect(jsonPath("$.plannedStartTime").doesNotExist())
        .andExpect(jsonPath("$.plannedEndTime").doesNotExist());

    mvc.perform(get(PATH).with(admin()).param("owningOrgUnitId", owner.toString()))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.content[0].name").value("Recovery"));
  }

  @Test
  void partialTemplateKeepsOnlyItsPartsAndAnIdenticalResubmitKeepsItsRevision() throws Exception {
    UUID owner = createOwner();
    UUID channel = createFrequencyType();
    String parts =
        """
        "description":"  Bring **fuel**  ","meetingPoint":" Port Olisar ","isInternal":false,
        "meetingTime":"19:30","plannedStartTime":"20:00:45",
        "frequencies":[{"frequencyTypeId":"%s","value":123.4},{"name":" Ground team ","value":7}],
        "objectives":[],"steps":[],"units":[]
        """
            .formatted(channel);
    MvcResult saved =
        mvc.perform(
                post(PATH)
                    .with(admin())
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(
                        """
                        {"owningOrgUnitId":"%s","name":"Patrol",%s}
                        """
                            .formatted(owner, parts)))
            .andExpect(status().isCreated())
            .andReturn();
    String id = JsonPath.read(saved.getResponse().getContentAsString(), "$.id");
    Number version = JsonPath.read(saved.getResponse().getContentAsString(), "$.version");

    mvc.perform(get("/api/v1/missions/template-preview/{id}", id).with(planner(owner)))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.description").value("Bring **fuel**"))
        .andExpect(jsonPath("$.meetingPoint").value("Port Olisar"))
        .andExpect(jsonPath("$.isInternal").value(false))
        .andExpect(jsonPath("$.meetingTime").value(startsWith("19:30")))
        .andExpect(jsonPath("$.plannedStartTime").value(startsWith("20:00")))
        .andExpect(jsonPath("$.plannedStartTime").value(not(containsString("45"))))
        .andExpect(jsonPath("$.plannedEndTime").doesNotExist())
        .andExpect(jsonPath("$.frequencies[0].frequencyTypeId").value(channel.toString()))
        .andExpect(jsonPath("$.frequencies[0].name").doesNotExist())
        .andExpect(jsonPath("$.frequencies[0].value").value(123.4))
        .andExpect(jsonPath("$.frequencies[1].name").value("Ground team"))
        .andExpect(jsonPath("$.frequencies[1].value").value(7.0));

    mvc.perform(
            put(PATH + "/{id}", id)
                .with(admin())
                .contentType(MediaType.APPLICATION_JSON)
                .content(
                    """
                    {"version":%s,"name":"Patrol",%s}
                    """
                        .formatted(version, parts)))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.version").value(version.longValue()));
    expectAuditCount(id, "MISSION_TEMPLATE_UPDATED", 0);

    mvc.perform(
            put(PATH + "/{id}", id)
                .with(admin())
                .contentType(MediaType.APPLICATION_JSON)
                .content(
                    """
                    {"version":%s,"name":"Patrol",%s,"plannedEndTime":"23:15"}
                    """
                        .formatted(version, parts)))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.version").value(version.longValue() + 1))
        .andExpect(jsonPath("$.plannedEndTime").value(startsWith("23:15")));
    expectAuditCount(id, "MISSION_TEMPLATE_UPDATED", 1);
  }

  @Test
  void templateFrequenciesNeedOneIdentityAUniqueKnownTypeAndATwoDecimalValue() throws Exception {
    UUID owner = createOwner();
    UUID channel = createFrequencyType();
    List<String> invalid =
        List.of(
            "[{\"value\":100}]",
            "[{\"frequencyTypeId\":\"%s\",\"name\":\"Both\",\"value\":100}]".formatted(channel),
            "[{\"frequencyTypeId\":\"%1$s\",\"value\":100},{\"frequencyTypeId\":\"%1$s\",\"value\":101}]"
                .formatted(channel),
            "[{\"name\":\"Wide\",\"value\":1000}]",
            "[{\"name\":\"Precise\",\"value\":100.123}]");
    for (String rows : invalid) {
      mvc.perform(
              post(PATH)
                  .with(admin())
                  .contentType(MediaType.APPLICATION_JSON)
                  .content(withFrequencies(owner, rows)))
          .andExpect(status().isBadRequest());
    }
    mvc.perform(
            post(PATH)
                .with(admin())
                .contentType(MediaType.APPLICATION_JSON)
                .content(
                    withFrequencies(
                        owner,
                        "[{\"frequencyTypeId\":\"%s\",\"value\":100}]"
                            .formatted(UUID.randomUUID()))))
        .andExpect(status().isNotFound());
    mvc.perform(get(PATH).with(admin()).param("owningOrgUnitId", owner.toString()))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.content").isEmpty());
  }

  @Test
  void missionCreateStoresSubmittedFrequenciesAndRejectsARepeatedTypeBeforeWriting()
      throws Exception {
    UUID owner = createOwner();
    UUID channel = createFrequencyType();
    JwtRequestPostProcessor planner = planner(owner);
    String draft =
        """
        {"name":"%s","status":"PLANNED",
         "plannedFrequencies":[{"frequencyTypeId":"%s","value":123.4},%s{"name":" Ground team ","value":7}]}
        """;
    String rejected = "Repeated channel mission";

    mvc.perform(
            post("/api/v1/missions")
                .with(planner)
                .contentType(MediaType.APPLICATION_JSON)
                .content(
                    draft.formatted(
                        rejected,
                        channel,
                        "{\"frequencyTypeId\":\"%s\",\"value\":125},".formatted(channel))))
        .andExpect(status().isBadRequest());
    mvc.perform(get("/api/v1/missions").with(planner).param("q", rejected))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.content").isEmpty());

    MvcResult created =
        mvc.perform(
                post("/api/v1/missions")
                    .with(planner)
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(draft.formatted("Channel mission", channel, "")))
            .andExpect(status().isOk())
            .andReturn();
    String missionId = JsonPath.read(created.getResponse().getContentAsString(), "$.id");
    mvc.perform(get("/api/v1/missions/{id}", missionId).with(planner))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.frequencies", hasSize(2)))
        .andExpect(
            jsonPath("$.frequencies[?(@.frequencyType.id == '%s')].value", channel)
                .value(contains(123.4)))
        .andExpect(
            jsonPath("$.frequencies[?(@.name == 'Ground team')].value").value(contains(7.0)));
    expectAuditCount(missionId, "MISSION_FREQUENCY_CHANGED", 2);
  }

  @Test
  void managementAndApplicationListPagesUseTheEffectiveOwnerAndStableOrder() throws Exception {
    UUID owner = createOwner();
    UUID foreign = createOwner();
    create(owner, "Recovery");
    create(owner, "Patrol");
    create(foreign, "Extraction");
    JwtRequestPostProcessor planner = planner(owner);

    mvc.perform(
            get(PATH)
                .with(admin())
                .param("owningOrgUnitId", owner.toString())
                .param("page", "0")
                .param("size", "1"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.content[*].name").value(contains("Patrol")))
        .andExpect(jsonPath("$.totalElements").value(2))
        .andExpect(jsonPath("$.totalPages").value(2));
    mvc.perform(
            get(PATH)
                .with(admin())
                .param("owningOrgUnitId", owner.toString())
                .param("page", "1")
                .param("size", "1"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.content[*].name").value(contains("Recovery")))
        .andExpect(jsonPath("$.page").value(1));
    mvc.perform(get(CHOICES).with(planner).param("page", "1").param("size", "1"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.content[*].name").value(contains("Recovery")))
        .andExpect(jsonPath("$.totalElements").value(2))
        .andExpect(jsonPath("$.totalPages").value(2));
    mvc.perform(get(CHOICES).with(planner).param("page", "-1").param("size", "1001"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.content[*].name").value(contains("Patrol", "Recovery")))
        .andExpect(jsonPath("$.page").value(0))
        .andExpect(jsonPath("$.size").value(1000));
  }

  @Test
  @Transactional(propagation = Propagation.NOT_SUPPORTED)
  void choicesForAMemberOfSeveralUnitsWithoutAPickAreAnEmptyPage() throws Exception {
    UUID first = createOwner();
    UUID second = createOwner();
    User planner = createPlanner(first, second);
    try {
      mvc.perform(
              get(CHOICES).with(member().jwt(token -> token.subject(planner.getId().toString()))))
          .andExpect(status().isOk())
          .andExpect(jsonPath("$.content").isEmpty())
          .andExpect(jsonPath("$.totalElements").value(0));
    } finally {
      memberships.deleteById(new OrgUnitMembershipId(planner.getId(), first));
      memberships.deleteById(new OrgUnitMembershipId(planner.getId(), second));
      users.deleteById(planner.getId());
      orgUnits.deleteById(first);
      orgUnits.deleteById(second);
    }
  }

  @Test
  void replacingPlanningRowsAdvancesRevisionAndRejectsStaleDeletion() throws Exception {
    UUID owner = createOwner();
    MvcResult saved = create(owner, "Recovery");
    String id = JsonPath.read(saved.getResponse().getContentAsString(), "$.id");
    Number version = JsonPath.read(saved.getResponse().getContentAsString(), "$.version");
    String update =
        """
        {
          "version":%s,"name":"Recovery",
          "objectives":[{"title":"Survey wreck","kind":"SECONDARY"},{"title":"Recover cargo","kind":"PRIMARY"}],
          "steps":[{"title":"Launch","meta":"At 18:00"},{"title":"Extract"}],
          "units":[{"name":"Scout","note":"Check landing zone","highValueUnit":true,"frequency":127.456}]
        }
        """
            .formatted(version);
    MvcResult edited =
        mvc.perform(
                put(PATH + "/{id}", id)
                    .with(admin())
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(update))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.version").value(version.longValue() + 1))
            .andReturn();
    Number latestVersion = JsonPath.read(edited.getResponse().getContentAsString(), "$.version");

    mvc.perform(get(PATH + "/{id}", id).with(admin()))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.objectives[0].title").value("Survey wreck"))
        .andExpect(jsonPath("$.objectives[1].kind").value("PRIMARY"))
        .andExpect(jsonPath("$.steps[0].meta").value("At 18:00"))
        .andExpect(jsonPath("$.steps[1].title").value("Extract"))
        .andExpect(jsonPath("$.units[0].name").value("Scout"))
        .andExpect(jsonPath("$.units[0].note").value("Check landing zone"))
        .andExpect(jsonPath("$.units[0].highValueUnit").value(true))
        .andExpect(jsonPath("$.units[0].frequency").value(127.46));

    mvc.perform(delete(PATH + "/{id}", id).with(admin()).param("version", version.toString()))
        .andExpect(status().isConflict())
        .andExpect(jsonPath("$.code").value("OPTIMISTIC_LOCK"));
    expectAuditCount(id, "MISSION_TEMPLATE_UPDATED", 1);
    expectAuditCount(id, "MISSION_TEMPLATE_DELETED", 0);
    mvc.perform(delete(PATH + "/{id}", id).with(admin()).param("version", latestVersion.toString()))
        .andExpect(status().isNoContent());
    expectAuditCount(id, "MISSION_TEMPLATE_DELETED", 1);
    mvc.perform(get(PATH).with(admin()).param("owningOrgUnitId", owner.toString()))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.content").isEmpty());
  }

  @Test
  void aUnitTypeTheGameFilesDoNotListIsRefusedUnlessTheTemplateAlreadyHoldsIt() throws Exception {
    UUID owner = createOwner();
    ShipType concept = saveShipType("Template concept ship", null);
    ShipType listed = saveShipType("Template listed ship", UUID.randomUUID());
    String withUnit =
        """
        {"owningOrgUnitId":"%s","name":"Fleet","objectives":[],"steps":[],
         "units":[{"name":"Hauler","shipTypeId":"%s"}]}
        """;

    mvc.perform(
            post(PATH)
                .with(admin())
                .contentType(MediaType.APPLICATION_JSON)
                .content(withUnit.formatted(owner, concept.getId())))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.code").value("CATALOGUE_SHIP_TYPE_NOT_OFFERED"));

    MvcResult saved =
        mvc.perform(
                post(PATH)
                    .with(admin())
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(withUnit.formatted(owner, listed.getId())))
            .andExpect(status().isCreated())
            .andReturn();
    String id = JsonPath.read(saved.getResponse().getContentAsString(), "$.id");
    Number version = JsonPath.read(saved.getResponse().getContentAsString(), "$.version");
    listed.setP4kUuid(null);
    shipTypes.saveAndFlush(listed);

    mvc.perform(
            put(PATH + "/{id}", id)
                .with(admin())
                .contentType(MediaType.APPLICATION_JSON)
                .content(
                    """
                    {"version":%s,"name":"Fleet","objectives":[],"steps":[],
                     "units":[{"name":"Hauler renamed","shipTypeId":"%s"}]}
                    """
                        .formatted(version, listed.getId())))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.units[0].name").value("Hauler renamed"));
  }

  @Test
  void aUnitTypeTheOverrideMarksAConceptShipIsRefused() throws Exception {
    UUID owner = createOwner();
    ShipType javelin = saveShipType("Template concept Javelin", UUID.randomUUID());
    shipTypes.changeConceptOverrideIfVersionMatches(
        javelin.getId(), ConceptOverride.CONCEPT_SHIP, 0L);

    mvc.perform(
            post(PATH)
                .with(admin())
                .contentType(MediaType.APPLICATION_JSON)
                .content(
                    """
                    {"owningOrgUnitId":"%s","name":"Fleet","objectives":[],"steps":[],
                     "units":[{"name":"Escort","shipTypeId":"%s"}]}
                    """
                        .formatted(owner, javelin.getId())))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.code").value("CATALOGUE_SHIP_TYPE_NOT_OFFERED"));
  }

  @Test
  void aTemplateUnitOfATypeThatBecameAConceptShipStaysNamedWithItsStatusAndSavesAgain()
      throws Exception {
    UUID owner = createOwner();
    ShipType javelin = saveShipType("Template held Javelin", UUID.randomUUID());
    String plan =
        """
        "name":"Fleet","objectives":[],"steps":[],"units":[{"name":"Escort","shipTypeId":"%s"}]
        """
            .formatted(javelin.getId());
    MvcResult saved =
        mvc.perform(
                post(PATH)
                    .with(admin())
                    .contentType(MediaType.APPLICATION_JSON)
                    .content("{\"owningOrgUnitId\":\"%s\",%s}".formatted(owner, plan)))
            .andExpect(status().isCreated())
            .andReturn();
    String id = JsonPath.read(saved.getResponse().getContentAsString(), "$.id");
    Number version = JsonPath.read(saved.getResponse().getContentAsString(), "$.version");
    shipTypes.changeConceptOverrideIfVersionMatches(
        javelin.getId(), ConceptOverride.CONCEPT_SHIP, 0L);

    mvc.perform(get(PATH + "/{id}", id).with(admin()))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.units[0].shipTypeId").value(javelin.getId().toString()))
        .andExpect(jsonPath("$.refusedShipTypes[0].id").value(javelin.getId().toString()))
        .andExpect(jsonPath("$.refusedShipTypes[0].typeStatus").value("CONCEPT_SHIP"));
    mvc.perform(
            put(PATH + "/{id}", id)
                .with(admin())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"version\":%s,%s}".formatted(version, plan)))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.units[0].shipTypeId").value(javelin.getId().toString()));
  }

  @Test
  void aTemplateNamesEachUnitTypeMissionsRefuseWithItsCatalogueStateAndKeepsItOnSave()
      throws Exception {
    UUID owner = createOwner();
    ShipType offered = saveShipType("Template offered ship", UUID.randomUUID());
    ShipType notInGame = saveShipType("Template dropped ship", UUID.randomUUID());
    ShipType retired = saveShipType("Template retired ship", UUID.randomUUID());
    ShipType hidden = saveShipType("Template hidden ship", UUID.randomUUID());
    String plan =
        """
        "name":"Fleet","objectives":[],"steps":[],
        "units":[{"name":"Escort","shipTypeId":"%s"},{"name":"Hauler","shipTypeId":"%s"},
                 {"name":"Tanker","shipTypeId":"%s"},{"name":"Scout","shipTypeId":"%s"}]
        """
            .formatted(offered.getId(), notInGame.getId(), retired.getId(), hidden.getId());
    MvcResult saved =
        mvc.perform(
                post(PATH)
                    .with(admin())
                    .contentType(MediaType.APPLICATION_JSON)
                    .content("{\"owningOrgUnitId\":\"%s\",%s}".formatted(owner, plan)))
            .andExpect(status().isCreated())
            .andExpect(jsonPath("$.refusedShipTypes").isEmpty())
            .andReturn();
    String id = JsonPath.read(saved.getResponse().getContentAsString(), "$.id");
    Number version = JsonPath.read(saved.getResponse().getContentAsString(), "$.version");
    notInGame.setP4kUuid(null);
    retired.setP4kDeletedAt(Instant.now());
    hidden.setHidden(true);
    shipTypes.saveAllAndFlush(List.of(notInGame, retired, hidden));

    String refused = "$.refusedShipTypes[?(@.id == '%s')].%s";
    mvc.perform(get(PATH + "/{id}", id).with(admin()))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.refusedShipTypes", hasSize(3)))
        .andExpect(jsonPath("$.refusedShipTypes[?(@.id == '%s')]", offered.getId()).isEmpty())
        .andExpect(jsonPath(refused, notInGame.getId(), "name").value(notInGame.getName()))
        .andExpect(jsonPath(refused, notInGame.getId(), "notInGame").value(true))
        .andExpect(jsonPath(refused, retired.getId(), "noLongerInGame").value(true))
        .andExpect(jsonPath(refused, hidden.getId(), "hidden").value(true))
        .andExpect(jsonPath("$.units[1].shipTypeId").value(notInGame.getId().toString()));
    mvc.perform(get("/api/v1/missions/template-preview/{id}", id).with(planner(owner)))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.refusedShipTypes", hasSize(3)));

    mvc.perform(
            put(PATH + "/{id}", id)
                .with(admin())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"version\":%s,%s}".formatted(version, plan)))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.units[3].shipTypeId").value(hidden.getId().toString()))
        .andExpect(jsonPath("$.refusedShipTypes", hasSize(3)));
  }

  @Test
  void aMissionFromATemplateTakesAUnitOfARefusedTypeOnlyWithoutTheType() throws Exception {
    UUID owner = createOwner();
    ShipType offered = saveShipType("Template escort ship", UUID.randomUUID());
    ShipType refused = saveShipType("Template withdrawn ship", UUID.randomUUID());
    MvcResult saved =
        mvc.perform(
                post(PATH)
                    .with(admin())
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(
                        """
                        {"owningOrgUnitId":"%s","name":"Convoy","objectives":[],"steps":[],
                         "units":[{"name":"Escort","shipTypeId":"%s"},
                                  {"name":"Hauler","shipTypeId":"%s","note":"Cargo",
                                   "highValueUnit":true,"frequency":131.5}]}
                        """
                            .formatted(owner, offered.getId(), refused.getId())))
            .andExpect(status().isCreated())
            .andReturn();
    String id = JsonPath.read(saved.getResponse().getContentAsString(), "$.id");
    Number version = JsonPath.read(saved.getResponse().getContentAsString(), "$.version");
    refused.setHidden(true);
    shipTypes.saveAndFlush(refused);
    JwtRequestPostProcessor planner = planner(owner);
    mvc.perform(get("/api/v1/missions/template-preview/{id}", id).with(planner))
        .andExpect(status().isOk())
        .andExpect(
            jsonPath("$.refusedShipTypes[*].id").value(contains(refused.getId().toString())));
    String draft =
        """
        {"name":"%s","status":"PLANNED",
         "units":[{"name":"Escort","shipTypeId":"%s"},
                  {"name":"Hauler",%s"note":"Cargo","highValueUnit":true,"frequency":131.5}],
         "templateSelection":{"id":"%s","version":%s}}
        """;
    String mission = "Convoy " + id;

    mvc.perform(
            post("/api/v1/missions")
                .with(planner)
                .contentType(MediaType.APPLICATION_JSON)
                .content(
                    draft.formatted(
                        mission,
                        offered.getId(),
                        "\"shipTypeId\":\"%s\",".formatted(refused.getId()),
                        id,
                        version)))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.code").value("CATALOGUE_SHIP_TYPE_NOT_OFFERED"));

    MvcResult created =
        mvc.perform(
                post("/api/v1/missions")
                    .with(planner)
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(draft.formatted(mission, offered.getId(), "", id, version)))
            .andExpect(status().isOk())
            .andReturn();
    String missionId = JsonPath.read(created.getResponse().getContentAsString(), "$.id");
    mvc.perform(get("/api/v1/missions/{id}", missionId).with(planner))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.assignedUnits", hasSize(2)))
        .andExpect(jsonPath("$.assignedUnits[0].shipType.id").value(offered.getId().toString()))
        .andExpect(jsonPath("$.assignedUnits[1].name").value("Hauler"))
        .andExpect(jsonPath("$.assignedUnits[1].shipType").doesNotExist())
        .andExpect(jsonPath("$.assignedUnits[1].note").value("Cargo"))
        .andExpect(jsonPath("$.assignedUnits[1].highValueUnit").value(true))
        .andExpect(jsonPath("$.assignedUnits[1].frequency").value(131.5));
  }

  /**
   * Saves a ship type for a template unit.
   *
   * @param name its name
   * @param p4kUuid its P4K GUID, or {@code null} for one the game files do not list
   * @return the ship type
   */
  private ShipType saveShipType(String name, UUID p4kUuid) {
    ShipType shipType = new ShipType();
    shipType.setName(name + " " + UUID.randomUUID());
    shipType.setP4kUuid(p4kUuid);
    return shipTypes.saveAndFlush(shipType);
  }

  @Test
  void missionPreviewUsesTheEffectiveOwnerWithoutGrantingTemplateManagement() throws Exception {
    UUID owner = createOwner();
    UUID foreign = createOwner();
    MvcResult saved = create(owner, "Recovery");
    String id = JsonPath.read(saved.getResponse().getContentAsString(), "$.id");
    Number version = JsonPath.read(saved.getResponse().getContentAsString(), "$.version");
    String preview = "/api/v1/missions/template-preview/{id}";

    JwtRequestPostProcessor planner = planner(owner);

    mvc.perform(get(CHOICES).with(planner).header("If-None-Match", "*"))
        .andExpect(status().isOk())
        .andExpect(header().string("Cache-Control", "private, no-store"))
        .andExpect(header().doesNotExist("ETag"))
        .andExpect(jsonPath("$.content[*].id").value(contains(id)));
    mvc.perform(get(preview, id).with(planner).header("If-None-Match", "*"))
        .andExpect(status().isOk())
        .andExpect(header().string("Cache-Control", "private, no-store"))
        .andExpect(header().doesNotExist("ETag"))
        .andExpect(jsonPath("$.version").value(version.intValue()))
        .andExpect(jsonPath("$.units").isEmpty());
    mvc.perform(get(preview, id).with(planner(foreign))).andExpect(status().isNotFound());
    mvc.perform(get(PATH + "/{id}", id).with(planner)).andExpect(status().isNotFound());
    JwtRequestPostProcessor ownerless = planner(null);
    mvc.perform(get(CHOICES).with(ownerless))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.content").isEmpty())
        .andExpect(jsonPath("$.totalElements").value(0));
    mvc.perform(get(preview, id).with(ownerless)).andExpect(status().isNotFound());
  }

  @Test
  void staleSelectionLeavesNoMissionOrAuditAndEditedRowsSurviveDetachment() throws Exception {
    UUID owner = createOwner();
    MvcResult saved = create(owner, "Recovery");
    String id = JsonPath.read(saved.getResponse().getContentAsString(), "$.id");
    Number version = JsonPath.read(saved.getResponse().getContentAsString(), "$.version");
    JwtRequestPostProcessor planner = planner(owner);
    String mission = "Edited rescue plan";
    String draft =
        """
        {"name":"%s","status":"PLANNED","isInternal":true,
         "objectives":[{"title":"Secure site","kind":"SECONDARY"},{"title":"Recover pilot","kind":"PRIMARY"}],
         "steps":[{"title":"Brief","meta":"Hangar","done":true,"orderIndex":23},{"title":"Launch"}],
         "units":[{"name":"Scout","note":"Check landing zone","highValueUnit":true,"frequency":127.456}]%s}
        """;
    String selection =
        """
        ,"templateSelection":{"id":"%s","version":%s}
        """
            .formatted(id, version);

    MvcResult edited =
        mvc.perform(
                put(PATH + "/{id}", id)
                    .with(admin())
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(
                        """
                        {"version":%s,"name":"Recovery","objectives":[],"steps":[{"title":"Scan"}],"units":[]}
                        """
                            .formatted(version)))
            .andExpect(status().isOk())
            .andReturn();

    expectStaleMission(planner, draft.formatted(mission, selection));
    Number currentVersion = JsonPath.read(edited.getResponse().getContentAsString(), "$.version");
    mvc.perform(
            delete(PATH + "/{id}", id).with(admin()).param("version", currentVersion.toString()))
        .andExpect(status().isNoContent());
    expectStaleMission(planner, draft.formatted(mission, selection));

    mvc.perform(get("/api/v1/missions").with(planner).param("q", mission))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.content").isEmpty());
    mvc.perform(get("/api/v1/audit/MISSION").with(admin()).param("eventType", "MISSION_CREATED"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.content[?(@.subjectLabel == '%s')]", mission).isEmpty());

    MvcResult created =
        mvc.perform(
                post("/api/v1/missions")
                    .with(planner)
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(draft.formatted(mission, "")))
            .andExpect(status().isOk())
            .andReturn();
    String missionId = JsonPath.read(created.getResponse().getContentAsString(), "$.id");
    mvc.perform(get("/api/v1/missions/{id}", missionId).with(planner))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.name").value(mission))
        .andExpect(jsonPath("$.objectives[0].title").value("Secure site"))
        .andExpect(jsonPath("$.objectives[1].kind").value("PRIMARY"))
        .andExpect(jsonPath("$.steps[0].title").value("Brief"))
        .andExpect(jsonPath("$.steps[0].orderIndex").value(0))
        .andExpect(jsonPath("$.steps[0].done").value(false))
        .andExpect(jsonPath("$.steps[1].title").value("Launch"))
        .andExpect(jsonPath("$.assignedUnits[0].id").isNotEmpty())
        .andExpect(jsonPath("$.assignedUnits[0].name").value("Scout"))
        .andExpect(jsonPath("$.assignedUnits[0].note").value("Check landing zone"))
        .andExpect(jsonPath("$.assignedUnits[0].highValueUnit").value(true))
        .andExpect(jsonPath("$.assignedUnits[0].frequency").value(127.46));
    expectAuditCount(missionId, "MISSION_CREATED", 1);
    expectAuditCount(missionId, "MISSION_OBJECTIVE_ADDED", 2);
    expectAuditCount(missionId, "MISSION_STEP_ADDED", 2);
    expectAuditCount(missionId, "MISSION_UNIT_ADDED", 1);
  }

  @Test
  void operationLinkedMissionUsesMissionOwnerAndKeepsItsOwnRowsAfterTemplateDeletion()
      throws Exception {
    UUID missionOwner = createOwner();
    UUID operationOwner = createOwner();
    JwtRequestPostProcessor caller =
        planner(missionOwner).authorities(new SimpleGrantedAuthority(Roles.authority(Roles.ADMIN)));
    MvcResult operation =
        mvc.perform(
                post("/api/v1/operations")
                    .with(caller)
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(
                        """
                        {"name":"Recovery operation","status":"PLANNED","owningOrgUnitId":"%s"}
                        """
                            .formatted(operationOwner)))
            .andExpect(status().isOk())
            .andReturn();
    String operationId = JsonPath.read(operation.getResponse().getContentAsString(), "$.id");

    MvcResult foreign = create(operationOwner, "Operation template");
    MvcResult saved = create(missionOwner, "Mission template");
    String id = JsonPath.read(saved.getResponse().getContentAsString(), "$.id");
    Number version = JsonPath.read(saved.getResponse().getContentAsString(), "$.version");
    String foreignId = JsonPath.read(foreign.getResponse().getContentAsString(), "$.id");
    Number foreignVersion = JsonPath.read(foreign.getResponse().getContentAsString(), "$.version");
    String draft =
        """
        {"name":"Linked mission","status":"PLANNED","operationId":"%s",
         "units":[{"name":"Edited scout"}],"templateSelection":{"id":"%s","version":%s}}
        """;
    expectStaleMission(caller, draft.formatted(operationId, foreignId, foreignVersion));

    MvcResult created =
        mvc.perform(
                post("/api/v1/missions")
                    .with(caller)
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(draft.formatted(operationId, id, version)))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.operation.id").value(operationId))
            .andExpect(jsonPath("$.owningSquadron.id").value(missionOwner.toString()))
            .andReturn();
    String missionId = JsonPath.read(created.getResponse().getContentAsString(), "$.id");
    mvc.perform(delete(PATH + "/{id}", id).with(admin()).param("version", version.toString()))
        .andExpect(status().isNoContent());
    mvc.perform(get("/api/v1/missions/{id}", missionId).with(caller))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.assignedUnits[0].name").value("Edited scout"));
  }

  @Test
  @Transactional(propagation = Propagation.NOT_SUPPORTED)
  void missionSubmitWaitsForTheTemplateEditorAndRejectsItsOldRevision() throws Exception {
    UUID owner = createOwner();
    try {
      MvcResult saved = create(owner, "Concurrent template");
      String id = JsonPath.read(saved.getResponse().getContentAsString(), "$.id");
      Number version = JsonPath.read(saved.getResponse().getContentAsString(), "$.version");
      CountDownLatch templateEdited = new CountDownLatch(1);
      CountDownLatch allowCommit = new CountDownLatch(1);
      CountDownLatch submitting = new CountDownLatch(1);
      try (var executor = Executors.newFixedThreadPool(2)) {
        var editor =
            executor.submit(() ->
                new TransactionTemplate(transactionManager)
                    .executeWithoutResult(_ -> {
                      try {
                        mvc.perform(
                                put(PATH + "/{id}", id)
                                    .with(admin())
                                    .contentType(MediaType.APPLICATION_JSON)
                                    .content(
                                        """
                                        {"version":%s,"name":"Concurrent template","objectives":[],
                                         "steps":[{"title":"Updated step"}],"units":[]}
                                        """
                                            .formatted(version)))
                            .andExpect(status().isOk());
                        templateEdited.countDown();
                        assertThat(allowCommit.await(10, TimeUnit.SECONDS)).isTrue();
                      } catch (InterruptedException interrupted) {
                        Thread.currentThread().interrupt();
                        throw new AssertionError(interrupted);
                      } catch (Exception failure) {
                        throw new AssertionError(failure);
                      }
                    }));
        try {
          assertThat(templateEdited.await(10, TimeUnit.SECONDS)).isTrue();
          var submit =
              executor.submit(() -> {
                submitting.countDown();
                return mvc.perform(
                        post("/api/v1/missions")
                            .with(admin().jwt(token -> token.subject(UUID.randomUUID().toString())))
                            .header("X-Active-Org-Unit-Id", owner)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(
                                """
                                {"name":"Racing mission","status":"PLANNED","isInternal":true,
                                 "templateSelection":{"id":"%s","version":%s}}
                                """
                                    .formatted(id, version)))
                    .andReturn();
              });
          assertThat(submitting.await(10, TimeUnit.SECONDS)).isTrue();
          assertThatThrownBy(() -> submit.get(1, TimeUnit.SECONDS))
              .isInstanceOf(TimeoutException.class);
          allowCommit.countDown();
          editor.get(10, TimeUnit.SECONDS);
          MvcResult refused = submit.get(10, TimeUnit.SECONDS);
          assertThat(refused.getResponse().getStatus()).isEqualTo(409);
          assertThat(JsonPath.<String>read(refused.getResponse().getContentAsString(), "$.code"))
              .isEqualTo("MISSION_TEMPLATE_STALE");
        } finally {
          allowCommit.countDown();
        }
      }
    } finally {
      deleteFixtures(owner);
    }
  }

  private void expectStaleMission(JwtRequestPostProcessor caller, String draft) throws Exception {
    mvc.perform(
            post("/api/v1/missions")
                .with(caller)
                .contentType(MediaType.APPLICATION_JSON)
                .content(draft))
        .andExpect(status().isConflict())
        .andExpect(jsonPath("$.code").value("MISSION_TEMPLATE_STALE"));
  }

  private MvcResult create(UUID owner, String name) throws Exception {
    return mvc.perform(
            post(PATH)
                .with(admin())
                .contentType(MediaType.APPLICATION_JSON)
                .content(blank(owner, name)))
        .andExpect(status().isCreated())
        .andReturn();
  }

  @Test
  @Transactional(propagation = Propagation.NOT_SUPPORTED)
  void concurrentDuplicateNamesHaveOneWinnerAndOneAuditEvent() throws Exception {
    UUID owner = createOwner();
    UUID otherOwner = createOwner();
    String name = "Recovery " + owner;
    try {
      CountDownLatch ready = new CountDownLatch(2);
      CountDownLatch start = new CountDownLatch(1);
      try (var executor = Executors.newFixedThreadPool(2)) {
        Callable<MvcResult> request =
            () -> {
              ready.countDown();
              assertThat(start.await(10, TimeUnit.SECONDS)).isTrue();
              return mvc.perform(
                      post(PATH)
                          .with(manager(owner))
                          .locale(Locale.ENGLISH)
                          .contentType(MediaType.APPLICATION_JSON)
                          .content(blank(owner, name)))
                  .andReturn();
            };
        var first = executor.submit(request);
        var second = executor.submit(request);
        assertThat(ready.await(10, TimeUnit.SECONDS)).isTrue();
        start.countDown();
        MvcResult firstResult = first.get(30, TimeUnit.SECONDS);
        MvcResult secondResult = second.get(30, TimeUnit.SECONDS);
        assertThat(
                List.of(
                    firstResult.getResponse().getStatus(), secondResult.getResponse().getStatus()))
            .containsExactlyInAnyOrder(201, 409);

        MvcResult loser = firstResult.getResponse().getStatus() == 409 ? firstResult : secondResult;
        String problem = loser.getResponse().getContentAsString();
        assertThat(JsonPath.<String>read(problem, "$.code")).isEqualTo("DUPLICATE_ENTITY");
        assertThat(JsonPath.<String>read(problem, "$.fieldErrors[0].field")).isEqualTo("name");

        MvcResult winner =
            firstResult.getResponse().getStatus() == 201 ? firstResult : secondResult;
        String id = JsonPath.read(winner.getResponse().getContentAsString(), "$.id");
        mvc.perform(get(PATH + "/{id}", id).with(manager(owner)))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.name").value(name));
        mvc.perform(
                get("/api/v1/audit/MISSION")
                    .with(admin())
                    .param("eventType", "MISSION_TEMPLATE_CREATED"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.content[?(@.subjectId == '%s')]", id).value(hasSize(1)))
            .andExpect(
                jsonPath("$.content[?(@.subjectId == '%s')].details", id)
                    .value(contains("orgUnit=" + owner)));
      }
      mvc.perform(
              post(PATH)
                  .with(manager(otherOwner))
                  .contentType(MediaType.APPLICATION_JSON)
                  .content(blank(otherOwner, name)))
          .andExpect(status().isCreated());
      mvc.perform(
              post(PATH)
                  .with(manager(owner))
                  .contentType(MediaType.APPLICATION_JSON)
                  .content(blank(owner, name + " alternate")))
          .andExpect(status().isCreated());
    } finally {
      deleteFixtures(owner);
      deleteFixtures(otherOwner);
    }
  }

  private void deleteFixtures(UUID owner) throws Exception {
    MvcResult list =
        mvc.perform(get(PATH).with(admin()).param("owningOrgUnitId", owner.toString()))
            .andExpect(status().isOk())
            .andReturn();
    List<String> ids = JsonPath.read(list.getResponse().getContentAsString(), "$.content[*].id");
    List<Number> versions =
        JsonPath.read(list.getResponse().getContentAsString(), "$.content[*].version");
    for (int index = 0; index < ids.size(); index++) {
      mvc.perform(
              delete(PATH + "/{id}", ids.get(index))
                  .with(admin())
                  .param("version", versions.get(index).toString()))
          .andExpect(status().isNoContent());
    }
    orgUnits.deleteById(owner);
  }

  private static JwtRequestPostProcessor manager(UUID owner) {
    return jwt()
        .authorities(
            new SimpleGrantedAuthority(Roles.authority(Roles.KRT_MEMBER)),
            new OrgUnitContextualAuthority(Roles.MISSION_MANAGER, owner));
  }

  @Test
  void foreignScopeCannotListCreateReadUpdateOrDeleteTemplates() throws Exception {
    UUID owner = createOwner();
    UUID foreign = createOwner();
    MvcResult saved = create(foreign, "Foreign plan");
    String id = JsonPath.read(saved.getResponse().getContentAsString(), "$.id");
    Number version = JsonPath.read(saved.getResponse().getContentAsString(), "$.version");
    String owners = PATH + "/owning-org-units";

    mvc.perform(get(owners).with(manager(owner)))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$[*].id").value(contains(owner.toString())));
    mvc.perform(get(owners).with(member()))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$").isEmpty());
    mvc.perform(get(owners).with(admin()).header("X-Active-Org-Unit-Id", owner))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$[*].id").value(contains(owner.toString())));

    mvc.perform(get(PATH).with(manager(owner)).param("owningOrgUnitId", foreign.toString()))
        .andExpect(status().isForbidden());
    mvc.perform(
            post(PATH)
                .with(manager(owner))
                .contentType(MediaType.APPLICATION_JSON)
                .content(blank(foreign, "Forbidden plan")))
        .andExpect(status().isForbidden());
    mvc.perform(get(PATH + "/{id}", id).with(manager(owner))).andExpect(status().isNotFound());
    mvc.perform(get(PATH + "/{id}", UUID.randomUUID()).with(manager(owner)))
        .andExpect(status().isNotFound());
    mvc.perform(
            put(PATH + "/{id}", id)
                .with(manager(owner))
                .contentType(MediaType.APPLICATION_JSON)
                .content(
                    """
                    {"version":%s,"name":"Forbidden edit","objectives":[],"steps":[],"units":[]}
                    """
                        .formatted(version)))
        .andExpect(status().isNotFound());
    mvc.perform(
            delete(PATH + "/{id}", id).with(manager(owner)).param("version", version.toString()))
        .andExpect(status().isNotFound());

    mvc.perform(get(PATH + "/{id}", id).with(manager(foreign)))
        .andExpect(status().isOk())
        .andExpect(header().string("Cache-Control", "private, no-store"))
        .andExpect(jsonPath("$.name").value("Foreign plan"))
        .andExpect(jsonPath("$.version").value(version.intValue()));
    expectAuditCount(id, "MISSION_TEMPLATE_UPDATED", 0);
    expectAuditCount(id, "MISSION_TEMPLATE_DELETED", 0);
  }

  @Test
  void anOfficerSeatCanManageTemplatesWithoutAMissionManagerGrant() throws Exception {
    UUID owner = createOwner();
    User officer = new User();
    officer.setId(UUID.randomUUID());
    officer.setUsername("template-officer-" + officer.getId());
    officer.setApprovalStatus(ApprovalStatus.ACTIVE);
    officer.setInKeycloak(true);
    users.saveAndFlush(officer);

    OrgUnitMembership membership = new OrgUnitMembership();
    membership.setId(new OrgUnitMembershipId(officer.getId(), owner));
    membership.setUser(officer);
    membership.setRole(MembershipRole.BEREICHSLEITER);
    membership.setJoinedAt(Instant.now());
    memberships.saveAndFlush(membership);

    JwtRequestPostProcessor caller =
        member().jwt(token -> token.subject(officer.getId().toString()));
    mvc.perform(get(PATH + "/owning-org-units").with(caller))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$[*].id").value(contains(owner.toString())));
    mvc.perform(
            post(PATH)
                .with(caller)
                .contentType(MediaType.APPLICATION_JSON)
                .content(blank(owner, "Officer plan")))
        .andExpect(status().isCreated());
  }

  private void expectAuditCount(String id, String eventType, int count) throws Exception {
    mvc.perform(get("/api/v1/audit/MISSION").with(admin()).param("eventType", eventType))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.content[?(@.subjectId == '%s')]", id).value(hasSize(count)));
  }

  private static JwtRequestPostProcessor member() {
    return jwt().authorities(new SimpleGrantedAuthority(Roles.authority(Roles.KRT_MEMBER)));
  }

  private JwtRequestPostProcessor planner(UUID owner) {
    User planner = owner == null ? createPlanner() : createPlanner(owner);
    return member().jwt(token -> token.subject(planner.getId().toString()));
  }

  private User createPlanner(UUID... owners) {
    User planner = new User();
    planner.setId(UUID.randomUUID());
    planner.setUsername("template-planner-" + planner.getId());
    planner.setApprovalStatus(ApprovalStatus.ACTIVE);
    planner.setInKeycloak(true);
    planner.getRoles().add(roles.findByCode(Roles.KRT_MEMBER).orElseThrow());
    users.saveAndFlush(planner);

    for (UUID owner : owners) {
      OrgUnitMembership membership = new OrgUnitMembership();
      membership.setId(new OrgUnitMembershipId(planner.getId(), owner));
      membership.setUser(planner);
      membership.setRole(MembershipRole.MEMBER);
      membership.setJoinedAt(Instant.now());
      memberships.saveAndFlush(membership);
    }
    return planner;
  }

  private UUID createOwner() {
    String unique = UUID.randomUUID().toString().substring(0, 8);
    Bereich owner = new Bereich();
    owner.setName("Template test area " + unique);
    owner.setShorthand("T" + unique);
    return orgUnits.saveAndFlush(owner).getId();
  }

  private static JwtRequestPostProcessor admin() {
    return jwt().authorities(new SimpleGrantedAuthority(Roles.authority(Roles.ADMIN)));
  }

  private static String blank(UUID owner, String name) {
    return """
    {"owningOrgUnitId":"%s","name":"%s","objectives":[],"steps":[],"units":[]}
    """
        .formatted(owner, name);
  }

  private static String withFrequencies(UUID owner, String frequencies) {
    return """
    {"owningOrgUnitId":"%s","name":"Channels","frequencies":%s,"objectives":[],"steps":[],"units":[]}
    """
        .formatted(owner, frequencies);
  }

  private UUID createFrequencyType() {
    FrequencyType type = new FrequencyType();
    type.setName("Template channel " + UUID.randomUUID());
    return frequencyTypes.saveAndFlush(type).getId();
  }
}
