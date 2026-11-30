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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.greluc.krt.profit.basetool.backend.catalogue.api.CityRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.api.Location;
import de.greluc.krt.profit.basetool.backend.catalogue.api.LocationRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.api.Material;
import de.greluc.krt.profit.basetool.backend.catalogue.api.MaterialRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.api.MaterialType;
import de.greluc.krt.profit.basetool.backend.catalogue.api.QualityTier;
import de.greluc.krt.profit.basetool.backend.catalogue.api.QualityTierRepository;
import de.greluc.krt.profit.basetool.backend.identity.api.ApprovalStatus;
import de.greluc.krt.profit.basetool.backend.identity.api.User;
import de.greluc.krt.profit.basetool.backend.identity.api.UserRepository;
import de.greluc.krt.profit.basetool.backend.inventory.internal.InventoryAllocations;
import de.greluc.krt.profit.basetool.backend.inventory.internal.InventoryItem;
import de.greluc.krt.profit.basetool.backend.inventory.internal.InventoryItemRepository;
import de.greluc.krt.profit.basetool.backend.joborder.api.JobOrder;
import de.greluc.krt.profit.basetool.backend.joborder.api.JobOrderMaterial;
import de.greluc.krt.profit.basetool.backend.joborder.api.JobOrderRepository;
import de.greluc.krt.profit.basetool.backend.joborder.api.JobOrderStatus;
import de.greluc.krt.profit.basetool.backend.joborder.internal.JobOrderHandoverCreateDto;
import de.greluc.krt.profit.basetool.backend.joborder.internal.JobOrderHandoverItemCreateDto;
import de.greluc.krt.profit.basetool.backend.joborder.internal.JobOrderHandoverService;
import de.greluc.krt.profit.basetool.backend.kernel.Roles;
import de.greluc.krt.profit.basetool.backend.orgunit.api.OrgUnitMembership;
import de.greluc.krt.profit.basetool.backend.orgunit.api.OrgUnitMembershipId;
import de.greluc.krt.profit.basetool.backend.orgunit.api.OrgUnitMembershipRepository;
import de.greluc.krt.profit.basetool.backend.orgunit.api.OrgUnitRepository;
import de.greluc.krt.profit.basetool.backend.orgunit.api.Squadron;
import de.greluc.krt.profit.basetool.backend.platform.api.OrgUnitContextualAuthority;
import de.greluc.krt.profit.basetool.backend.support.CommittedRows;
import de.greluc.krt.profit.basetool.backend.support.OrgUnitFixtures;
import de.greluc.krt.profit.basetool.backend.support.TestPlaces;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Integration test for partial handovers through {@link JobOrderHandoverService} by a Logistiker:
 *
 * <ol>
 *   <li>a first handover delivers material A in full and B partially, leaving the job order open;
 *   <li>a second handover delivers the rest of B and completes the job order without an {@code
 *       ObjectOptimisticLockingFailureException}.
 * </ol>
 *
 * <p>Also pins that the {@code unlinkJobOrderMaterial} bulk update runs only for fully delivered
 * materials.
 */
@SpringBootTest
class JobOrderHandoverMixedFlowIntegrationTest {

  @Autowired private OrgUnitRepository orgUnitRepository;

  @Autowired private JobOrderHandoverService jobOrderHandoverService;

  @Autowired private CityRepository cityRepository;

  @Autowired private JobOrderRepository jobOrderRepository;
  @Autowired private InventoryItemRepository inventoryItemRepository;
  @Autowired private MaterialRepository materialRepository;
  @Autowired private LocationRepository locationRepository;
  @Autowired private UserRepository userRepository;
  @Autowired private OrgUnitMembershipRepository memberships;
  @Autowired private QualityTierRepository qualityTierRepository;

  @Autowired
  private de.greluc.krt.profit.basetool.backend.orgunit.api.SquadronRepository squadronRepository;

  @Autowired private TransactionTemplate transactionTemplate;

  /** Removes the unit, account, place and materials each fixture commits, with the order. */
  @RegisterExtension private final CommittedRows committed = new CommittedRows();

  private record Fixture(
      UUID jobOrderId, UUID actorId, UUID responsibleUnitId, UUID invItem1Id, UUID invItem2Id) {}

  @AfterEach
  void clearAuthentication() {
    SecurityContextHolder.clearContext();
  }

  private Fixture prepareFixture() {
    return transactionTemplate.execute(status -> {
      String unitTag = UUID.randomUUID().toString().substring(0, 8);
      Squadron processor =
          OrgUnitFixtures.persistedProfitSquadron(
              squadronRepository,
              orgUnitRepository,
              "Handover Processor " + unitTag,
              "H" + unitTag);
      committed.orgUnit(processor.getId());

      User user = new User();
      user.setId(UUID.randomUUID());
      user.setUsername("logistiker-" + UUID.randomUUID());
      user.setApprovalStatus(ApprovalStatus.ACTIVE);
      user.setInKeycloak(true);
      user = userRepository.save(user);
      committed.user(user.getId());
      OrgUnitMembership membership = new OrgUnitMembership();
      membership.setId(new OrgUnitMembershipId(user.getId(), processor.getId()));
      membership.setUser(user);
      membership.setLogistician(true);
      membership.setJoinedAt(Instant.now());
      memberships.save(membership);

      Location location = new Location();
      location.setName("Hub-" + UUID.randomUUID());
      location = locationRepository.save(TestPlaces.onOwnCity(location, cityRepository));
      committed.city(location.getCity().getId());

      Material aslarite = new Material();
      aslarite.setName("Aslarite-" + UUID.randomUUID());
      aslarite.setType(MaterialType.RAW);
      aslarite = materialRepository.save(aslarite);
      committed.material(aslarite.getId());

      Material ouratite = new Material();
      ouratite.setName("Ouratite-" + UUID.randomUUID());
      ouratite.setType(MaterialType.RAW);
      ouratite = materialRepository.save(ouratite);
      committed.material(ouratite.getId());

      JobOrder jobOrder =
          JobOrder.builder()
              .responsibleOrgUnit(processor)
              .requestingOrgUnit(processor)
              .handle("requester")
              .status(JobOrderStatus.OPEN)
              .build();

      QualityTier good = qualityTierRepository.findByCode("GOOD").orElseThrow();
      JobOrderMaterial m1 =
          JobOrderMaterial.builder().material(aslarite).qualityTier(good).amount(1.8).build();
      JobOrderMaterial m2 =
          JobOrderMaterial.builder().material(ouratite).qualityTier(good).amount(5.7).build();
      jobOrder.addMaterial(m1);
      jobOrder.addMaterial(m2);
      jobOrder = jobOrderRepository.save(jobOrder);

      InventoryItem inv1 = new InventoryItem();

      inv1.setOwningOrgUnit(processor);
      inv1.setUser(user);
      inv1.setLocation(location);
      inv1.setMaterial(aslarite);
      inv1.setQuality(800);
      inv1.setAmount(1.835);
      InventoryAllocations.addJobOrder(inv1, jobOrder.getId(), inv1.getAmount(), false);
      inv1 = inventoryItemRepository.save(inv1);

      InventoryItem inv2 = new InventoryItem();

      inv2.setOwningOrgUnit(processor);
      inv2.setUser(user);
      inv2.setLocation(location);
      inv2.setMaterial(ouratite);
      inv2.setQuality(900);
      inv2.setAmount(5.730999999999999);
      InventoryAllocations.addJobOrder(inv2, jobOrder.getId(), inv2.getAmount(), false);
      inv2 = inventoryItemRepository.save(inv2);

      return new Fixture(
          jobOrder.getId(), user.getId(), processor.getId(), inv1.getId(), inv2.getId());
    });
  }

  @Test
  void mixedFullAndPartialHandover_keepsOrderOpen_thenSecondHandoverCompletesIt() {
    Fixture f = prepareFixture();
    SecurityContextHolder.getContext()
        .setAuthentication(
            new JwtAuthenticationToken(
                Jwt.withTokenValue("handover-test")
                    .header("alg", "none")
                    .subject(f.actorId().toString())
                    .build(),
                List.of(
                    new SimpleGrantedAuthority("ROLE_KRT_MEMBER"),
                    new OrgUnitContextualAuthority(Roles.LOGISTICIAN, f.responsibleUnitId()))));

    JobOrderHandoverCreateDto firstDto =
        new JobOrderHandoverCreateDto(
            Instant.now(),
            f.actorId(),
            "swing-by",
            "KARTELL",
            List.of(
                new JobOrderHandoverItemCreateDto(f.invItem1Id(), 1.8, null, null),
                new JobOrderHandoverItemCreateDto(f.invItem2Id(), 2.0, null, null)));
    jobOrderHandoverService.createHandover(f.jobOrderId(), firstDto);

    Material ouratiteRef =
        transactionTemplate.execute(status -> {
          JobOrder reloaded = jobOrderRepository.findById(f.jobOrderId()).orElseThrow();
          assertNotEquals(
              JobOrderStatus.COMPLETED,
              reloaded.getStatus(),
              "JobOrder must NOT be COMPLETED while a material is still partially open");

          Material ouratiteFromMaterials = null;
          for (JobOrderMaterial m : reloaded.getMaterials()) {
            if (m.remainingAmount() <= 0.0001) {
              continue;
            }
            assertEquals(
                3.7,
                m.remainingAmount(),
                0.0001,
                "Ouratite remaining amount must reflect the partial handover");
            ouratiteFromMaterials = m.getMaterial();
          }

          InventoryItem inv1 = inventoryItemRepository.findById(f.invItem1Id()).orElse(null);
          assertTrue(inv1 != null, "Aslarite inventory row must still exist (remaining 0.035)");
          assertEquals(0.035, inv1.getAmount(), 0.0001);

          InventoryItem inv2 = inventoryItemRepository.findById(f.invItem2Id()).orElseThrow();
          assertEquals(3.730999999999999, inv2.getAmount(), 0.0001);

          return ouratiteFromMaterials;
        });
    assertTrue(ouratiteRef != null, "Ouratite material must still be open after partial handover");

    JobOrderHandoverCreateDto secondDto =
        new JobOrderHandoverCreateDto(
            Instant.now(),
            f.actorId(),
            "swing-by",
            "KARTELL",
            List.of(new JobOrderHandoverItemCreateDto(f.invItem2Id(), 3.7, null, null)));
    jobOrderHandoverService.createHandover(f.jobOrderId(), secondDto);

    transactionTemplate.executeWithoutResult(status -> {
      JobOrder reloaded = jobOrderRepository.findById(f.jobOrderId()).orElseThrow();
      assertEquals(
          JobOrderStatus.COMPLETED,
          reloaded.getStatus(),
          "JobOrder must be COMPLETED after the final partial handover");
      for (JobOrderMaterial m : reloaded.getMaterials()) {
        assertTrue(
            m.remainingAmount() <= 0.0001,
            "All required materials must be fulfilled after final handover, but "
                + m.getMaterial().getName()
                + " is still "
                + m.remainingAmount());
      }
      InventoryItem inv2 = inventoryItemRepository.findById(f.invItem2Id()).orElseThrow();
      assertEquals(0.030999999999999, inv2.getAmount(), 0.0001);
    });
  }
}
