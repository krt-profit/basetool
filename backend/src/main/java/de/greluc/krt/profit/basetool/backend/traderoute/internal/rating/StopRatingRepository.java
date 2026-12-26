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

package de.greluc.krt.profit.basetool.backend.traderoute.internal.rating;

import de.greluc.krt.profit.basetool.backend.traderoute.api.RatingScale;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.UUID;
import org.jetbrains.annotations.Nullable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.NativeQuery;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/** The members' reports about stops. */
interface StopRatingRepository extends JpaRepository<StopRating, UUID> {

  /**
   * Stores a report. It replaces the member's report on the same object of the same day. What that
   * one counted at the last full hour stays beside the new value (REQ-TRADE-127).
   *
   * @param id the report's id
   * @param userId the member
   * @param scale the name of the scale
   * @param placeId the place, or {@code null}
   * @param terminalId the terminal, or {@code null}
   * @param commodityId the commodity, or {@code null}
   * @param side the name of the side, or {@code null}
   * @param rating the value
   * @param reportedAt the time of the report
   * @param reportDay its UTC calendar day
   * @param origin through which client it came
   * @param countedRating the value that counts until this one does, or {@code null}
   * @param countedAt the time of that value, or {@code null}
   * @param lastFullHour the time the current aggregates stand for
   */
  @Modifying(flushAutomatically = true)
  @Query(
      value =
          """
          INSERT INTO trade_route_stop_rating
            (id, user_id, scale, place_id, terminal_id, commodity_id, side, rating, reported_at,
             report_day, origin, counted_rating, counted_at)
          VALUES
            (:id, :userId, :scale, :placeId, :terminalId, :commodityId, :side, :rating,
             :reportedAt, :reportDay, :origin, :countedRating, :countedAt)
          ON CONFLICT (user_id, rated_object, report_day) DO UPDATE
            SET id = excluded.id, rating = excluded.rating, reported_at = excluded.reported_at,
                origin = excluded.origin,
                (counted_rating, counted_at) =
                  (SELECT counted.rating, counted.at
                     FROM (VALUES
                       (trade_route_stop_rating.rating,
                        CASE WHEN trade_route_stop_rating.reported_at <= :lastFullHour
                             THEN trade_route_stop_rating.reported_at END),
                       (trade_route_stop_rating.counted_rating, trade_route_stop_rating.counted_at),
                       (excluded.counted_rating, excluded.counted_at)
                     ) AS counted(rating, at)
                    WHERE counted.at IS NOT NULL
                    ORDER BY counted.at DESC
                    LIMIT 1)
          """,
      nativeQuery = true)
  void report(
      @Param("id") UUID id,
      @Param("userId") UUID userId,
      @Param("scale") String scale,
      @Param("placeId") @Nullable UUID placeId,
      @Param("terminalId") @Nullable UUID terminalId,
      @Param("commodityId") @Nullable UUID commodityId,
      @Param("side") @Nullable String side,
      @Param("rating") int rating,
      @Param("reportedAt") Instant reportedAt,
      @Param("reportDay") LocalDate reportDay,
      @Param("origin") String origin,
      @Param("countedRating") @Nullable Integer countedRating,
      @Param("countedAt") @Nullable Instant countedAt,
      @Param("lastFullHour") Instant lastFullHour);

  /**
   * Finds every member's reports with a value of up to a time in a fixed order.
   *
   * @param until the latest time of the value
   * @return the reports
   */
  @Query(
      """
      SELECT r FROM StopRating r WHERE r.reportedAt <= :until OR r.countedAt <= :until
      ORDER BY r.userId, r.reportedAt, r.id
      """)
  List<StopRating> findReported(@Param("until") Instant until);

  /**
   * Counts the members with a counting report on each object of some places and terminals.
   *
   * @param placeIds the starmap objects of the places
   * @param terminalIds the terminals
   * @param dangerFrom the earliest time a report on danger counts from
   * @param bugsFrom the earliest time a report on bugs counts from
   * @param availabilityFrom the earliest time a report on availability counts from
   * @return the objects somebody reports on
   */
  @Query(
      """
      SELECT new de.greluc.krt.profit.basetool.backend.traderoute.internal.rating.RatingMemberCount(
        r.scale, r.placeId, r.terminalId, r.commodityId, r.side, COUNT(DISTINCT r.userId))
      FROM StopRating r
      WHERE (r.placeId IN :placeIds OR r.terminalId IN :terminalIds)
        AND ((r.scale = RatingScale.DANGER AND r.reportedAt >= :dangerFrom)
          OR (r.scale = RatingScale.BUGS AND r.reportedAt >= :bugsFrom)
          OR (r.scale = RatingScale.AVAILABILITY AND r.reportedAt >= :availabilityFrom))
      GROUP BY r.scale, r.placeId, r.terminalId, r.commodityId, r.side
      """)
  List<RatingMemberCount> countMembers(
      @Param("placeIds") Collection<UUID> placeIds,
      @Param("terminalIds") Collection<UUID> terminalIds,
      @Param("dangerFrom") Instant dangerFrom,
      @Param("bugsFrom") Instant bugsFrom,
      @Param("availabilityFrom") Instant availabilityFrom);

  /**
   * Finds a member's own reports.
   *
   * @param userId the member
   * @return the reports, the newest first
   */
  List<StopRating> findByUserIdOrderByReportedAtDescIdAsc(UUID userId);

  /**
   * Finds the reports about some places.
   *
   * @param placeIds the starmap objects of the places
   * @return the reports, the oldest first
   */
  List<StopRating> findByPlaceIdInOrderByReportedAtAscIdAsc(Collection<UUID> placeIds);

  /**
   * Deletes one report of a member.
   *
   * @param id the report
   * @param userId the member
   * @return {@code 1} when it was there, {@code 0} otherwise
   */
  @Modifying
  @Query("DELETE FROM StopRating r WHERE r.id = :id AND r.userId = :userId")
  int deleteOwn(@Param("id") UUID id, @Param("userId") UUID userId);

  /**
   * Deletes the reports of some scales made before a time.
   *
   * @param scales the scales
   * @param before the time
   * @return how many were deleted
   */
  @Modifying
  @Query("DELETE FROM StopRating r WHERE r.scale IN :scales AND r.reportedAt < :before")
  int deleteReportedBefore(
      @Param("scales") Collection<RatingScale> scales, @Param("before") Instant before);

  /**
   * Deletes every report about one object and names whose they were in the same statement.
   *
   * @param scale the name of the scale
   * @param placeId the place, or {@code null}
   * @param terminalId the terminal, or {@code null}
   * @param commodityId the commodity, or {@code null}
   * @param side the name of the side, or {@code null}
   * @return the member of each deleted report, once per report
   */
  @NativeQuery(
      """
      WITH deleted AS (
        DELETE FROM trade_route_stop_rating
        WHERE scale = :scale
          AND place_id IS NOT DISTINCT FROM CAST(:placeId AS uuid)
          AND terminal_id IS NOT DISTINCT FROM CAST(:terminalId AS uuid)
          AND commodity_id IS NOT DISTINCT FROM CAST(:commodityId AS uuid)
          AND side IS NOT DISTINCT FROM CAST(:side AS varchar)
        RETURNING user_id)
      SELECT user_id FROM deleted
      """)
  List<UUID> deleteAbout(
      @Param("scale") String scale,
      @Param("placeId") @Nullable UUID placeId,
      @Param("terminalId") @Nullable UUID terminalId,
      @Param("commodityId") @Nullable UUID commodityId,
      @Param("side") @Nullable String side);
}
