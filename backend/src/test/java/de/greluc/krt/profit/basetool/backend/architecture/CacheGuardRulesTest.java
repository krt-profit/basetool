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

package de.greluc.krt.profit.basetool.backend.architecture;

import static org.assertj.core.api.Assertions.assertThat;

import com.tngtech.archunit.core.domain.JavaClasses;
import com.tngtech.archunit.core.domain.JavaMethod;
import com.tngtech.archunit.core.importer.ClassFileImporter;
import de.greluc.krt.profit.basetool.backend.architecture.fixture.CacheGuardFixtures;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.CatalogueChange;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.CatalogueLiveSync;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.P4kCatalogueChange;
import java.util.Set;
import java.util.TreeSet;
import java.util.function.Predicate;
import java.util.stream.Collectors;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.cache.annotation.CacheEvict;
import org.springframework.cache.annotation.CachePut;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.cache.annotation.Caching;

/**
 * Cache annotations stay inside the eviction guard, and nobody is told about a catalogue change
 * whose cache is still full (REQ-DATA-011).
 *
 * <p>Both rules are proven able to fail on {@link CacheGuardFixtures}.
 */
class CacheGuardRulesTest {

  private static final JavaClasses PRODUCTION = ModuleSubjects.importBackendMainClasses();

  private static final JavaClasses FIXTURES =
      new ClassFileImporter().importClasses(CacheGuardFixtures.class.getDeclaredClasses());

  /** The types whose every method announces the catalogue room. */
  private static final Set<Class<?>> ANNOUNCERS =
      Set.of(CatalogueChange.class, CatalogueLiveSync.class, P4kCatalogueChange.class);

  @Test
  @DisplayName("no method stores a value past the eviction guard")
  void noMethodStoresPastTheGuard() {
    assertThat(methods(PRODUCTION, CacheGuardRulesTest::storesPastTheGuard))
        .as("@Cacheable(sync = true) and @CachePut, which EvictionGuardedCacheResolver refuses")
        .isEmpty();
  }

  @Test
  @DisplayName("no @CacheEvict method announces the catalogue")
  void noEvictingMethodAnnouncesTheCatalogue() {
    assertThat(methods(PRODUCTION, CacheGuardRulesTest::evicts))
        .as("@CacheEvict methods (an emptied selection would pass vacuously)")
        .isNotEmpty();
    assertThat(methods(PRODUCTION, m -> evicts(m) && announcesTheCatalogue(m)))
        .as(
            """
            @CacheEvict methods that announce the catalogue. The annotation evicts after the \
            transaction, the announcement goes out at its commit, and whoever reads because of it \
            gets the old catalogue. Drop the annotation and call CatalogueChange instead.\
            """)
        .isEmpty();
  }

  @Test
  @DisplayName("proof: planted unguarded stores are reported")
  void plantedUnguardedStoresAreReported() {
    assertThat(methods(FIXTURES, CacheGuardRulesTest::storesPastTheGuard))
        .containsExactly("PlantedUnguardedStores#put", "PlantedUnguardedStores#readSynchronized");
  }

  @Test
  @DisplayName("proof: planted early announcements are reported")
  void plantedEarlyAnnouncementsAreReported() {
    assertThat(methods(FIXTURES, m -> evicts(m) && announcesTheCatalogue(m)))
        .containsExactly("PlantedEarlyAnnouncer#evictOne", "PlantedEarlyAnnouncer#evictSeveral");
  }

  private static Set<String> methods(JavaClasses classes, Predicate<JavaMethod> selection) {
    return classes.stream()
        .flatMap(c -> c.getMethods().stream())
        .filter(selection)
        .map(m -> m.getOwner().getSimpleName() + "#" + m.getName())
        .collect(Collectors.toCollection(TreeSet::new));
  }

  private static boolean storesPastTheGuard(JavaMethod method) {
    return method.isMetaAnnotatedWith(CachePut.class)
        || method.tryGetAnnotationOfType(Cacheable.class).map(Cacheable::sync).orElse(false);
  }

  private static boolean evicts(JavaMethod method) {
    return method.isMetaAnnotatedWith(CacheEvict.class)
        || method.isMetaAnnotatedWith(Caching.class);
  }

  private static boolean announcesTheCatalogue(JavaMethod method) {
    return method.getMethodCallsFromSelf().stream()
        .anyMatch(call -> ANNOUNCERS.stream().anyMatch(call.getTargetOwner()::isEquivalentTo));
  }
}
