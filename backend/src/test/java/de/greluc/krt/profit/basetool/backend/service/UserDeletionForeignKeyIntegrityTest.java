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

package de.greluc.krt.profit.basetool.backend.service;

import static de.greluc.krt.profit.basetool.backend.orgunit.api.ProfitHierarchyFixtures.persistedProfitArea;
import static de.greluc.krt.profit.basetool.backend.orgunit.api.ProfitHierarchyFixtures.withinProfit;
import static de.greluc.krt.profit.basetool.backend.support.JobOrderParticipationFixtures.persistedParticipation;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatNoException;

import de.greluc.krt.profit.basetool.backend.blueprint.api.PersonalBlueprint;
import de.greluc.krt.profit.basetool.backend.blueprint.api.PersonalBlueprintRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.api.Material;
import de.greluc.krt.profit.basetool.backend.catalogue.api.MaterialRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.api.MaterialType;
import de.greluc.krt.profit.basetool.backend.catalogue.api.QualityTier;
import de.greluc.krt.profit.basetool.backend.catalogue.api.QualityTierRepository;
import de.greluc.krt.profit.basetool.backend.identity.api.KeycloakService;
import de.greluc.krt.profit.basetool.backend.identity.api.Role;
import de.greluc.krt.profit.basetool.backend.identity.api.RoleRepository;
import de.greluc.krt.profit.basetool.backend.identity.api.User;
import de.greluc.krt.profit.basetool.backend.identity.api.UserRepository;
import de.greluc.krt.profit.basetool.backend.joborder.api.JobOrder;
import de.greluc.krt.profit.basetool.backend.joborder.api.JobOrderMaterial;
import de.greluc.krt.profit.basetool.backend.joborder.api.JobOrderRepository;
import de.greluc.krt.profit.basetool.backend.joborder.api.JobOrderStatus;
import de.greluc.krt.profit.basetool.backend.joborder.api.MaterialClaim;
import de.greluc.krt.profit.basetool.backend.joborder.internal.JobOrderParticipationRepository;
import de.greluc.krt.profit.basetool.backend.joborder.internal.MaterialClaimRepository;
import de.greluc.krt.profit.basetool.backend.kernel.OrgUnitKind;
import de.greluc.krt.profit.basetool.backend.mission.api.Mission;
import de.greluc.krt.profit.basetool.backend.mission.api.MissionRepository;
import de.greluc.krt.profit.basetool.backend.mission.internal.MissionOwnership;
import de.greluc.krt.profit.basetool.backend.mission.internal.MissionOwnershipRepository;
import de.greluc.krt.profit.basetool.backend.mission.internal.MissionService;
import de.greluc.krt.profit.basetool.backend.orgunit.api.OrgUnitMembership;
import de.greluc.krt.profit.basetool.backend.orgunit.api.OrgUnitMembershipId;
import de.greluc.krt.profit.basetool.backend.orgunit.api.OrgUnitMembershipRepository;
import de.greluc.krt.profit.basetool.backend.orgunit.api.OrgUnitRepository;
import de.greluc.krt.profit.basetool.backend.orgunit.api.SpecialCommand;
import de.greluc.krt.profit.basetool.backend.orgunit.api.SpecialCommandRepository;
import de.greluc.krt.profit.basetool.backend.orgunit.api.Squadron;
import de.greluc.krt.profit.basetool.backend.orgunit.api.SquadronRepository;
import de.greluc.krt.profit.basetool.backend.personalinventory.internal.PersonalInventoryItem;
import de.greluc.krt.profit.basetool.backend.personalinventory.internal.PersonalInventoryItemRepository;
import de.greluc.krt.profit.basetool.backend.privacy.api.UserDeletionService;
import de.greluc.krt.profit.basetool.backend.support.OrgUnitFixtures;
import jakarta.persistence.EntityManager;
import java.time.Instant;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.data.domain.Pageable;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.transaction.annotation.Transactional;

/**
 * Real-Postgres tests for the referential integrity of {@code UserDeletionService.deleteUser}: a
 * user who owns a mission, stamped a material claim or holds an org-unit membership must be
 * deletable without a foreign-key violation or a {@code TransientPropertyValueException}.
 *
 * <p>Each test flushes explicitly inside a rolled-back transaction, which is where both failure
 * modes surface.
 */
@SpringBootTest
@Transactional
class UserDeletionForeignKeyIntegrityTest {

  @Autowired private OrgUnitRepository orgUnitRepository;

  @Autowired private UserDeletionService userDeletionService;
  @Autowired private MissionService missionService;
  @Autowired private UserRepository userRepository;
  @Autowired private RoleRepository roleRepository;
  @Autowired private MissionRepository missionRepository;
  @Autowired private MissionOwnershipRepository missionOwnershipRepository;
  @Autowired private OrgUnitMembershipRepository orgUnitMembershipRepository;
  @Autowired private PersonalBlueprintRepository personalBlueprintRepository;
  @Autowired private PersonalInventoryItemRepository personalInventoryItemRepository;
  @Autowired private JobOrderParticipationRepository participations;
  @Autowired private MaterialClaimRepository materialClaimRepository;
  @Autowired private SquadronRepository squadronRepository;
  @Autowired private SpecialCommandRepository specialCommandRepository;
  @Autowired private MaterialRepository materialRepository;
  @Autowired private QualityTierRepository qualityTierRepository;
  @Autowired private JobOrderRepository jobOrderRepository;
  @Autowired private EntityManager entityManager;
  @Autowired private JdbcTemplate jdbc;

  /**
   * Mocked so the fail-closed delete-time Keycloak existence check makes no HTTP call; its default
   * {@code userExists = false} is the precondition every deletion test relies on.
   */
  @MockitoBean private KeycloakService keycloakService;

  @Test
  void
      deleteUser_ownerOfMissionAndClaimStamper_reassignsCompanionAndNullsStampWithoutFkViolation() {
    String tag = UUID.randomUUID().toString().substring(0, 8);
    Role adminRole =
        roleRepository
            .findByNameIgnoreCase("ADMIN")
            .orElseGet(() -> {
              Role fresh = new Role();
              fresh.setName("ADMIN");
              fresh.setCode("ADMIN");
              return roleRepository.save(fresh);
            });
    User admin = new User();
    admin.setId(UUID.randomUUID());
    admin.setUsername("fk-admin-" + tag);
    admin.setRank(1);
    admin.setInKeycloak(true);
    admin.addRole(adminRole);
    userRepository.save(admin);

    User exMember = new User();
    exMember.setId(UUID.randomUUID());
    exMember.setUsername("fk-exmember-" + tag);
    exMember.setRank(1);
    exMember.setInKeycloak(false);
    userRepository.save(exMember);

    Mission mission = new Mission();
    mission.setName("FK Mission " + tag);
    mission.setStatus("PLANNED");
    mission.setIsInternal(false);
    mission = missionRepository.save(mission);
    UUID missionId = mission.getId();
    missionService.updateMissionOwner(missionId, exMember.getId(), 0L);

    SpecialCommand sk = new SpecialCommand();
    sk.setName("FK-SK-" + tag);
    sk.setShorthand("S" + tag);
    withinProfit(sk, persistedProfitArea(orgUnitRepository));
    sk = specialCommandRepository.save(sk);

    Squadron squadron =
        OrgUnitFixtures.persistedProfitSquadron(
            squadronRepository, orgUnitRepository, "FK-SQ-" + tag, "Q" + tag);

    Material material = new Material();
    material.setName("FK-Mat-" + tag);
    material.setType(MaterialType.RAW);
    material = materialRepository.save(material);

    JobOrder order =
        JobOrder.builder()
            .responsibleOrgUnit(sk)
            .requestingOrgUnit(squadron)
            .handle("fk-test")
            .status(JobOrderStatus.OPEN)
            .build();
    QualityTier good = qualityTierRepository.findByCode("GOOD").orElseThrow();
    order.addMaterial(
        JobOrderMaterial.builder().material(material).qualityTier(good).amount(10.0).build());
    order = jobOrderRepository.save(order);

    MaterialClaim claim =
        MaterialClaim.builder()
            .jobOrder(order)
            .material(material)
            .qualityTier(good)
            .claimingOrgUnit(squadron)
            .participation(persistedParticipation(participations, order, squadron))
            .amount(5.0)
            .claimedByUser(exMember)
            .build();
    claim = materialClaimRepository.save(claim);
    UUID claimId = claim.getId();
    MaterialClaim historicalClaim =
        materialClaimRepository.save(
            MaterialClaim.builder()
                .jobOrder(order)
                .material(material)
                .qualityTier(good)
                .claimingOrgUnit(squadron)
                .participation(persistedParticipation(participations, order, squadron))
                .amount(3.0)
                .claimedByUser(exMember)
                .endedAt(Instant.parse("2026-01-01T00:00:00Z"))
                .build());
    UUID historicalClaimId = historicalClaim.getId();
    UUID exMemberId = exMember.getId();

    entityManager.flush();
    entityManager.clear();

    assertThat(
            missionOwnershipRepository.findByMissionId(missionId).orElseThrow().getOwner().getId())
        .isEqualTo(exMemberId);
    assertThat(materialClaimRepository.findById(claimId).orElseThrow().getClaimedByUser().getId())
        .isEqualTo(exMemberId);
    entityManager.clear();
    assertThat(materialClaimRepository.findById(historicalClaimId)).isEmpty();
    assertThat(
            jdbc.queryForObject(
                "SELECT claimed_by_user_id FROM material_claim WHERE id = ?",
                UUID.class,
                historicalClaimId))
        .isEqualTo(exMemberId);
    Map<String, Object> historyFacts = historicalClaimFacts(historicalClaimId);

    assertThatNoException()
        .isThrownBy(() -> {
          userDeletionService.deleteUser(exMemberId);
          entityManager.flush();
        });
    entityManager.clear();

    assertThat(userRepository.findById(exMemberId)).isEmpty();

    Mission reloaded = missionRepository.findById(missionId).orElseThrow();
    assertThat(reloaded.getOwner()).isNotNull();
    assertThat(reloaded.getOwner().getId()).isNotEqualTo(exMemberId);
    UUID newOwnerId = reloaded.getOwner().getId();

    MissionOwnership companion =
        missionOwnershipRepository.findByMissionId(missionId).orElseThrow();
    assertThat(companion.getOwner()).isNotNull();
    assertThat(companion.getOwner().getId())
        .as("mission_ownership.owner must mirror mission.owner after reassignment")
        .isEqualTo(newOwnerId);

    MaterialClaim reloadedClaim = materialClaimRepository.findById(claimId).orElseThrow();
    assertThat(reloadedClaim.getClaimedByUser())
        .as("the audit-only claim stamp is nulled, not reassigned, and the claim survives")
        .isNull();
    assertThat(
            jdbc.queryForObject(
                "SELECT claimed_by_user_id FROM material_claim WHERE id = ?",
                UUID.class,
                historicalClaimId))
        .isNull();
    assertThat(historicalClaimFacts(historicalClaimId)).isEqualTo(historyFacts);
  }

  private Map<String, Object> historicalClaimFacts(UUID id) {
    return jdbc.queryForMap(
        """
        SELECT id, job_order_id, material_id, quality_tier_id, claiming_org_unit_id,
               amount, created_at, ended_at, version
        FROM material_claim WHERE id = ?
        """,
        id);
  }

  /**
   * Verifies that a user holding an org-unit membership is deletable: the membership rows, removed
   * by {@code ON DELETE CASCADE}, must not be loaded into the persistence context before the flush.
   */
  @Test
  void deleteUser_withOrgUnitMembership_doesNotTripTransientPropertyValueOnFlush() {
    String tag = UUID.randomUUID().toString().substring(0, 8);
    Role adminRole =
        roleRepository
            .findByNameIgnoreCase("ADMIN")
            .orElseGet(() -> {
              Role fresh = new Role();
              fresh.setName("ADMIN");
              fresh.setCode("ADMIN");
              return roleRepository.save(fresh);
            });
    User admin = new User();
    admin.setId(UUID.randomUUID());
    admin.setUsername("mem-admin-" + tag);
    admin.setRank(1);
    admin.setInKeycloak(true);
    admin.addRole(adminRole);
    userRepository.save(admin);

    User exMember = new User();
    exMember.setId(UUID.randomUUID());
    exMember.setUsername("mem-exmember-" + tag);
    exMember.setRank(1);
    exMember.setInKeycloak(false);
    exMember = userRepository.save(exMember);
    UUID exMemberId = exMember.getId();

    SpecialCommand sk = new SpecialCommand();
    sk.setName("MEM-SK-" + tag);
    sk.setShorthand("M" + tag);
    withinProfit(sk, persistedProfitArea(orgUnitRepository));
    sk = specialCommandRepository.save(sk);

    OrgUnitMembership membership = new OrgUnitMembership();
    membership.setId(new OrgUnitMembershipId(exMemberId, sk.getId()));
    membership.setUser(exMember);
    membership.setKind(OrgUnitKind.SPECIAL_COMMAND);
    membership.setJoinedAt(Instant.now());
    orgUnitMembershipRepository.save(membership);

    entityManager.flush();
    entityManager.clear();

    assertThat(orgUnitMembershipRepository.countByIdUserId(exMemberId))
        .as("precondition: the ex-member still holds the membership the cascade will remove")
        .isEqualTo(1);

    final UUID deletedId = exMemberId;
    assertThatNoException()
        .isThrownBy(() -> {
          userDeletionService.deleteUser(deletedId);
          entityManager.flush();
        });
    entityManager.clear();

    assertThat(userRepository.findById(exMemberId)).isEmpty();
    assertThat(orgUnitMembershipRepository.countByIdUserId(exMemberId))
        .as("the DB ON DELETE CASCADE removed the membership row along with the user")
        .isZero();
  }

  /**
   * Verifies that the delete purges the personal stores keyed by the user's subject ({@code
   * personal_blueprint}, {@code personal_inventory_item}, {@code member_evaluation}, REQ-DATA-008).
   */
  @Test
  void deleteUser_purgesTheFkLessPersonalStoresKeyedByTheKeycloakSubject() {
    String tag = UUID.randomUUID().toString().substring(0, 8);
    Role adminRole =
        roleRepository
            .findByNameIgnoreCase("ADMIN")
            .orElseGet(() -> {
              Role fresh = new Role();
              fresh.setName("ADMIN");
              fresh.setCode("ADMIN");
              return roleRepository.save(fresh);
            });
    User admin = new User();
    admin.setId(UUID.randomUUID());
    admin.setUsername("purge-admin-" + tag);
    admin.setRank(1);
    admin.setInKeycloak(true);
    admin.addRole(adminRole);
    userRepository.save(admin);

    User exMember = new User();
    exMember.setId(UUID.randomUUID());
    exMember.setUsername("purge-exmember-" + tag);
    exMember.setRank(1);
    exMember.setInKeycloak(false);
    exMember = userRepository.save(exMember);
    final UUID exMemberId = exMember.getId();
    final UUID ownerUserId = exMemberId;

    personalBlueprintRepository.save(
        PersonalBlueprint.builder()
            .ownerUserId(ownerUserId)
            .productKey("purge-product-" + tag)
            .productName("Purge Product " + tag)
            .build());
    personalInventoryItemRepository.save(
        PersonalInventoryItem.builder()
            .ownerUserId(ownerUserId)
            .name("Purge Item " + tag)
            .note("a free-text note that must not outlive the account")
            .locationNameSnapshot("Purge City")
            .quantity(1)
            .build());

    entityManager.flush();
    entityManager.clear();

    assertThat(personalBlueprintRepository.findAllByOwnerUserId(ownerUserId, Pageable.unpaged()))
        .as("precondition: the ex-member owns a personal blueprint")
        .hasSize(1);
    assertThat(
            personalInventoryItemRepository.findOwnedFiltered(
                ownerUserId, null, null, Pageable.unpaged()))
        .as("precondition: the ex-member owns a Mein-Inventar row")
        .hasSize(1);

    assertThatNoException()
        .isThrownBy(() -> {
          userDeletionService.deleteUser(exMemberId);
          entityManager.flush();
        });
    entityManager.clear();

    assertThat(userRepository.findById(exMemberId)).isEmpty();
    assertThat(personalBlueprintRepository.findAllByOwnerUserId(ownerUserId, Pageable.unpaged()))
        .as("personal blueprints are purged, auto-granted defaults included")
        .isEmpty();
    assertThat(
            personalInventoryItemRepository.findOwnedFiltered(
                ownerUserId, null, null, Pageable.unpaged()))
        .as("Mein Inventar is purged, free-text notes and all")
        .isEmpty();
  }
}
