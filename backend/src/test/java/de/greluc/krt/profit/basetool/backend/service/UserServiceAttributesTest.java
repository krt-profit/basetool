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
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import de.greluc.krt.profit.basetool.backend.audit.api.AuditRecorder;
import de.greluc.krt.profit.basetool.backend.audit.api.RoleAuditEventType;
import de.greluc.krt.profit.basetool.backend.identity.api.CallerUserProjection;
import de.greluc.krt.profit.basetool.backend.identity.api.MembershipOperations;
import de.greluc.krt.profit.basetool.backend.identity.api.Role;
import de.greluc.krt.profit.basetool.backend.identity.api.User;
import de.greluc.krt.profit.basetool.backend.identity.api.UserReferenceDto;
import de.greluc.krt.profit.basetool.backend.identity.api.UserRepository;
import de.greluc.krt.profit.basetool.backend.identity.api.UserService;
import de.greluc.krt.profit.basetool.backend.kernel.NotFoundException;
import de.greluc.krt.profit.basetool.backend.kernel.Roles;
import de.greluc.krt.profit.basetool.backend.platform.api.AuthHelperService;
import java.time.LocalDate;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.orm.ObjectOptimisticLockingFailureException;

/**
 * Profile-attribute + simple-delegate tests for {@link UserService}. Covers the methods not
 * addressed by {@code UserServiceRankTest} (rank-validation only) / {@code UserDeletionServiceTest}
 * / {@code UserServiceSyncTest}:
 *
 * <ul>
 *   <li>{@link UserService#updateUserAttributes} — the non-rank halves (description / displayName /
 *       joinDate / version-check), plus the 1–20 rank scale and the rank audit.
 *   <li>{@link UserService#updateReadAnnouncement}.
 *   <li>{@link UserService#isUsernameOrDisplayNameTaken} + {@link
 *       UserService#findMatchesByExactName} — blank-input short-circuit.
 *   <li>{@link UserService#searchByUsername}, {@link UserService#searchReferencesByUsername},
 *       {@link UserService#findAll(org.springframework.data.domain.Pageable)} and {@link
 *       UserService#findAllReference} — directory reads over every user (REQ-ORG-017).
 * </ul>
 */
@ExtendWith(MockitoExtension.class)
class UserServiceAttributesTest {

  @Mock private UserRepository userRepository;
  @Mock private AuthHelperService authHelperService;
  @Mock private MembershipOperations membershipOperations;
  @Mock private AuditRecorder auditRecorder;
  @Mock private CallerUserProjection callerUserProjection;

  @InjectMocks private UserService userService;

  private static final UUID USER_ID = UUID.randomUUID();

  @Nested
  class UpdateUserAttributesTests {

    @Test
    void throwsNotFoundException_whenUserMissing() {
      when(userRepository.findById(USER_ID)).thenReturn(Optional.empty());

      assertThrows(
          NotFoundException.class,
          () -> userService.updateUserAttributes(USER_ID, null, null, null, null, null));
    }

    @Test
    void throwsOptimisticLockingFailure_whenVersionMismatch() {
      User user = newUser(USER_ID);
      user.setVersion(5L);
      when(userRepository.findById(USER_ID)).thenReturn(Optional.of(user));

      assertThrows(
          ObjectOptimisticLockingFailureException.class,
          () -> userService.updateUserAttributes(USER_ID, null, null, null, 2L, null));
    }

    @Test
    void nullVersion_bypassesOptimisticCheck() {
      User user = newUser(USER_ID);
      user.setVersion(5L);
      when(userRepository.findById(USER_ID)).thenReturn(Optional.of(user));
      when(userRepository.save(user)).thenReturn(user);

      userService.updateUserAttributes(USER_ID, null, "desc", null, null, null);

      assertEquals("desc", user.getDescription());
    }

    @Test
    void descriptionUpdate_isApplied() {
      User user = newUser(USER_ID);
      user.setVersion(1L);
      when(userRepository.findById(USER_ID)).thenReturn(Optional.of(user));
      when(userRepository.save(user)).thenReturn(user);

      userService.updateUserAttributes(USER_ID, null, "new desc", null, 1L, null);

      assertEquals("new desc", user.getDescription());
    }

    @Test
    void displayNameUpdate_isApplied() {
      User user = newUser(USER_ID);
      user.setVersion(1L);
      when(userRepository.findById(USER_ID)).thenReturn(Optional.of(user));
      when(userRepository.save(user)).thenReturn(user);

      userService.updateUserAttributes(USER_ID, null, null, "Display Name", 1L, null);

      assertEquals("Display Name", user.getDisplayName());
    }

    @Test
    void blankDisplayName_isNormalisedToNull() {
      User user = newUser(USER_ID);
      user.setVersion(1L);
      user.setDisplayName("had-one");
      when(userRepository.findById(USER_ID)).thenReturn(Optional.of(user));
      when(userRepository.save(user)).thenReturn(user);

      userService.updateUserAttributes(USER_ID, null, null, "   ", 1L, null);

      assertNull(
          user.getDisplayName(),
          "blank displayName must be stored as null so getEffectiveName() "
              + "falls back to username");
    }

    /**
     * A {@code null} display name and description clear the stored values, since the JSON layer
     * turns an emptied field into {@code null} (REQ-UI-012).
     */
    @Test
    void nullDisplayNameAndDescription_clearTheStoredValues() {
      User user = newUser(USER_ID);
      user.setVersion(1L);
      user.setDisplayName("had-one");
      user.setDescription("old desc");
      when(userRepository.findById(USER_ID)).thenReturn(Optional.of(user));
      when(userRepository.save(user)).thenReturn(user);

      userService.updateUserAttributes(USER_ID, null, null, null, 1L, null);

      assertNull(user.getDisplayName());
      assertNull(user.getDescription());
      assertEquals(user.getUsername(), user.getEffectiveName());
    }

    @Test
    void joinDateProvided_isSet() {
      User user = newUser(USER_ID);
      user.setVersion(1L);
      LocalDate joinDate = LocalDate.of(2024, 1, 15);
      when(userRepository.findById(USER_ID)).thenReturn(Optional.of(user));
      when(userRepository.save(user)).thenReturn(user);

      userService.updateUserAttributes(USER_ID, null, null, null, 1L, joinDate);

      assertEquals(joinDate, user.getJoinDate());
    }

    @Test
    void joinDateExplicitlyNull_clearsExistingJoinDate() {
      User user = newUser(USER_ID);
      user.setVersion(1L);
      user.setJoinDate(LocalDate.of(2024, 1, 15));
      when(userRepository.findById(USER_ID)).thenReturn(Optional.of(user));
      when(userRepository.save(user)).thenReturn(user);

      userService.updateUserAttributes(USER_ID, null, null, null, 1L, null);

      assertNull(user.getJoinDate());
    }

    @Test
    void rankForAccountWithoutRoleOrSeat_isSetWithoutValidation() {
      User user = newUser(USER_ID);
      user.setVersion(1L);
      user.setRoles(new HashSet<>(Set.of(role(Roles.BANK_EMPLOYEE, "Bank Employee"))));
      when(userRepository.findById(USER_ID)).thenReturn(Optional.of(user));
      when(userRepository.save(user)).thenReturn(user);

      userService.updateUserAttributes(USER_ID, 17, null, null, 1L, null);

      assertEquals(17, user.getRank());
    }

    @Test
    void rankNull_skipsRankSetterEntirely() {
      User user = newUser(USER_ID);
      user.setVersion(1L);
      user.setRank(10);
      when(userRepository.findById(USER_ID)).thenReturn(Optional.of(user));
      when(userRepository.save(user)).thenReturn(user);

      userService.updateUserAttributes(USER_ID, null, "desc", null, 1L, null);

      assertEquals(
          10, user.getRank(), "existing rank must be preserved when the update doesn't touch rank");
    }

    @Test
    void changedRank_recordsOneMemberRankChangedEventWithFromAndTo() {
      User user = newUser(USER_ID);
      user.setVersion(1L);
      user.setRank(15);
      user.setRoles(new HashSet<>(Set.of(role(Roles.KRT_MEMBER, "KRT Member"))));
      when(userRepository.findById(USER_ID)).thenReturn(Optional.of(user));
      when(userRepository.save(user)).thenReturn(user);

      userService.updateUserAttributes(USER_ID, 14, null, null, 1L, null);

      ArgumentCaptor<CharSequence> details = ArgumentCaptor.forClass(CharSequence.class);
      verify(auditRecorder)
          .record(
              eq(RoleAuditEventType.MEMBER_RANK_CHANGED),
              eq(USER_ID),
              isNull(),
              eq(USER_ID),
              details.capture());
      assertEquals("from=15 to=14", details.getValue().toString());
      assertEquals(14, user.getRank());
    }

    @Test
    void firstRank_recordsFromNull() {
      User user = newUser(USER_ID);
      user.setVersion(1L);
      when(userRepository.findById(USER_ID)).thenReturn(Optional.of(user));
      when(userRepository.save(user)).thenReturn(user);

      userService.updateUserAttributes(USER_ID, 17, null, null, 1L, null);

      ArgumentCaptor<CharSequence> details = ArgumentCaptor.forClass(CharSequence.class);
      verify(auditRecorder)
          .record(
              eq(RoleAuditEventType.MEMBER_RANK_CHANGED),
              eq(USER_ID),
              isNull(),
              eq(USER_ID),
              details.capture());
      assertEquals("from=null to=17", details.getValue().toString());
    }

    @Test
    void unchangedRank_recordsNoAuditEvent() {
      User user = newUser(USER_ID);
      user.setVersion(1L);
      user.setRank(15);
      user.setRoles(new HashSet<>(Set.of(role(Roles.KRT_MEMBER, "KRT Member"))));
      when(userRepository.findById(USER_ID)).thenReturn(Optional.of(user));
      when(userRepository.save(user)).thenReturn(user);

      userService.updateUserAttributes(USER_ID, 15, "desc", null, 1L, null);

      verifyNoInteractions(auditRecorder);
    }

    @Test
    void omittedRank_recordsNoAuditEvent() {
      User user = newUser(USER_ID);
      user.setVersion(1L);
      user.setRank(15);
      when(userRepository.findById(USER_ID)).thenReturn(Optional.of(user));
      when(userRepository.save(user)).thenReturn(user);

      userService.updateUserAttributes(USER_ID, null, "desc", null, 1L, null);

      verifyNoInteractions(auditRecorder);
    }

    @Test
    void rejectedRank_recordsNoAuditEvent() {
      User user = newUser(USER_ID);
      user.setVersion(1L);
      user.setRank(15);
      user.setRoles(new HashSet<>(Set.of(role(Roles.KRT_MEMBER, "KRT Member"))));
      when(userRepository.findById(USER_ID)).thenReturn(Optional.of(user));

      assertThrows(
          IllegalArgumentException.class,
          () -> userService.updateUserAttributes(USER_ID, 21, null, null, 1L, null));

      verifyNoInteractions(auditRecorder);
    }

    @Test
    void rankScaleBoundaries_areInclusive() {
      assertRankPasses(1);
      assertRankPasses(20);
    }

    @Test
    void rank_zero_isRejected() {
      User user = newUser(USER_ID);
      user.setVersion(1L);
      user.setRoles(new HashSet<>(Set.of(role(Roles.KRT_MEMBER, "KRT Member"))));
      when(userRepository.findById(USER_ID)).thenReturn(Optional.of(user));

      assertThrows(
          IllegalArgumentException.class,
          () -> userService.updateUserAttributes(USER_ID, 0, null, null, 1L, null));
    }

    @Test
    void rank_21_isRejected() {
      User user = newUser(USER_ID);
      user.setVersion(1L);
      user.setRoles(new HashSet<>(Set.of(role(Roles.KRT_MEMBER, "KRT Member"))));
      when(userRepository.findById(USER_ID)).thenReturn(Optional.of(user));

      assertThrows(
          IllegalArgumentException.class,
          () -> userService.updateUserAttributes(USER_ID, 21, null, null, 1L, null));
    }

    private void assertRankPasses(int rank) {
      User user = newUser(USER_ID);
      user.setVersion(1L);
      user.setRoles(new HashSet<>(Set.of(role(Roles.KRT_MEMBER, "KRT Member"))));
      when(userRepository.findById(USER_ID)).thenReturn(Optional.of(user));
      when(userRepository.save(user)).thenReturn(user);

      userService.updateUserAttributes(USER_ID, rank, null, null, 1L, null);
      assertEquals(rank, user.getRank());
      org.mockito.Mockito.reset(userRepository);
    }
  }

  @Nested
  class UpdateReadAnnouncementTests {

    @Test
    void throwsNotFoundException_whenUserMissing() {
      when(userRepository.findById(USER_ID)).thenReturn(Optional.empty());

      assertThrows(
          NotFoundException.class,
          () -> userService.updateReadAnnouncement(USER_ID, UUID.randomUUID()));
    }

    @Test
    void happyPath_setsAnnouncementIdAndSaves() {
      User user = newUser(USER_ID);
      UUID announcementId = UUID.randomUUID();
      when(userRepository.findById(USER_ID)).thenReturn(Optional.of(user));
      when(userRepository.save(user)).thenReturn(user);

      userService.updateReadAnnouncement(USER_ID, announcementId);

      assertEquals(announcementId, user.getLastReadAnnouncementId());
    }
  }

  @Nested
  class NameLookupTests {

    @Test
    void findMatchesByExactName_blankInput_returnsEmptyWithoutHittingRepo() {
      assertTrue(userService.findMatchesByExactName("   ").isEmpty());

      verify(userRepository, never())
          .findAllByUsernameIgnoreCaseOrDisplayNameIgnoreCase(any(), any());
    }

    @Test
    void findMatchesByExactName_trimsBeforeQuerying() {
      User u = newUser(USER_ID);
      when(userRepository.findAllByUsernameIgnoreCaseOrDisplayNameIgnoreCase("alice", "alice"))
          .thenReturn(List.of(u));

      assertEquals(List.of(u), userService.findMatchesByExactName("   alice   "));
    }

    @Test
    void isUsernameOrDisplayNameTaken_falseWhenBlank() {
      assertFalse(userService.isUsernameOrDisplayNameTaken("   "));
    }

    @Test
    void isUsernameOrDisplayNameTaken_trueWhenMatchExists() {
      when(userRepository.findAllByUsernameIgnoreCaseOrDisplayNameIgnoreCase("alice", "alice"))
          .thenReturn(List.of(newUser(USER_ID)));

      assertTrue(userService.isUsernameOrDisplayNameTaken("alice"));
    }

    @Test
    void isUsernameOrDisplayNameTaken_falseWhenNoMatch() {
      when(userRepository.findAllByUsernameIgnoreCaseOrDisplayNameIgnoreCase("ghost", "ghost"))
          .thenReturn(List.of());

      assertFalse(userService.isUsernameOrDisplayNameTaken("ghost"));
    }
  }

  @Nested
  class SearchAndListDelegateTests {

    @Test
    void searchByUsername_searchesTheWholeDirectoryWithTheEscapedQuery() {
      PageRequest pr = PageRequest.of(0, 10);
      Page<User> page = new PageImpl<>(List.of(newUser(USER_ID)));
      when(userRepository.searchByName("a\\_li", pr)).thenReturn(page);

      assertEquals(1, userService.searchByUsername("a_li", pr).getTotalElements());
    }

    @Test
    void searchReferencesByUsername_projectsEveryMatchForTheCaller() {
      PageRequest pr = PageRequest.of(0, 10);
      UserReferenceDto full = new UserReferenceDto(USER_ID, "alice", "Alice", "Alice", null);
      UserReferenceDto peer = new UserReferenceDto(USER_ID, null, "Alice", "Alice", null);
      when(userRepository.searchReferencesByName("ali", pr))
          .thenReturn(new PageImpl<>(List.of(full)));
      when(callerUserProjection.forCaller(full)).thenReturn(peer);

      assertEquals(List.of(peer), userService.searchReferencesByUsername("ali", pr).getContent());
    }

    @Test
    void findAllReference_projectsEveryUserForTheCaller() {
      UserReferenceDto dto = new UserReferenceDto(USER_ID, "alice", null, null, null);
      when(userRepository.findAllReference()).thenReturn(List.of(dto));
      when(callerUserProjection.forCaller(dto)).thenReturn(dto);

      assertEquals(List.of(dto), userService.findAllReference());
    }

    @Test
    void findAllPaged_pagesThroughTheWholeDirectory() {
      PageRequest pr = PageRequest.of(0, 10);
      Page<User> page = new PageImpl<>(List.of(newUser(USER_ID)));
      when(userRepository.findAll(pr)).thenReturn(page);

      assertSame(page, userService.findAll(pr));
    }
  }

  private static User newUser(UUID id) {
    User u = new User();
    u.setId(id);
    u.setUsername("user-" + id);
    u.setRoles(new HashSet<>());
    return u;
  }

  private static Role role(String code, String name) {
    Role r = new Role();
    r.setCode(code);
    r.setName(name);
    return r;
  }
}
