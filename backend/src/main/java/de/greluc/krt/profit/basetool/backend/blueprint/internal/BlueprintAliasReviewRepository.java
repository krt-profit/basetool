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

package de.greluc.krt.profit.basetool.backend.blueprint.internal;

import java.util.List;
import java.util.UUID;
import org.jetbrains.annotations.Nullable;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;

/** Queries and writes the review queue one case-insensitive spelling at a time. */
interface BlueprintAliasReviewRepository extends Repository<BlueprintExternalAlias, UUID> {

  /**
   * Lists proposals and their support across distinct member accounts.
   *
   * @param pageable requested slice of the queue
   * @return the oldest pending proposals first
   */
  @Query(
      value =
          """
          select new de.greluc.krt.profit.basetool.backend.blueprint.internal.BlueprintAliasReviewRow(
            a.id, a.version, a.externalName, a.productKey, a.productName,
            u.id, coalesce(nullif(u.displayName, ''), u.username),
            (select count(distinct m.createdBy) from BlueprintExternalAlias m
             where m.sourceSystem = a.sourceSystem and lower(m.externalName) = lower(a.externalName)
               and m.productKey = a.productKey and m.reviewStatus <> GLOBAL))
          from BlueprintExternalAlias a left join User u on u.id = a.submittedBy
          where a.reviewStatus = PENDING order by a.createdAt, a.id
          """,
      countQuery = "select count(a) from BlueprintExternalAlias a where a.reviewStatus = PENDING")
  Page<BlueprintAliasReviewRow> pending(Pageable pageable);

  /**
   * Locks the proposals and current default for one spelling in a stable order.
   *
   * @param id proposal whose spelling the reviewer is deciding
   * @return the locked rows
   */
  @Query(
      value =
          """
          SELECT a.* FROM blueprint_external_alias a
          JOIN blueprint_external_alias proposal ON proposal.id = :id
            AND proposal.source_system = a.source_system
            AND LOWER(proposal.external_name) = LOWER(a.external_name)
          WHERE a.review_status IN ('PENDING','GLOBAL')
          ORDER BY a.id FOR UPDATE OF a
          """,
      nativeQuery = true)
  List<BlueprintExternalAlias> lockCandidates(UUID id);

  /**
   * Marks matching personal choices reviewed and invalidates competing pending views on
   * publication.
   *
   * @param id reviewed proposal
   * @param published whether a new global decision affects competing views
   * @return number of pending rows affected
   */
  @Modifying
  @Query(
      value =
          """
          UPDATE blueprint_external_alias a
          SET review_status = CASE WHEN a.product_key = p.product_key THEN 'REVIEWED' ELSE 'PENDING' END,
              version = a.version + 1, updated_at = CURRENT_TIMESTAMP
          FROM blueprint_external_alias p
          WHERE p.id = :id AND a.source_system = p.source_system
            AND LOWER(a.external_name) = LOWER(p.external_name)
            AND a.review_status = 'PENDING' AND (:published OR a.product_key = p.product_key)
          """,
      nativeQuery = true)
  int closeCandidate(UUID id, boolean published);

  /**
   * Publishes the authoritative mapping atomically for this source and spelling.
   *
   * @param id reviewed proposal
   * @param productKey approved product key
   * @param productName catalogue name of the approved product
   * @param outputItemId produced item, if the recipe links one
   */
  @Modifying
  @Query(
      value =
          """
          INSERT INTO blueprint_external_alias
            (id, source_system, external_name, product_key, product_name, output_item_id, review_status)
          SELECT gen_random_uuid(), source_system, external_name, :productKey, :productName, :outputItemId, 'GLOBAL'
          FROM blueprint_external_alias WHERE id = :id
          ON CONFLICT (source_system, LOWER(external_name)) WHERE review_status = 'GLOBAL'
          DO UPDATE SET product_key = EXCLUDED.product_key, product_name = EXCLUDED.product_name,
            output_item_id = EXCLUDED.output_item_id, created_by = NULL, note = NULL,
            version = blueprint_external_alias.version + 1, updated_at = CURRENT_TIMESTAMP
          """,
      nativeQuery = true)
  void publish(UUID id, String productKey, String productName, @Nullable UUID outputItemId);
}
