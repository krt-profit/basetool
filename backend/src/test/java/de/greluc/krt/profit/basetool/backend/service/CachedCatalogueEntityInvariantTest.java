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

import static org.assertj.core.api.Assertions.assertThat;

import com.github.benmanes.caffeine.cache.Caffeine;
import de.greluc.krt.profit.basetool.backend.architecture.fixture.CachedEntityFixtures;
import de.greluc.krt.profit.basetool.backend.architecture.fixture.CachedEntityFixtures.PlantedCityCommands;
import de.greluc.krt.profit.basetool.backend.architecture.fixture.CachedEntityFixtures.PlantedCityQueries;
import de.greluc.krt.profit.basetool.backend.architecture.fixture.CachedEntityFixtures.PlantedModuleCache;
import de.greluc.krt.profit.basetool.backend.catalogue.api.City;
import de.greluc.krt.profit.basetool.backend.catalogue.api.CityRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.api.FrequencyType;
import de.greluc.krt.profit.basetool.backend.catalogue.api.JobType;
import de.greluc.krt.profit.basetool.backend.catalogue.api.JobTypeArchetype;
import de.greluc.krt.profit.basetool.backend.catalogue.api.JobTypeDto;
import de.greluc.krt.profit.basetool.backend.catalogue.api.Location;
import de.greluc.krt.profit.basetool.backend.catalogue.api.LocationDto;
import de.greluc.krt.profit.basetool.backend.catalogue.api.Manufacturer;
import de.greluc.krt.profit.basetool.backend.catalogue.api.Material;
import de.greluc.krt.profit.basetool.backend.catalogue.api.MaterialType;
import de.greluc.krt.profit.basetool.backend.catalogue.api.QuantityType;
import de.greluc.krt.profit.basetool.backend.catalogue.api.RefiningMethod;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipType;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipTypeRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.api.Terminal;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.CityService;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.FrequencyTypeService;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.JobTypeService;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.LocationService;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.ManufacturerRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.ManufacturerService;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.MaterialCreateDto;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.MaterialP4kOverride;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.MaterialService;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.Outpost;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.OutpostRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.OutpostService;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.Poi;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.PoiRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.PoiService;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.RefiningMethodService;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.ShipTypeService;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.StarSystem;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.StarSystemService;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.TerminalRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.TerminalService;
import de.greluc.krt.profit.basetool.backend.identity.api.Role;
import de.greluc.krt.profit.basetool.backend.identity.api.RoleRepository;
import de.greluc.krt.profit.basetool.backend.identity.internal.RoleService;
import de.greluc.krt.profit.basetool.backend.kernel.AbstractEntity;
import de.greluc.krt.profit.basetool.backend.orgunit.api.Squadron;
import de.greluc.krt.profit.basetool.backend.orgunit.api.SquadronDto;
import de.greluc.krt.profit.basetool.backend.orgunit.api.SquadronService;
import de.greluc.krt.profit.basetool.backend.support.TestPlaces;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.lang.reflect.RecordComponent;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Deque;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.UUID;
import java.util.function.Supplier;
import javax.sql.DataSource;
import lombok.RequiredArgsConstructor;
import org.hibernate.Hibernate;
import org.hibernate.proxy.HibernateProxy;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.cache.CacheManager;
import org.springframework.cache.annotation.CacheEvict;
import org.springframework.cache.annotation.CachePut;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.cache.annotation.Caching;
import org.springframework.cache.caffeine.CaffeineCacheManager;
import org.springframework.context.ApplicationContext;
import org.springframework.context.annotation.Bean;
import org.springframework.core.annotation.AnnotatedElementUtils;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.repository.CrudRepository;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.util.ClassUtils;

/**
 * Holds the cached-instance invariant of REQ-DATA-022 for every service with a {@code @Cacheable}
 * method: no mutator edits an instance a cache has handed out, whether the cache holds a read model
 * or an entity.
 *
 * <p>Each case reads through the cache proxy, runs one mutator through its proxy, and compares
 * every field of every instance the read returned. The test runs without a surrounding transaction,
 * so the cached instances are detached exactly as in production. The case list must name every
 * mutating method of those services, so a new mutator without a case fails. The harness is proven
 * able to fail on the planted split of {@code CachedEntityFixtures}.
 */
@SpringBootTest
class CachedCatalogueEntityInvariantTest {

  private static final Pageable ALL = PageRequest.of(0, 500);

  private static final String BACKEND_ROOT = "de.greluc.krt.profit.basetool.backend";

  private static final Set<Class<?>> PLANTED_SPLIT =
      Set.of(PlantedCityQueries.class, PlantedCityCommands.class);

  /** Declares the planted query/command split as beans of this test's context only. */
  @TestConfiguration
  static class PlantedSplit {

    /**
     * The cached query half.
     *
     * @param cityRepository the repository behind the cache
     * @return the bean
     */
    @Bean
    PlantedCityQueries plantedCityQueries(CityRepository cityRepository) {
      return new PlantedCityQueries(cityRepository);
    }

    /**
     * The command half that edits the cached instance.
     *
     * @param queries the cached query half
     * @param cityRepository the repository the command saves through
     * @return the bean
     */
    @Bean
    PlantedCityCommands plantedCityCommands(
        PlantedCityQueries queries, CityRepository cityRepository) {
      return new PlantedCityCommands(queries, cityRepository);
    }
  }

  /**
   * One mutator under test.
   *
   * @param read the cached read whose instances must survive
   * @param mutation the mutator call
   */
  private record Case(@NotNull Supplier<?> read, @NotNull Runnable mutation) {}

  @Autowired private ApplicationContext context;
  @Autowired private CacheManager cacheManager;
  @Autowired private DataSource dataSource;
  @Autowired private PlatformTransactionManager transactionManager;
  @Autowired private CityService cityService;
  @Autowired private FrequencyTypeService frequencyTypeService;
  @Autowired private JobTypeService jobTypeService;
  @Autowired private LocationService locationService;
  @Autowired private ManufacturerService manufacturerService;
  @Autowired private OutpostService outpostService;
  @Autowired private PoiService poiService;
  @Autowired private MaterialService materialService;
  @Autowired private RefiningMethodService refiningMethodService;
  @Autowired private RoleService roleService;
  @Autowired private ShipTypeService shipTypeService;
  @Autowired private SquadronService squadronService;
  @Autowired private StarSystemService starSystemService;
  @Autowired private TerminalService terminalService;
  @Autowired private CityRepository cityRepository;
  @Autowired private OutpostRepository outpostRepository;
  @Autowired private PoiRepository poiRepository;
  @Autowired private TerminalRepository terminalRepository;
  @Autowired private ManufacturerRepository manufacturerRepository;
  @Autowired private ShipTypeRepository shipTypeRepository;
  @Autowired private RoleRepository roleRepository;
  @Autowired private PlantedCityQueries plantedCityQueries;
  @Autowired private PlantedCityCommands plantedCityCommands;

  private final Deque<Runnable> cleanup = new ArrayDeque<>();

  private final String tag = UUID.randomUUID().toString().substring(0, 8);

  private final Instant startedAt = Instant.now();

  @AfterEach
  void removeFixtures() {
    while (!cleanup.isEmpty()) {
      cleanup.pop().run();
    }
    new JdbcTemplate(dataSource)
        .update(
            """
            DELETE FROM audit_event WHERE actor_user_id IS NULL AND occurred_at >= ?
              AND event_type IN ('REFINERY_METHOD_CREATED', 'REFINERY_METHOD_UPDATED',
                                 'REFINERY_METHOD_DELETED', 'ROLE_PERMISSIONS_CHANGED',
                                 'ROLE_DESCRIPTION_CHANGED')
            """,
            Timestamp.from(startedAt));
    clearCaches();
  }

  @Test
  @DisplayName("no mutator of a cached service edits an instance the cache handed out")
  void noMutatorEditsACachedInstance() {
    Map<String, Supplier<Case>> cases = cases();
    assertThat(new TreeSet<>(cases.keySet()))
        .as(
            """
            Mutating methods of services with a @Cacheable method, against the cases of this \
            test. Add a case for every new mutator: read through the cache, then mutate.\
            """)
        .isEqualTo(mutatorsOfCachedServices());

    Map<String, List<String>> violations = new TreeMap<>();
    cases.forEach((name, setup) -> {
      List<String> changes = changesMadeBy(setup.get());
      if (!changes.isEmpty()) {
        violations.put(name, changes);
      }
    });
    assertThat(violations)
        .as(
            """
            Mutators that edited an instance a cache had handed out. Every reader shares that \
            instance, and a failed write leaves it edited in the cache. Load the entity from the \
            repository inside the write, never through a cached getter of another bean.\
            """)
        .isEmpty();
  }

  @Test
  @DisplayName("proof: a cached service outside the service package is selected")
  void aCachedServiceOutsideTheServicePackageIsSelected() {
    assertThat(isCachedService(PlantedModuleCache.class)).isTrue();
    assertThat(isCachedService(CityService.class)).isTrue();
    assertThat(isCachedService(PlantedCityQueries.class)).isFalse();
    assertThat(isCachedService(Object.class)).isFalse();
  }

  @Test
  @DisplayName("proof: a command editing another bean's cached instance is reported")
  void aPlantedSplitEditingTheCachedInstanceIsReported() {
    CaffeineCacheManager manager = (CaffeineCacheManager) cacheManager;
    manager.registerCustomCache(
        CachedEntityFixtures.PLANTED_CITY_CACHE, Caffeine.newBuilder().maximumSize(1).build());
    try {
      City city = new City();
      city.setName("G19 planted " + tag);
      city.setHasLoadingDock(false);
      UUID id = track(cityRepository, cityRepository.save(city)).getId();

      List<String> changes =
          changesMadeBy(
              new Case(
                  () -> {
                    City cached = plantedCityQueries.find(id);
                    assertThat(plantedCityQueries.find(id)).isSameAs(cached);
                    return cached;
                  },
                  () -> plantedCityCommands.toggleLoadingDock(id)));

      assertThat(changes).anySatisfy(change -> assertThat(change).contains("hasLoadingDock"));
    } finally {
      manager.removeCache(CachedEntityFixtures.PLANTED_CITY_CACHE);
    }
  }

  private Map<String, Supplier<Case>> cases() {
    Map<String, Supplier<Case>> cases = new LinkedHashMap<>();
    cases.put(
        "CityService#setLoadingDockOverride",
        () -> {
          UUID id = city();
          return new Case(
              () -> cityService.getCity(id), () -> cityService.setLoadingDockOverride(id, true));
        });
    cases.put(
        "CityService#clearLoadingDockOverride",
        () -> {
          UUID id = city();
          return new Case(
              () -> cityService.getCity(id), () -> cityService.clearLoadingDockOverride(id));
        });
    cases.put(
        "OutpostService#setLoadingDockOverride",
        () -> {
          UUID id = outpost();
          return new Case(
              () -> outpostService.getOutpost(id),
              () -> outpostService.setLoadingDockOverride(id, true));
        });
    cases.put(
        "OutpostService#clearLoadingDockOverride",
        () -> {
          UUID id = outpost();
          return new Case(
              () -> outpostService.getOutpost(id),
              () -> outpostService.clearLoadingDockOverride(id));
        });
    cases.put(
        "PoiService#setLoadingDockOverride",
        () -> {
          UUID id = poi();
          return new Case(
              () -> poiService.getPoi(id), () -> poiService.setLoadingDockOverride(id, true));
        });
    cases.put(
        "PoiService#clearLoadingDockOverride",
        () -> {
          UUID id = poi();
          return new Case(
              () -> poiService.getPoi(id), () -> poiService.clearLoadingDockOverride(id));
        });
    terminalCases(cases);
    cases.put(
        "ManufacturerService#updateManufacturerVisibility",
        () -> {
          UUID id = manufacturer();
          return new Case(
              () -> manufacturerService.getManufacturer(id),
              () -> manufacturerService.updateManufacturerVisibility(id, true));
        });
    cases.put(
        "ShipTypeService#updateShipTypeVisibility",
        () -> {
          UUID id = shipType();
          return new Case(
              () -> shipTypeService.getShipType(id),
              () -> shipTypeService.updateShipTypeVisibility(id, true));
        });
    frequencyTypeCases(cases);
    jobTypeCases(cases);
    locationCases(cases);
    materialCases(cases);
    refiningMethodCases(cases);
    roleCases(cases);
    squadronCases(cases);
    starSystemCases(cases);
    return cases;
  }

  private void terminalCases(Map<String, Supplier<Case>> cases) {
    cases.put(
        "TerminalService#updateTerminalVisibility",
        () -> {
          UUID id = terminal();
          return new Case(
              () -> terminalService.getTerminal(id),
              () -> terminalService.updateTerminalVisibility(id, true));
        });
    cases.put(
        "TerminalService#setLoadingDockOverride",
        () -> {
          UUID id = terminal();
          return new Case(
              () -> terminalService.getTerminal(id),
              () -> terminalService.setLoadingDockOverride(id, true));
        });
    cases.put(
        "TerminalService#clearLoadingDockOverride",
        () -> {
          UUID id = terminal();
          return new Case(
              () -> terminalService.getTerminal(id),
              () -> terminalService.clearLoadingDockOverride(id));
        });
    cases.put(
        "TerminalService#setAutoLoadOverride",
        () -> {
          UUID id = terminal();
          return new Case(
              () -> terminalService.getTerminal(id),
              () -> terminalService.setAutoLoadOverride(id, true));
        });
    cases.put(
        "TerminalService#clearAutoLoadOverride",
        () -> {
          UUID id = terminal();
          return new Case(
              () -> terminalService.getTerminal(id),
              () -> terminalService.clearAutoLoadOverride(id));
        });
  }

  private void frequencyTypeCases(Map<String, Supplier<Case>> cases) {
    cases.put(
        "FrequencyTypeService#createFrequencyType",
        () -> {
          frequencyType();
          return new Case(
              () -> frequencyTypeService.getAllFrequencyTypes(null, ALL),
              () -> trackFrequencyType(frequencyTypeService.createFrequencyType(newFrequency())));
        });
    cases.put(
        "FrequencyTypeService#updateFrequencyType",
        () -> {
          UUID id = frequencyType();
          FrequencyType details = newFrequency();
          details.setActive(false);
          return new Case(
              () -> frequencyTypeService.getFrequencyType(id),
              () -> frequencyTypeService.updateFrequencyType(id, details));
        });
    cases.put(
        "FrequencyTypeService#deleteFrequencyType",
        () -> {
          UUID id = frequencyType();
          return new Case(
              () -> frequencyTypeService.getFrequencyType(id),
              () -> frequencyTypeService.deleteFrequencyType(id));
        });
    cases.put(
        "FrequencyTypeService#activateFrequencyType",
        () -> {
          UUID id = frequencyType();
          return new Case(
              () -> frequencyTypeService.getFrequencyType(id),
              () -> frequencyTypeService.activateFrequencyType(id));
        });
    cases.put(
        "FrequencyTypeService#reorderFrequencyTypes",
        () -> {
          UUID first = frequencyType();
          UUID second = frequencyType();
          return new Case(
              () -> frequencyTypeService.getAllFrequencyTypes(null, ALL),
              () -> frequencyTypeService.reorderFrequencyTypes(List.of(second, first)));
        });
  }

  private void jobTypeCases(Map<String, Supplier<Case>> cases) {
    cases.put(
        "JobTypeService#createJobType",
        () -> {
          jobType();
          return new Case(
              () -> jobTypeService.getJobTypes(null),
              () -> trackJobType(jobTypeService.createJobType(newJobType())));
        });
    cases.put(
        "JobTypeService#updateJobType",
        () -> {
          UUID id = jobType();
          return new Case(
              () -> jobTypeService.getJobTypes(null),
              () ->
                  jobTypeService.updateJobType(
                      id,
                      new JobTypeDto(
                          id,
                          "G19 job renamed " + tag,
                          "changed",
                          JobTypeArchetype.CREW,
                          null,
                          true,
                          true,
                          false,
                          jobVersionOf(jobTypeService.getJobTypes(null), id))));
        });
    cases.put(
        "JobTypeService#deleteJobType",
        () -> {
          UUID id = jobType();
          return new Case(
              () -> jobTypeService.getJobTypes(null), () -> jobTypeService.deleteJobType(id));
        });
    cases.put(
        "JobTypeService#activateJobType",
        () -> {
          UUID id = jobType();
          return new Case(
              () -> jobTypeService.getJobTypes(JobTypeArchetype.CREW),
              () -> jobTypeService.activateJobType(id));
        });
  }

  private void locationCases(Map<String, Supplier<Case>> cases) {
    cases.put(
        "LocationService#createLocation",
        () -> {
          location();
          return new Case(
              () -> locationService.getAllLocations(ALL, true),
              () -> trackLocation(locationService.createLocation(newLocation())));
        });
    cases.put(
        "LocationService#updateLocation",
        () -> {
          UUID id = location();
          return new Case(
              () -> locationService.getLocation(id),
              () ->
                  locationService.updateLocation(
                      id,
                      new LocationDto(
                          id,
                          "G19 location renamed " + tag,
                          "changed",
                          true,
                          true,
                          locationService.getLocation(id).version(),
                          null,
                          null,
                          null)));
        });
    cases.put(
        "LocationService#deleteLocation",
        () -> {
          UUID id = location();
          return new Case(
              () -> locationService.getLocation(id), () -> locationService.deleteLocation(id));
        });
    cases.put(
        "LocationService#hidePlacesOnStarmapObject",
        () -> {
          Location place = newLocation();
          UUID node = place.getStarmapObjectId();
          UUID id = trackLocation(locationService.createLocation(place)).getId();
          return new Case(
              () -> locationService.getLocation(id),
              () ->
                  new TransactionTemplate(transactionManager)
                      .executeWithoutResult(_ -> locationService.hidePlacesOnStarmapObject(node)));
        });
  }

  private void materialCases(Map<String, Supplier<Case>> cases) {
    cases.put(
        "MaterialService#createMaterial",
        () -> {
          material();
          return new Case(
              () -> materialService.getAllMaterials(ALL),
              () -> trackMaterial(materialService.createMaterial(newMaterial())));
        });
    cases.put(
        "MaterialService#updateMaterial",
        () -> {
          UUID id = material();
          return new Case(
              () -> materialService.getMaterial(id),
              () -> {
                Material details = new Material();
                details.setName("G19 material renamed " + tag);
                details.setType(MaterialType.REFINED);
                details.setQuantityType(QuantityType.SCU);
                details.setDescription("changed");
                details.setIsManualRawMaterial(false);
                details.setIsJobOrder(true);
                details.setIsVisible(false);
                materialService.updateMaterial(id, details);
              });
        });
    cases.put(
        "MaterialService#releaseP4kOverride",
        () -> {
          UUID id = material();
          JdbcTemplate jdbc = new JdbcTemplate(dataSource);
          jdbc.update("UPDATE material SET resource_group_manual = TRUE WHERE id = ?", id);
          long version =
              jdbc.queryForObject("SELECT version FROM material WHERE id = ?", Long.class, id);
          return new Case(
              () -> materialService.getMaterial(id),
              () ->
                  materialService.releaseP4kOverride(
                      id, MaterialP4kOverride.RESOURCE_GROUP, version));
        });
    cases.put(
        "MaterialService#deleteMaterial",
        () -> {
          UUID id = material();
          return new Case(
              () -> materialService.getMaterial(id), () -> materialService.deleteMaterial(id));
        });
  }

  private void refiningMethodCases(Map<String, Supplier<Case>> cases) {
    cases.put(
        "RefiningMethodService#createRefiningMethod",
        () -> {
          refiningMethod();
          return new Case(
              () -> refiningMethodService.getAllRefiningMethods(ALL),
              () ->
                  trackRefiningMethod(
                      refiningMethodService.createRefiningMethod(newRefiningMethod())));
        });
    cases.put(
        "RefiningMethodService#updateRefiningMethod",
        () -> {
          UUID id = refiningMethod();
          return new Case(
              () -> refiningMethodService.getRefiningMethod(id),
              () -> refiningMethodService.updateRefiningMethod(id, newRefiningMethod()));
        });
    cases.put(
        "RefiningMethodService#deleteRefiningMethod",
        () -> {
          UUID id = refiningMethod();
          return new Case(
              () -> refiningMethodService.getRefiningMethod(id),
              () -> refiningMethodService.deleteRefiningMethod(id));
        });
  }

  private void roleCases(Map<String, Supplier<Case>> cases) {
    cases.put(
        "RoleService#updatePermissions",
        () -> {
          String name = role();
          return new Case(
              () -> roleService.getAllRoles(ALL),
              () ->
                  roleService.updatePermissions(
                      name,
                      new HashSet<>(
                          Set.of(
                              de.greluc.krt.profit.basetool.backend.kernel.Permissions
                                  .HANGAR_READ)),
                      0L));
        });
    cases.put(
        "RoleService#updateRoleDescription",
        () -> {
          String name = role();
          return new Case(
              () -> roleService.getAllRoles(ALL),
              () -> roleService.updateRoleDescription(name, "changed", 0L));
        });
  }

  private void squadronCases(Map<String, Supplier<Case>> cases) {
    cases.put(
        "SquadronService#createSquadron",
        () -> {
          squadron();
          return new Case(
              () -> squadronService.getAllSquadrons(true),
              () -> trackSquadron(squadronService.createSquadron(newSquadron())));
        });
    cases.put(
        "SquadronService#updateSquadron",
        () -> {
          UUID id = squadron();
          return new Case(
              () -> squadronService.getAllSquadrons(true),
              () ->
                  squadronService.updateSquadron(
                      id,
                      new SquadronDto(
                          id,
                          "G19 squadron renamed " + tag,
                          "R" + tag.substring(0, 4),
                          "changed",
                          true,
                          squadronService.getAllSquadrons(true).stream()
                              .filter(squadron -> id.equals(squadron.id()))
                              .findFirst()
                              .orElseThrow()
                              .version())));
        });
    cases.put(
        "SquadronService#deleteSquadron",
        () -> {
          UUID id = squadron();
          return new Case(
              () -> squadronService.getAllSquadrons(true),
              () -> squadronService.deleteSquadron(id));
        });
    cases.put(
        "SquadronService#activateSquadron",
        () -> {
          UUID id = squadron();
          return new Case(
              () -> squadronService.getAllSquadrons(true),
              () -> squadronService.activateSquadron(id));
        });
  }

  private void starSystemCases(Map<String, Supplier<Case>> cases) {
    cases.put(
        "StarSystemService#createStarSystem",
        () -> {
          starSystem();
          return new Case(
              () -> starSystemService.getAllStarSystems(ALL),
              () -> trackStarSystem(starSystemService.createStarSystem(newStarSystem())));
        });
    cases.put(
        "StarSystemService#updateStarSystem",
        () -> {
          UUID id = starSystem();
          return new Case(
              () -> starSystemService.getStarSystem(id),
              () -> starSystemService.updateStarSystem(id, newStarSystem()));
        });
    cases.put(
        "StarSystemService#deleteStarSystem",
        () -> {
          UUID id = starSystem();
          return new Case(
              () -> starSystemService.getStarSystem(id),
              () -> starSystemService.deleteStarSystem(id));
        });
  }

  /**
   * Reads through the cache, runs the mutation, and lists every field of a returned instance that
   * changed, as {@code Type#id.field: before -> after}.
   *
   * @param testCase the read and the mutation
   * @return the changes; empty when the cached instances survived
   */
  private List<String> changesMadeBy(Case testCase) {
    clearCaches();
    Object cached = testCase.read().get();
    List<Object> instances = entitiesIn(cached);
    if (instances.isEmpty()) {
      return List.of("the cached read returned no entity to watch");
    }
    List<Map<String, Object>> before = instances.stream().map(this::state).toList();
    testCase.mutation().run();
    List<String> changes = new ArrayList<>();
    for (int i = 0; i < instances.size(); i++) {
      Map<String, Object> after = state(instances.get(i));
      Map<String, Object> was = before.get(i);
      String label = instances.get(i).getClass().getSimpleName() + "#" + idOf(instances.get(i));
      for (String field : was.keySet()) {
        if (!Objects.equals(was.get(field), after.get(field))) {
          changes.add(label + "." + field + ": " + was.get(field) + " -> " + after.get(field));
        }
      }
    }
    return changes;
  }

  private static List<Object> entitiesIn(Object cached) {
    List<Object> found = new ArrayList<>();
    if (cached instanceof Page<?> page) {
      page.getContent().forEach(e -> collect(e, found));
    } else if (cached instanceof Collection<?> collection) {
      collection.forEach(e -> collect(e, found));
    } else if (cached instanceof Optional<?> optional) {
      optional.ifPresent(e -> collect(e, found));
    } else {
      collect(cached, found);
    }
    return found;
  }

  private static void collect(Object candidate, List<Object> found) {
    if (candidate instanceof AbstractEntity<?> || candidate instanceof Record) {
      found.add(candidate);
    }
  }

  private Map<String, Object> state(Object entity) {
    Map<String, Object> state = new TreeMap<>();
    for (Class<?> c = entity.getClass(); c != null && c != Object.class; c = c.getSuperclass()) {
      for (Field field : c.getDeclaredFields()) {
        if (Modifier.isStatic(field.getModifiers()) || field.isSynthetic()) {
          continue;
        }
        field.setAccessible(true);
        try {
          state.put(c.getSimpleName() + "." + field.getName(), describe(field.get(entity)));
        } catch (IllegalAccessException e) {
          throw new IllegalStateException(field.toString(), e);
        }
      }
    }
    return state;
  }

  private static Object describe(Object value) {
    if (value == null) {
      return null;
    }
    if (!Hibernate.isInitialized(value)) {
      return "<not loaded>";
    }
    if (value instanceof HibernateProxy proxy) {
      return "proxy#" + proxy.getHibernateLazyInitializer().getIdentifier();
    }
    if (value instanceof AbstractEntity<?> entity) {
      return entity.getClass().getSimpleName() + "#" + entity.getId();
    }
    if (value instanceof Collection<?> collection) {
      return collection.stream().map(CachedCatalogueEntityInvariantTest::describe).toList();
    }
    if (value instanceof Map<?, ?> map) {
      Map<String, Object> described = new TreeMap<>();
      map.forEach((k, v) -> described.put(String.valueOf(k), describe(v)));
      return described;
    }
    return value;
  }

  private static Object idOf(Object watched) {
    if (watched instanceof AbstractEntity<?> entity) {
      return entity.getId();
    }
    for (RecordComponent component : watched.getClass().getRecordComponents()) {
      if ("id".equals(component.getName())) {
        try {
          return component.getAccessor().invoke(watched);
        } catch (ReflectiveOperationException e) {
          throw new IllegalStateException(component.toString(), e);
        }
      }
    }
    return "";
  }

  private static Long jobVersionOf(Collection<JobTypeDto> jobTypes, UUID id) {
    return jobTypes.stream()
        .filter(jobType -> id.equals(jobType.id()))
        .findFirst()
        .map(JobTypeDto::version)
        .orElseThrow();
  }

  private static Long versionOf(Collection<? extends AbstractEntity<UUID>> entities, UUID id) {
    return entities.stream()
        .filter(e -> id.equals(e.getId()))
        .findFirst()
        .map(AbstractEntity::getVersion)
        .orElseThrow();
  }

  private Set<String> mutatorsOfCachedServices() {
    Set<String> mutators = new TreeSet<>();
    for (String name : context.getBeanDefinitionNames()) {
      Class<?> type = context.getType(name);
      if (type == null) {
        continue;
      }
      Class<?> target = ClassUtils.getUserClass(type);
      if (!isCachedService(target)) {
        continue;
      }
      for (Method method : target.getDeclaredMethods()) {
        if (Modifier.isPublic(method.getModifiers()) && isMutator(method, target)) {
          mutators.add(target.getSimpleName() + "#" + method.getName());
        }
      }
    }
    return mutators;
  }

  /**
   * Whether a bean class is a cached service of the backend wherever its package lies: it is
   * declared below the backend root and has a {@code @Cacheable} method. The planted split is
   * excluded by class, so a module package that gains a cached service cannot fall out of the
   * selection.
   *
   * @param type the bean's user class
   * @return whether the case list must name its mutators
   */
  static boolean isCachedService(Class<?> type) {
    return type.getPackageName().startsWith(BACKEND_ROOT)
        && !PLANTED_SPLIT.contains(type)
        && hasCacheableMethod(type);
  }

  private static boolean hasCacheableMethod(Class<?> type) {
    for (Method method : type.getDeclaredMethods()) {
      if (AnnotatedElementUtils.hasAnnotation(method, Cacheable.class)) {
        return true;
      }
    }
    return false;
  }

  private static boolean isMutator(Method method, Class<?> type) {
    if (AnnotatedElementUtils.hasAnnotation(method, CacheEvict.class)
        || AnnotatedElementUtils.hasAnnotation(method, CachePut.class)
        || AnnotatedElementUtils.hasAnnotation(method, Caching.class)) {
      return true;
    }
    Transactional transactional =
        Optional.ofNullable(AnnotatedElementUtils.findMergedAnnotation(method, Transactional.class))
            .orElse(AnnotatedElementUtils.findMergedAnnotation(type, Transactional.class));
    return transactional != null
        && !transactional.readOnly()
        && !AnnotatedElementUtils.hasAnnotation(method, Cacheable.class);
  }

  private void clearCaches() {
    for (String name : cacheManager.getCacheNames()) {
      Objects.requireNonNull(cacheManager.getCache(name)).clear();
    }
  }

  private <E extends AbstractEntity<UUID>> E track(CrudRepository<E, UUID> repository, E entity) {
    UUID id = entity.getId();
    cleanup.push(() -> repository.findById(id).ifPresent(repository::delete));
    return entity;
  }

  private UUID city() {
    City city = new City();
    city.setName("G19 city " + tag);
    return track(cityRepository, cityRepository.save(city)).getId();
  }

  private UUID outpost() {
    Outpost outpost = new Outpost();
    outpost.setName("G19 outpost " + tag);
    return track(outpostRepository, outpostRepository.save(outpost)).getId();
  }

  private UUID poi() {
    Poi poi = new Poi();
    poi.setName("G19 poi " + tag);
    return track(poiRepository, poiRepository.save(poi)).getId();
  }

  private UUID terminal() {
    Terminal terminal = new Terminal();
    terminal.setName("G19 terminal " + tag);
    return track(terminalRepository, terminalRepository.save(terminal)).getId();
  }

  private UUID manufacturer() {
    Manufacturer manufacturer = new Manufacturer();
    manufacturer.setName("G19 manufacturer " + tag);
    manufacturer.setAbbreviation("G" + tag.substring(0, 4));
    return track(manufacturerRepository, manufacturerRepository.save(manufacturer)).getId();
  }

  private UUID shipType() {
    ShipType shipType = new ShipType();
    shipType.setName("G19 ship type " + tag);
    return track(shipTypeRepository, shipTypeRepository.save(shipType)).getId();
  }

  private FrequencyType newFrequency() {
    FrequencyType frequency = new FrequencyType();
    frequency.setName("G19 frequency " + UUID.randomUUID());
    frequency.setActive(true);
    return frequency;
  }

  private UUID frequencyType() {
    return trackFrequencyType(frequencyTypeService.createFrequencyType(newFrequency())).getId();
  }

  private FrequencyType trackFrequencyType(FrequencyType frequency) {
    cleanup.push(() -> deleteRow(SeededTable.FREQUENCY_TYPE, frequency.getId()));
    return frequency;
  }

  private JobType newJobType() {
    JobType jobType = new JobType();
    jobType.setName("G19 job " + UUID.randomUUID());
    jobType.setArchetype(JobTypeArchetype.CREW);
    return jobType;
  }

  private UUID jobType() {
    return trackJobType(jobTypeService.createJobType(newJobType())).getId();
  }

  private JobType trackJobType(JobType jobType) {
    cleanup.push(() -> deleteRow(SeededTable.JOB_TYPE, jobType.getId()));
    return jobType;
  }

  private Location newLocation() {
    UUID node = TestPlaces.visibleNode(new JdbcTemplate(dataSource));
    cleanup.push(() -> deleteRow(SeededTable.STARMAP_OBJECT, node));
    Location location = new Location();
    location.setName("G19 location " + UUID.randomUUID());
    location.setStarmapObjectId(node);
    return location;
  }

  private UUID location() {
    return trackLocation(locationService.createLocation(newLocation())).getId();
  }

  private Location trackLocation(Location location) {
    cleanup.push(() -> deleteRow(SeededTable.LOCATION, location.getId()));
    return location;
  }

  private MaterialCreateDto newMaterial() {
    return new MaterialCreateDto(
        "G19 material " + UUID.randomUUID(),
        "RAW",
        "SCU",
        null,
        null,
        null,
        false,
        false,
        false,
        false,
        false);
  }

  private UUID material() {
    return trackMaterial(materialService.createMaterial(newMaterial())).getId();
  }

  private Material trackMaterial(Material material) {
    cleanup.push(() -> deleteRow(SeededTable.MATERIAL, material.getId()));
    return material;
  }

  private RefiningMethod newRefiningMethod() {
    RefiningMethod method = new RefiningMethod();
    method.setName("G19 method " + UUID.randomUUID());
    return method;
  }

  private UUID refiningMethod() {
    return trackRefiningMethod(refiningMethodService.createRefiningMethod(newRefiningMethod()))
        .getId();
  }

  private RefiningMethod trackRefiningMethod(RefiningMethod method) {
    cleanup.push(() -> deleteRow(SeededTable.REFINING_METHOD, method.getId()));
    return method;
  }

  private String role() {
    Role role = new Role();
    role.setName("G19_ROLE_" + UUID.randomUUID().toString().substring(0, 8));
    role.setCode(role.getName());
    Role saved = roleRepository.save(role);
    cleanup.push(() -> roleRepository.findById(saved.getId()).ifPresent(roleRepository::delete));
    return saved.getName();
  }

  private Squadron newSquadron() {
    Squadron squadron = new Squadron();
    String suffix = UUID.randomUUID().toString().substring(0, 8);
    squadron.setName("G19 squadron " + suffix);
    squadron.setShorthand("G" + suffix.substring(0, 5));
    return squadron;
  }

  private UUID squadron() {
    return trackSquadron(squadronService.createSquadron(newSquadron())).getId();
  }

  private Squadron trackSquadron(Squadron squadron) {
    cleanup.push(() -> deleteRow(SeededTable.ORG_UNIT, squadron.getId()));
    return squadron;
  }

  private StarSystem newStarSystem() {
    StarSystem starSystem = new StarSystem();
    starSystem.setName("G19 system " + UUID.randomUUID());
    return starSystem;
  }

  private UUID starSystem() {
    return trackStarSystem(starSystemService.createStarSystem(newStarSystem())).getId();
  }

  private StarSystem trackStarSystem(StarSystem starSystem) {
    cleanup.push(() -> deleteRow(SeededTable.STAR_SYSTEM, starSystem.getId()));
    return starSystem;
  }

  private void deleteRow(SeededTable table, UUID id) {
    new JdbcTemplate(dataSource).update(table.delete, id);
  }

  /** A table a test seeds committed rows into, each cleaned through a fixed delete by id. */
  @RequiredArgsConstructor
  private enum SeededTable {
    FREQUENCY_TYPE("DELETE FROM frequency_type WHERE id = ?"),
    JOB_TYPE("DELETE FROM job_type WHERE id = ?"),
    STARMAP_OBJECT("DELETE FROM starmap_object WHERE id = ?"),
    LOCATION("DELETE FROM location WHERE id = ?"),
    MATERIAL("DELETE FROM material WHERE id = ?"),
    REFINING_METHOD("DELETE FROM refining_method WHERE id = ?"),
    ORG_UNIT("DELETE FROM org_unit WHERE id = ?"),
    STAR_SYSTEM("DELETE FROM star_system WHERE id = ?");

    /** The delete binding the row's id. */
    private final String delete;
  }
}
