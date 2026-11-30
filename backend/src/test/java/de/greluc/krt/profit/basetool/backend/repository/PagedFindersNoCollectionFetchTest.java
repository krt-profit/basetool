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

package de.greluc.krt.profit.basetool.backend.repository;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.greluc.krt.profit.basetool.backend.catalogue.api.Material;
import de.greluc.krt.profit.basetool.backend.catalogue.api.MaterialRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.api.MaterialType;
import de.greluc.krt.profit.basetool.backend.catalogue.api.QualityTierRepository;
import de.greluc.krt.profit.basetool.backend.identity.api.Role;
import de.greluc.krt.profit.basetool.backend.identity.api.RoleRepository;
import de.greluc.krt.profit.basetool.backend.identity.api.User;
import de.greluc.krt.profit.basetool.backend.identity.api.UserRepository;
import de.greluc.krt.profit.basetool.backend.identity.internal.RoleService;
import de.greluc.krt.profit.basetool.backend.joborder.api.JobOrder;
import de.greluc.krt.profit.basetool.backend.joborder.api.JobOrderMaterial;
import de.greluc.krt.profit.basetool.backend.joborder.api.JobOrderRepository;
import de.greluc.krt.profit.basetool.backend.joborder.api.JobOrderStatus;
import de.greluc.krt.profit.basetool.backend.joborder.api.JobOrderType;
import de.greluc.krt.profit.basetool.backend.kernel.Roles;
import de.greluc.krt.profit.basetool.backend.mission.api.Mission;
import de.greluc.krt.profit.basetool.backend.mission.api.MissionParticipant;
import de.greluc.krt.profit.basetool.backend.mission.api.MissionRepository;
import de.greluc.krt.profit.basetool.backend.orgunit.api.Squadron;
import de.greluc.krt.profit.basetool.backend.orgunit.api.SquadronRepository;
import de.greluc.krt.profit.basetool.backend.support.OrgUnitFixtures;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceUnitUtil;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.hibernate.Hibernate;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Verifies that no paged finder fetch-joins a collection and that Hibernate's {@code
 * fail_on_pagination_over_collection_fetch} gate is active (REQ-DATA-003).
 */
@SpringBootTest
class PagedFindersNoCollectionFetchTest {

  private static final PageRequest PAGE = PageRequest.of(0, 20);

  @Autowired private UserRepository userRepository;
  @Autowired private RoleRepository roleRepository;
  @Autowired private MissionRepository missionRepository;
  @Autowired private JobOrderRepository jobOrderRepository;
  @Autowired private SquadronRepository squadronRepository;
  @Autowired private MaterialRepository materialRepository;
  @Autowired private QualityTierRepository qualityTierRepository;
  @Autowired private RoleService roleService;
  @Autowired private EntityManager entityManager;
  @Autowired private TransactionTemplate transactionTemplate;

  @Test
  void gateIsLive_aPagedCollectionFetchThatMustPageInMemoryFails() {
    assertThrows(
        RuntimeException.class,
        () ->
            transactionTemplate.executeWithoutResult(status ->
                entityManager
                    .createQuery(
                        "SELECT u FROM User u LEFT JOIN FETCH u.roles r ORDER BY r.name",
                        Object.class)
                    .setMaxResults(5)
                    .getResultList()));
  }

  /**
   * The other half of the gate: a paged collection fetch ordered by the owner's own column is one
   * Hibernate pushes into the database, so the gate lets it through. Both halves have to hold
   * before the setting is touched.
   */
  @Test
  void gateIsNarrow_aPagedCollectionFetchOrderedByTheOwnerStillRuns() {
    transactionTemplate.executeWithoutResult(status -> {
      status.setRollbackOnly();
      List<?> rows =
          entityManager
              .createQuery(
                  "SELECT u FROM User u LEFT JOIN FETCH u.roles ORDER BY u.username", Object.class)
              .setMaxResults(5)
              .getResultList();
      assertTrue(rows.size() <= 5);
    });
  }

  @Test
  void formerlyGraphedPagedFinders_leaveTheirCollectionsUnfetched() {
    transactionTemplate.executeWithoutResult(status -> {
      status.setRollbackOnly();
      String tag = UUID.randomUUID().toString().substring(0, 8);
      User user = seedUser("paged-" + tag);
      Squadron staffel = seedStaffel(tag);
      seedMission(user);
      seedJobOrder(staffel, tag);
      entityManager.flush();
      entityManager.clear();

      assertUnfetched(userRepository.findAll(PAGE).getContent(), "roles");
      assertUnfetched(userRepository.searchByName("paged-", PAGE).getContent(), "roles");
      assertUnfetched(
          userRepository
              .findByUsernameContainingIgnoreCaseOrDisplayNameContainingIgnoreCase(
                  "paged-", "paged-", PAGE)
              .getContent(),
          "roles");
      assertUnfetched(
          missionRepository
              .searchMissions(
                  null,
                  null,
                  null,
                  List.of("PLANNED", "ACTIVE", "COMPLETED", "CANCELLED"),
                  null,
                  null,
                  null,
                  true,
                  null,
                  Set.of(),
                  true,
                  PAGE)
              .getContent(),
          "participants");
      List<JobOrderStatus> statuses = List.of(JobOrderStatus.values());
      List<JobOrder> scoped =
          jobOrderRepository
              .findScopedJobOrders(
                  statuses,
                  true,
                  Set.of(new UUID(0L, 0L)),
                  false,
                  Set.of(new UUID(0L, 0L)),
                  true,
                  null,
                  Set.of(),
                  new UUID(0L, 0L),
                  java.util.List.of(JobOrderType.values()),
                  PAGE)
              .getContent();
      assertUnfetched(scoped, "materials");
      assertUnfetched(scoped, "assignees");
      assertUnfetched(scoped, "handovers");
      assertUnfetched(
          jobOrderRepository
              .findRequestedOrders(
                  statuses, Set.of(staffel.getId()), java.util.List.of(JobOrderType.values()), PAGE)
              .getContent(),
          "materials");
    });
  }

  @Test
  void rolePage_arrivesWithPermissionsInitialisedOutsideItsTransaction() {
    Page<de.greluc.krt.profit.basetool.backend.identity.internal.RoleDto> roles =
        roleService.getAllRoles(PageRequest.of(0, 50));

    assertFalse(roles.isEmpty(), "DataInitializer seeds the roles");
    for (var role : roles) {
      assertTrue(Hibernate.isInitialized(role.permissions()), "permissions are detached values");
      org.junit.jupiter.api.Assertions.assertThrows(
          UnsupportedOperationException.class, () -> role.permissions().add("mutation"));
    }
  }

  /**
   * Every row's collection attribute must still be unloaded: no graph fetched it with the page. The
   * load state is read from the mapped field, since a getter may return a read-only view.
   */
  private void assertUnfetched(List<?> rows, String collectionAttribute) {
    PersistenceUnitUtil persistence =
        entityManager.getEntityManagerFactory().getPersistenceUnitUtil();
    assertFalse(rows.isEmpty(), "the seeded row must be on the page");
    for (Object row : rows) {
      assertFalse(
          persistence.isLoaded(row, collectionAttribute),
          "a paged finder fetched a collection with the page (REQ-DATA-003)");
    }
  }

  private User seedUser(String username) {
    User user = new User();
    user.setId(UUID.randomUUID());
    user.setUsername(username);
    Role role = roleRepository.findByCode(Roles.KRT_MEMBER).orElseThrow();
    user.addRole(role);
    return userRepository.save(user);
  }

  private Squadron seedStaffel(String tag) {
    return OrgUnitFixtures.persistedSquadron(squadronRepository, "Paged-" + tag, "PG" + tag, null);
  }

  private void seedMission(User participantUser) {
    Mission mission = new Mission();
    mission.setOwningOrgUnit(squadronRepository.findById(Squadron.IRIDIUM_ID).orElseThrow());
    mission.setName("Paged mission");
    mission.setStatus("PLANNED");
    MissionParticipant participant = new MissionParticipant();
    participant.setMission(mission);
    participant.setUser(participantUser);
    mission.addParticipant(participant);
    missionRepository.save(mission);
  }

  private void seedJobOrder(Squadron staffel, String tag) {
    Material material = new Material();
    material.setName("PagedMat-" + tag);
    material.setType(MaterialType.RAW);
    material = materialRepository.save(material);
    JobOrder order =
        JobOrder.builder()
            .responsibleOrgUnit(staffel)
            .requestingOrgUnit(staffel)
            .handle("paged-" + tag)
            .status(JobOrderStatus.OPEN)
            .type(JobOrderType.MATERIAL)
            .build();
    order.addMaterial(
        JobOrderMaterial.builder()
            .material(material)
            .qualityTier(qualityTierRepository.findByCode("NONE").orElseThrow())
            .amount(1.0)
            .build());
    jobOrderRepository.save(order);
  }
}
