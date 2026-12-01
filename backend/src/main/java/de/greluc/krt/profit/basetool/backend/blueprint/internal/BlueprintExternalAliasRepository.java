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
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.jetbrains.annotations.Nullable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

/**
 * Spring Data repository for {@link BlueprintExternalAlias}. Read/write goes through the service
 * layer (no direct controller injection — pinned by the {@code
 * controllerLayerShouldNotDependOnRepositoryLayer} ArchUnit rule).
 */
@Repository
public interface BlueprintExternalAliasRepository
    extends JpaRepository<BlueprintExternalAlias, UUID> {

  /**
   * Looks up a member's personal choice, falling back to the global default.
   *
   * @param sourceSystem source catalogue
   * @param externalName original spelling
   * @param owner member account, or null for a global-only lookup
   * @return the highest-priority visible mapping
   */
  @Query(
      """
      select a from BlueprintExternalAlias a where a.sourceSystem = :sourceSystem
      and lower(a.externalName) = lower(:externalName)
      and (a.reviewStatus = GLOBAL or a.createdBy = :owner)
      order by case when a.reviewStatus = GLOBAL then 1 else 0 end limit 1
      """)
  Optional<BlueprintExternalAlias> findVisible(
      BlueprintExternalAliasSource sourceSystem, String externalName, @Nullable String owner);

  /**
   * Stores a member's manual choice and reopens its proposal when the chosen product changes.
   *
   * @param source source catalogue code
   * @param externalName external spelling
   * @param owner account whose imports use this choice
   * @param submitter account making the choice
   * @param key chosen product key
   * @param name chosen catalogue name
   * @param itemId produced item, if available
   * @return one when a personal choice was created or changed
   */
  @Modifying
  @Query(
      value =
          """
          INSERT INTO blueprint_external_alias
            (id, source_system, external_name, product_key, product_name, output_item_id, created_by, submitted_by, review_status)
          VALUES (gen_random_uuid(), :source, :externalName, :key, :name, :itemId, :owner, :submitter, 'PENDING')
          ON CONFLICT (source_system, LOWER(external_name), created_by) WHERE review_status <> 'GLOBAL'
          DO UPDATE SET product_key = EXCLUDED.product_key, product_name = EXCLUDED.product_name,
            output_item_id = EXCLUDED.output_item_id, submitted_by = EXCLUDED.submitted_by, review_status = 'PENDING',
            version = blueprint_external_alias.version + 1, updated_at = CURRENT_TIMESTAMP
          WHERE blueprint_external_alias.product_key <> EXCLUDED.product_key
          """,
      nativeQuery = true)
  int propose(
      String source,
      String externalName,
      String owner,
      UUID submitter,
      String key,
      String name,
      @Nullable UUID itemId);

  /**
   * Returns every product key an alias points at.
   *
   * @return the distinct {@code product_key} values; never {@code null}
   */
  @Query("SELECT DISTINCT a.productKey FROM BlueprintExternalAlias a")
  Set<String> findAllDistinctProductKeys();

  /**
   * Returns the aliases of one product.
   *
   * @param productKey the product key
   * @return the aliases
   */
  List<BlueprintExternalAlias> findAllByProductKey(String productKey);

  /**
   * Drops the source account's spellings for which the target already has a personal choice.
   *
   * @param source source account
   * @param target surviving account
   * @return the number of duplicate choices removed
   */
  @Modifying
  @Query(
      value =
          """
          DELETE FROM blueprint_external_alias s WHERE s.created_by = :source AND EXISTS (
            SELECT 1 FROM blueprint_external_alias t WHERE t.created_by = :target
            AND s.source_system = t.source_system AND LOWER(s.external_name) = LOWER(t.external_name))
          """,
      nativeQuery = true)
  int dropDuplicateChoices(String source, String target);

  /**
   * Transfers the source account's remaining choices to the survivor.
   *
   * @param source source account
   * @param target surviving account
   * @return the number of choices moved
   */
  @Modifying
  @Query(
      value =
          """
          UPDATE blueprint_external_alias SET created_by = :target,
            version = version + 1, updated_at = CURRENT_TIMESTAMP WHERE created_by = :source
          """,
      nativeQuery = true)
  int transferChoices(String source, String target);

  /**
   * Counts proposals awaiting a catalogue decision.
   *
   * @return the pending proposal count
   */
  @Query("SELECT COUNT(a) FROM BlueprintExternalAlias a WHERE a.reviewStatus = PENDING")
  long countPendingReviews();

  /**
   * Removes the submitter from surviving choices and invalidates their displayed versions.
   *
   * @param submitter departing account
   * @return the number of choices unlinked
   */
  @Modifying
  @Query(
      """
      UPDATE BlueprintExternalAlias a SET a.submittedBy = null, a.version = a.version + 1
      WHERE a.submittedBy = :submitter
      """)
  int unlinkSubmitter(UUID submitter);

  /**
   * Deletes a departing member's private import choices.
   *
   * @param author the departing member's {@code app_user.id} as stored in {@code created_by}
   * @return the number of deleted choices
   */
  @Modifying
  @Query(
      "DELETE FROM BlueprintExternalAlias a WHERE a.createdBy = :author AND a.reviewStatus <>"
          + " GLOBAL")
  int deletePersonalAliases(@Param("author") String author);
}
