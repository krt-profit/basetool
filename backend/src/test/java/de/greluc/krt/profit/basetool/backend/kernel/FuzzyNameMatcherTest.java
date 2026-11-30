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

package de.greluc.krt.profit.basetool.backend.kernel;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.greluc.krt.profit.basetool.backend.kernel.FuzzyNameMatcher.Scored;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.Set;
import java.util.function.Function;
import org.junit.jupiter.api.Test;

/** Unit tests for {@link FuzzyNameMatcher}. */
class FuzzyNameMatcherTest {

  private final FuzzyNameMatcher matcher = new FuzzyNameMatcher();

  private List<Scored<String>> top(String query, List<String> keys, int limit, double threshold) {
    return matcher.topMatches(
        query, keys, Function.identity(), Comparator.naturalOrder(), limit, threshold);
  }

  @Test
  void topMatches_ranksClosestKeyFirst() {
    List<Scored<String>> out =
        top(
            "calico legs tacticl",
            List.of("calico legs tactical", "calico legs", "arclight pistol"),
            5,
            0.5);

    assertFalse(out.isEmpty());
    assertEquals("calico legs tactical", out.get(0).candidate());
    for (int i = 1; i < out.size(); i++) {
      assertTrue(out.get(i - 1).score() >= out.get(i).score());
    }
  }

  @Test
  void topMatches_tokenReorderMatchesViaJaccard() {
    List<Scored<String>> out = top("calico legs tactical", List.of("tactical calico legs"), 5, 0.5);

    assertEquals(1, out.size());
    assertEquals(1.0, out.get(0).score());
  }

  @Test
  void topMatches_stillCatchesAGermanCapacitySuffixTheV228SeedDidNotCover() {
    List<Scored<String>> out =
        top(
            "s71 rifle magazine (30 schuss)",
            List.of("s71 rifle magazine (30 cap)", "s71 rifle", "arclight pistol battery (30 cap)"),
            5,
            0.5);

    assertFalse(out.isEmpty());
    assertEquals("s71 rifle magazine (30 cap)", out.get(0).candidate());
    assertTrue(out.get(0).score() > 0.7);
  }

  @Test
  void topMatches_dropsCandidatesBelowThreshold() {
    assertTrue(top("medical gown", List.of("arclight pistol"), 5, 0.5).isEmpty());
  }

  @Test
  void topMatches_capsAtLimit() {
    List<Scored<String>> out =
        top(
            "calico legs",
            List.of("calico legs a", "calico legs b", "calico legs c", "calico legs d"),
            2,
            0.5);

    assertEquals(2, out.size());
  }

  @Test
  void topMatches_breaksEqualScoresByTheTieBreak() {
    List<Scored<String>> out =
        top("calico legs", List.of("calico legs b", "calico legs a"), 5, 0.5);

    assertEquals(
        List.of("calico legs a", "calico legs b"), out.stream().map(Scored::candidate).toList());
  }

  @Test
  void topMatches_emptyQueryOrNonPositiveLimitYieldsEmpty() {
    List<String> keys = List.of("calico legs");

    assertTrue(top("", keys, 5, 0.5).isEmpty());
    assertTrue(top("calico legs", keys, 0, 0.5).isEmpty());
  }

  @Test
  void topMatches_scoresAKeyOfVeryDifferentLengthByItsTokens() {
    List<Scored<String>> out = top("cirrus", List.of("cirrus helmet"), 5, 0.5);

    assertEquals(List.of(new Scored<>("cirrus helmet", 0.5)), out);
  }

  @Test
  void topMatches_keepsTheEditDistanceWhereItBeatsTheTokens() {
    List<Scored<String>> out = top("calico legs tacticl", List.of("calico legs tactical"), 5, 0.5);

    assertEquals(List.of(new Scored<>("calico legs tactical", 0.95)), out);
  }

  /**
   * The length ceiling only skips edit distances that cannot change the outcome: every query of a
   * generated corpus ranks exactly as a scorer that always computes the full edit distance.
   */
  @Test
  void topMatches_ranksExactlyAsTheUnboundedScore() {
    List<String> tokens =
        List.of("cirrus", "helmet", "arms", "legs", "core", "heavy", "lynx", "a", "calico", "tac");
    List<String> queries = new ArrayList<>();
    List<String> keys = new ArrayList<>();
    for (String first : tokens) {
      queries.add(first);
      for (String second : tokens) {
        queries.add(first + " " + second);
        for (String third : tokens) {
          keys.add(first + " " + second + " " + third);
        }
      }
    }
    keys.addAll(queries);
    queries.addAll(List.of("calico legs tacticl", "cirus helmet", "lynx arms (core)", "x"));

    for (String query : queries) {
      for (double threshold : new double[] {0.3, 0.5, 0.8}) {
        assertEquals(
            reference(query, keys, threshold),
            top(query, keys, keys.size(), threshold),
            () -> "query '" + query + "' at threshold " + threshold);
      }
    }
  }

  /**
   * Ranks {@code keys} for {@code query} with the full edit distance on every key, the reference
   * the matcher must reproduce.
   *
   * @param query the normalized query
   * @param keys the candidate keys
   * @param threshold the minimum score
   * @return the keys reaching the threshold, highest rounded score first, ties in natural order
   */
  private static List<Scored<String>> reference(String query, List<String> keys, double threshold) {
    Set<String> queryTokens = Set.copyOf(Arrays.asList(query.split(" ")));
    List<Scored<String>> scored = new ArrayList<>();
    for (String key : keys) {
      Set<String> keyTokens = Set.copyOf(Arrays.asList(key.split(" ")));
      long shared = queryTokens.stream().filter(keyTokens::contains).count();
      double jaccard = (double) shared / (queryTokens.size() + keyTokens.size() - shared);
      int longest = Math.max(query.length(), key.length());
      double ratio = 1.0 - (double) editDistance(query, key) / longest;
      double score = Math.max(ratio, jaccard);
      if (score >= threshold) {
        scored.add(new Scored<>(key, Math.round(score * 1000.0) / 1000.0));
      }
    }
    scored.sort(
        Comparator.comparingDouble((Scored<String> s) -> s.score())
            .reversed()
            .thenComparing(Scored::candidate));
    return scored;
  }

  /**
   * Computes the unit-cost edit distance over the full matrix.
   *
   * @param a the first string
   * @param b the second string
   * @return the number of single-character edits turning {@code a} into {@code b}
   */
  private static int editDistance(String a, String b) {
    int[][] d = new int[a.length() + 1][b.length() + 1];
    for (int i = 0; i <= a.length(); i++) {
      for (int j = 0; j <= b.length(); j++) {
        if (i == 0 || j == 0) {
          d[i][j] = i + j;
        } else {
          int cost = a.charAt(i - 1) == b.charAt(j - 1) ? 0 : 1;
          d[i][j] = Math.min(Math.min(d[i - 1][j] + 1, d[i][j - 1] + 1), d[i - 1][j - 1] + cost);
        }
      }
    }
    return d[a.length()][b.length()];
  }
}
