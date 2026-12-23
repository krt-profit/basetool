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

package de.greluc.krt.profit.basetool.backend.personalinventory.internal;

import static org.junit.jupiter.api.Assertions.*;

import de.greluc.krt.profit.basetool.backend.catalogue.api.CityRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.api.Location;
import de.greluc.krt.profit.basetool.backend.catalogue.api.LocationReferenceDto;
import de.greluc.krt.profit.basetool.backend.catalogue.api.LocationRepository;
import de.greluc.krt.profit.basetool.backend.identity.api.User;
import de.greluc.krt.profit.basetool.backend.identity.api.UserRepository;
import de.greluc.krt.profit.basetool.backend.support.TestPlaces;
import jakarta.persistence.EntityManager;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;

@SpringBootTest
@Transactional
class PersonalInventoryItemRepositoryTest {

  private static final UUID OWNER_A = UUID.fromString("aaaaaaaa-0000-0000-0000-00000000000a");
  private static final UUID OWNER_B = UUID.fromString("bbbbbbbb-0000-0000-0000-00000000000b");

  @Autowired private PersonalInventoryItemRepository repository;

  @Autowired private CityRepository cityRepository;
  @Autowired private UserRepository userRepository;
  @Autowired private LocationRepository locationRepository;
  @Autowired private EntityManager entityManager;
  @Autowired private JdbcTemplate jdbc;

  @BeforeEach
  void clean() {
    repository.deleteAll();
    seedOwner(OWNER_A);
    seedOwner(OWNER_B);
  }

  /**
   * Creates the {@code app_user} row an item owner id has to point at, unless it already exists.
   *
   * @param id the owner id used as {@code owner_user_id}
   */
  private void seedOwner(UUID id) {
    if (userRepository.existsById(id)) {
      return;
    }
    User user = new User();
    user.setId(id);
    user.setUsername("owner-" + id);
    userRepository.save(user);
  }

  @Test
  void findOwnedFilteredShouldReturnOnlyTheOwnersItems() {
    repository.save(item(OWNER_A, "Medkit"));
    repository.save(item(OWNER_A, "Ammo"));
    repository.save(item(OWNER_B, "Helmet"));

    Page<PersonalInventoryItem> page =
        repository.findOwnedFiltered(OWNER_A, null, null, PageRequest.of(0, 10, Sort.by("name")));

    assertEquals(2, page.getTotalElements());
    assertTrue(page.getContent().stream().allMatch(i -> OWNER_A.equals(i.getOwnerUserId())));
  }

  @Test
  void findByIdAndOwnerUserIdShouldEnforceOwnership() {
    PersonalInventoryItem aItem = repository.save(item(OWNER_A, "Medkit"));

    Optional<PersonalInventoryItem> ownLookup =
        repository.findByIdAndOwnerUserId(aItem.getId(), OWNER_A);
    Optional<PersonalInventoryItem> foreignLookup =
        repository.findByIdAndOwnerUserId(aItem.getId(), OWNER_B);

    assertTrue(ownLookup.isPresent());
    assertTrue(foreignLookup.isEmpty(), "Foreign owner must NOT be able to load this item.");
  }

  @Test
  void nameSearchShouldBeCaseInsensitiveAndOwnerScoped() {
    repository.save(item(OWNER_A, "Medkit Alpha"));
    repository.save(item(OWNER_A, "MEDKIT BETA"));
    repository.save(item(OWNER_A, "Helmet"));
    repository.save(item(OWNER_B, "Medkit Foreign"));

    Page<PersonalInventoryItem> page =
        repository.findOwnedFiltered(
            OWNER_A, "medkit", null, PageRequest.of(0, 10, Sort.by("name")));

    assertEquals(
        2,
        page.getTotalElements(),
        "Search must be case-insensitive AND must not return foreign owner's items.");
  }

  /** The location filter combines with the search as AND and never reaches a foreign item. */
  @Test
  void theLocationFilterKeepsTheOwnersItemsAtThePlace() {
    Location orison = location("PI-Loc Orison", false, false);
    Location area18 = location("PI-Loc Area18", false, false);
    saveAt(OWNER_A, "Medkit", orison);
    saveAt(OWNER_A, "Helmet", orison);
    saveAt(OWNER_A, "Medpen", area18);
    saveAt(OWNER_B, "Medkit", orison);
    repository.save(item(OWNER_A, "Medkit without a place"));

    assertEquals(List.of("Helmet", "Medkit"), namesAt(null, orison.getId()));
    assertEquals(List.of("Medkit"), namesAt("med", orison.getId()));
    assertEquals(List.of(), namesAt(null, UUID.randomUUID()));
    assertEquals(4, namesAt(null, null).size(), "an item without a place stays in the list");
  }

  /** The filter offers each place the owner's items name once, by name. */
  @Test
  void theItemLocationsAreThePlacesOfTheOwnersItems() {
    Location orison = location("PI-Loc Orison", false, false);
    Location area18 = location("PI-Loc Area18", true, true);
    Location foreign = location("PI-Loc Foreign", false, false);
    saveAt(OWNER_A, "Medkit", orison);
    saveAt(OWNER_A, "Helmet", orison);
    saveAt(OWNER_A, "Medpen", area18);
    saveAt(OWNER_B, "Medkit", foreign);
    repository.save(item(OWNER_A, "Medkit without a place"));

    assertEquals(
        List.of(
            new LocationReferenceDto(area18.getId(), "PI-Loc Area18"),
            new LocationReferenceDto(orison.getId(), "PI-Loc Orison")),
        repository.findItemLocations(OWNER_A));
  }

  private void saveAt(UUID owner, String name, Location place) {
    PersonalInventoryItem item = item(owner, name);
    item.setLocation(place);
    repository.save(item);
  }

  private List<String> namesAt(String q, UUID locationId) {
    return repository
        .findOwnedFiltered(OWNER_A, q, locationId, PageRequest.of(0, 10, Sort.by("name")))
        .map(PersonalInventoryItem::getName)
        .getContent();
  }

  @Test
  void versionShouldStartAtZeroAndIncrementOnUpdate() {
    PersonalInventoryItem saved = repository.saveAndFlush(item(OWNER_A, "Vase"));
    Long initialVersion = saved.getVersion();
    assertNotNull(initialVersion);

    saved.setQuantity(saved.getQuantity() + 1);
    PersonalInventoryItem updated = repository.saveAndFlush(saved);

    assertNotNull(updated.getVersion());
    assertTrue(
        updated.getVersion() > initialVersion,
        "JPA must increment @Version on each update – this is the basis for the 409 contract.");
  }

  @Test
  void aLocationIsSelectableWhenOfferedOrAlreadyUsedByTheOwner() {
    Location offered = location("PI-Sel Offered", false, false);
    Location hidden = location("PI-Sel Hidden", true, false);
    Location usedByA = location("PI-Sel Used By A", false, true);
    Location usedByB = location("PI-Sel Used By B", false, true);
    PersonalInventoryItem onA = item(OWNER_A, "On A");
    onA.setLocation(usedByA);
    repository.save(onA);
    PersonalInventoryItem onB = item(OWNER_B, "On B");
    onB.setLocation(usedByB);
    repository.save(onB);

    assertTrue(repository.findSelectableLocation(OWNER_A, offered.getId()).isPresent());
    assertTrue(repository.findSelectableLocation(OWNER_A, usedByA.getId()).isPresent());
    assertTrue(repository.findSelectableLocation(OWNER_A, hidden.getId()).isEmpty());
    assertTrue(repository.findSelectableLocation(OWNER_A, usedByB.getId()).isEmpty());
    List<String> names =
        repository.findSelectableLocations(OWNER_A, "pi-sel", PageRequest.of(0, 50)).stream()
            .map(Location::getName)
            .toList();
    assertEquals(List.of("PI-Sel Offered", "PI-Sel Used By A"), names);
    assertEquals(
        List.of("PI-Sel Offered"),
        repository.findSelectableLocations(OWNER_A, "pi-sel", PageRequest.of(0, 1)).stream()
            .map(Location::getName)
            .toList());
  }

  @Test
  void deletingALocationClearsTheKeyAndKeepsTheSnapshot() {
    Location doomed = location("PI-Del Doomed", false, false);
    PersonalInventoryItem item = item(OWNER_A, "Survivor");
    item.setLocation(doomed);
    item.setLocationNameSnapshot("PI-Del Doomed");
    PersonalInventoryItem saved = repository.saveAndFlush(item);

    entityManager.clear();
    jdbc.update("DELETE FROM location WHERE id = ?", doomed.getId());

    PersonalInventoryItem reloaded = repository.findById(saved.getId()).orElseThrow();
    assertNull(reloaded.getLocation());
    assertEquals("PI-Del Doomed", reloaded.getLocationNameSnapshot());
  }

  private Location location(String name, boolean hidden, boolean referenceOnly) {
    Location location = new Location();
    location.setName(name);
    location.setHidden(hidden);
    location.setReferenceOnly(referenceOnly);
    return locationRepository.save(TestPlaces.onOwnCity(location, cityRepository));
  }

  private static PersonalInventoryItem item(UUID ownerUserId, String name) {
    return PersonalInventoryItem.builder()
        .ownerUserId(ownerUserId)
        .name(name)
        .note(null)
        .locationNameSnapshot("Lorville")
        .quantity(1)
        .build();
  }
}
