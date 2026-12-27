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

package de.greluc.krt.profit.basetool.backend.catalogue.internal;

import de.greluc.krt.profit.basetool.backend.catalogue.internal.P4kMirroredFacts.Fact;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kGuids;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kKind;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kResourceTypeCargoContainer;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kResourceTypeDto;
import java.util.List;
import java.util.Objects;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.springframework.stereotype.Component;

/**
 * Imports the catalogue's resource types (REQ-P4K-113): each type is matched by its P4K GUID or
 * added, and its columns mirror the catalogue; what it cannot read or does not tell about keeps the
 * stored value without an attestation. A container keeps the GUID of its entity class, so an entity
 * the Basetool lacks does not drop the container.
 */
@Component
@RequiredArgsConstructor
public class P4kResourceTypeReconciler {

  /** The report and origin column of the default cargo box check. */
  static final String VALIDATE_DEFAULT_CARGO_BOX = "validate_default_cargo_box";

  /** The report column of the default cargo containers. */
  static final String CARGO_CONTAINERS = "cargo_containers";

  /** The report field of the resource groups that list a type. */
  private static final String GROUPS = "group_guids";

  /** The mirrored columns. */
  private static final P4kMirroredFacts<P4kResourceTypeDto, ResourceType> FACTS =
      new P4kMirroredFacts<>(
          List.of(
              Fact.className(ResourceType::getClassName, ResourceType::setClassName),
              new Fact<>(
                  VALIDATE_DEFAULT_CARGO_BOX,
                  ResourceType::getValidateDefaultCargoBox,
                  ResourceType::setValidateDefaultCargoBox,
                  P4kResourceTypeDto::validateDefaultCargoBox),
              Fact.entries(
                  CARGO_CONTAINERS,
                  ResourceType::getCargoContainers,
                  ResourceType::setCargoContainers,
                  record -> record.cargoContainers().map(P4kResourceTypeReconciler::containers),
                  container -> container.withP4kValueOrigin(null))));

  private final ResourceTypeRepository resourceTypeRepository;

  /**
   * Reconciles every resource type and reports a name and groups nobody can read, which the
   * commodities take from their type.
   *
   * @param records the catalogue's resource types
   * @param context the run
   */
  void reconcile(@NotNull List<P4kResourceTypeDto> records, @NotNull P4kImportContext context) {
    P4kImportReport report = context.getReport();
    for (P4kResourceTypeDto type : records) {
      report.ifUnreadable(P4kKind.RESOURCE_TYPE, type, P4kReportColumns.NAME, type.name());
      report.ifUnreadable(P4kKind.RESOURCE_TYPE, type, GROUPS, type.groupGuids());
    }
    new P4kGuidRows<>(P4kKind.RESOURCE_TYPE, resourceTypeRepository)
        .reconcile(
            records, ResourceType::new, FACTS::mirror, pending -> pending.attest(FACTS), context);
  }

  /**
   * Turns the catalogue's containers into their stored form, leaving out one without a slot.
   *
   * @param containers the catalogue's containers
   * @return the stored containers in the catalogue's order
   */
  @NotNull
  private static List<ResourceTypeCargoContainer> containers(
      @NotNull List<P4kResourceTypeCargoContainer> containers) {
    return containers.stream()
        .map(P4kResourceTypeReconciler::container)
        .filter(Objects::nonNull)
        .toList();
  }

  /**
   * Turns a catalogue container into its stored form.
   *
   * @param container the catalogue's container
   * @return the stored container, or {@code null} when the catalogue names no slot for it
   */
  @Nullable
  private static ResourceTypeCargoContainer container(
      @NotNull P4kResourceTypeCargoContainer container) {
    String slot = container.slot().value();
    return slot == null
        ? null
        : new ResourceTypeCargoContainer(
            slot, P4kGuids.parse(container.entityClassGuid().value()), container.origin());
  }
}
