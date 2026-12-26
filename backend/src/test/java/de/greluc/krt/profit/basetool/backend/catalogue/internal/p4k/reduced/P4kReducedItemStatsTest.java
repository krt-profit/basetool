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

package de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.reduced;

import static org.assertj.core.api.Assertions.assertThat;

import de.greluc.krt.profit.basetool.backend.catalogue.api.P4kValueOrigin;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kItemStats;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kSourced;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kStatGap;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kStatSource;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * The stat blocks of an item from its ammunition selections and attachable modifiers, with the
 * origin of each stat source (REQ-P4K-030, REQ-P4K-082, REQ-P4K-085).
 */
class P4kReducedItemStatsTest {

  private static final JsonMapper MAPPER = JsonMapper.builder().build();

  /** The item every row belongs to. */
  private static final String OWNER = "11111111-2222-3333-4444-555555555555";

  /** The record index of the primary fire's ammunition. */
  private static final long PRIMARY_AMMO = 1;

  /** The record index of the secondary fire's ammunition. */
  private static final long SECONDARY_AMMO = 2;

  /** The energy damage of the primary fire's ammunition. */
  private static final double PRIMARY_DAMAGE = 5.75;

  /** The energy damage of the secondary fire's ammunition. */
  private static final double SECONDARY_DAMAGE = 50;

  /** The radius multiplier of the salvage modifier the modifier rows hold. */
  private static final double RADIUS = 1.5;

  /** The container type of a default attachment that matches no container of its weapon. */
  private static final String NO_CONTAINER = "{'type':'none'}";

  /** The container type of a default attachment that stands in for its weapon's primary one. */
  private static final String PRIMARY_CONTAINER = "{'type':'primary'}";

  /** A weapon effect holding a salvage modifier. */
  private static final String SALVAGE =
      "{'type':'weapon','value':{'weaponModifier':{'weaponStats':{'salvageModifier':"
          + "{'radiusMultiplier':1.5,'salvageSpeedMultiplier':0.6,'extractionEfficiency':1.0}}}}}";

  /** A sourced cell p4kx marks as read from unencrypted files only, for a row's origin. */
  private static final String UNENCRYPTED_CELL =
      "'mark':{'state':'present','value':1,'containsEncryptedSource':false}";

  /** The GUID of the damage resistance macro an armour links. */
  private static final String MACRO = "99999999-8888-7777-6666-555555555555";

  private final P4kReducedItemStats stats = new P4kReducedItemStats();

  @NotNull
  private static JsonNode json(@NotNull String json) {
    return MAPPER.readTree(json.replace('\'', '"'));
  }

  private void weapon() {
    stats.accept(
        P4kReducedItemStats.Paths.WEAPON_ACTIONS,
        json(
            "{'ownerGuid':'"
                + OWNER
                + "','actionNodes':[{'kind':{'type':'single','value':{'fireRate':60}}}],"
                + "'fireActions':[0]}"));
    ammunition(PRIMARY_AMMO, PRIMARY_DAMAGE);
    ammunition(SECONDARY_AMMO, SECONDARY_DAMAGE);
  }

  private void ammunition(long recordIndex, double energy) {
    stats.accept(
        P4kReducedItemStats.Paths.AMMO_DEFINITIONS,
        json(
            "{'recordIndex':"
                + recordIndex
                + ",'projectileParams':{'kind':{'type':'bullet','value':{'damage':{'energy':"
                + energy
                + "}}}}}"));
  }

  private void selection(@NotNull String selection) {
    stats.accept(
        P4kReducedItemStats.Paths.AMMO_SELECTIONS,
        json("{'ownerGuid':'" + OWNER + "','selection':" + selection + "}"));
  }

  private void modifiers(@NotNull String effects) {
    stats.accept(
        P4kReducedItemStats.Paths.MODIFIERS,
        json("{'ownerGuid':'" + OWNER + "','modifiers':[" + effects + "]}"));
  }

  @NotNull
  private P4kItemStats build() {
    P4kItemStats built =
        stats.build(OWNER, P4kSourced.of("WeaponPersonal", P4kValueOrigin.UNENCRYPTED));
    assertThat(built).isNotNull();
    return built;
  }

  @NotNull
  private static String authored(@NotNull String sourceType) {
    return "{'type':'authored','value':{'sourceType':'" + sourceType + "'}}";
  }

  @NotNull
  private static String traversal(@NotNull String effects) {
    return "{'type':'itemPortTraversal','value':{'modifiers':[" + effects + "]}}";
  }

  @Test
  void aWeaponTakesItsPrimaryFiresAmmunition_whenASecondaryOneIsListedFirst() {
    weapon();
    selection("{'type':'selectedLinkedMagazine','role':'secondary','ammoRecordIndex':2}");
    selection("{'type':'selectedLinkedMagazine','role':'primary','ammoRecordIndex':1}");

    P4kItemStats built = build();

    assertThat(built.weapon().ammo().damage().energy()).isEqualTo(PRIMARY_DAMAGE);
    assertThat(built.lacks(P4kStatGap.WEAPON_AMMO)).isFalse();
  }

  @Test
  void aDeclaredPrimaryAmmunition_winsOverAnEarlierSecondaryOne() {
    weapon();
    selection("{'type':'selected','role':'secondary','ammoRecordIndex':2}");
    selection("{'type':'declaredPrimary','ammoRecordIndex':1}");

    assertThat(build().weapon().ammo().damage().energy()).isEqualTo(PRIMARY_DAMAGE);
  }

  @Test
  void theFirstPrimaryAmmunition_staysWhenAnotherPrimaryOneFollows() {
    weapon();
    selection("{'type':'selected','role':'primary','ammoRecordIndex':1}");
    selection("{'type':'selected','role':'primary','ammoRecordIndex':2}");

    assertThat(build().weapon().ammo().damage().energy()).isEqualTo(PRIMARY_DAMAGE);
  }

  @ParameterizedTest
  @ValueSource(strings = {"noAmmunition", "noAdmittedOwnContainer"})
  void aWeaponStatedToFireNoAmmunition_hasNoAmmunitionGap(@NotNull String type) {
    weapon();
    selection("{'type':'" + type + "'}");

    P4kItemStats built = build();

    assertThat(built.weapon().ammo()).isNull();
    assertThat(built.lacks(P4kStatGap.WEAPON_AMMO)).isFalse();
  }

  @ParameterizedTest
  @ValueSource(strings = {"otherMagazineRoute", "missingAmmo"})
  void aWeaponWhoseAmmunitionTheCatalogueDoesNotLink_hasTheAmmunitionGap(@NotNull String type) {
    weapon();
    selection("{'type':'" + type + "'}");

    assertThat(build().lacks(P4kStatGap.WEAPON_AMMO)).isTrue();
  }

  @Test
  void aSelectionWithoutType_leavesTheAmmunitionGap() {
    weapon();
    selection("{'role':'primary'}");

    assertThat(build().lacks(P4kStatGap.WEAPON_AMMO)).isTrue();
  }

  @Test
  void anOtherMagazineRouteWithACommonAmmunition_isRead() {
    weapon();
    selection(
        "{'type':'otherMagazineRoute','directAmmoRecordIndex':1,'linkedAmmoRecordIndex':1,"
            + "'magazineRecordIndex':9,'ammoRecordIndex':1}");

    P4kItemStats built = build();

    assertThat(built.weapon().ammo().damage().energy()).isEqualTo(PRIMARY_DAMAGE);
    assertThat(built.lacks(P4kStatGap.WEAPON_AMMO)).isFalse();
  }

  @Test
  void aWeaponFiringItsAttachedMagazine_takesTheAmmunitionItsDefaultAttachmentsAgreeOn() {
    weapon();
    selection(attachmentMagazine(true, "{'ammoRecordIndex':2}", "{'ammoRecordIndex':2}"));

    P4kItemStats built = build();

    assertThat(built.weapon().ammo().damage().energy()).isEqualTo(SECONDARY_DAMAGE);
    assertThat(built.lacks(P4kStatGap.WEAPON_AMMO)).isFalse();
  }

  @ParameterizedTest
  @ValueSource(
      strings = {
        "{'ammoRecordIndex':1}|{'ammoRecordIndex':2}",
        "{'ammoRecordIndex':1}|{'magazineRecordIndex':9}",
        ""
      })
  void defaultAttachmentsThatDisagreeOrNameNoAmmunition_leaveTheAmmunitionGap(
      @NotNull String attachments) {
    weapon();
    selection(
        attachmentMagazine(
            true, attachments.isEmpty() ? new String[0] : attachments.split("\\|", -1)));

    assertThat(build().lacks(P4kStatGap.WEAPON_AMMO)).isTrue();
  }

  @Test
  void anIncompleteListOfDefaultAttachments_leavesTheAmmunitionGap() {
    weapon();
    selection(attachmentMagazine(false, "{'ammoRecordIndex':2}"));

    assertThat(build().lacks(P4kStatGap.WEAPON_AMMO)).isTrue();
  }

  @Test
  void defaultAttachmentsOfAnotherReason_areNotRead() {
    weapon();
    selection(
        "{'type':'otherMagazineRoute','reason':'conflictingAlternatives',"
            + "'defaultAttachments':[{'ammoRecordIndex':2}],'defaultAttachmentsComplete':true}");

    assertThat(build().lacks(P4kStatGap.WEAPON_AMMO)).isTrue();
  }

  @Test
  void aWeaponFiringItsAttachedMagazine_takesTheAmmunitionOfThePrimaryStandIn() {
    weapon();
    selection(
        attachmentMagazine(
            true, mount(SECONDARY_AMMO, PRIMARY_CONTAINER), mount(PRIMARY_AMMO, NO_CONTAINER)));

    P4kItemStats built = build();

    assertThat(built.weapon().ammo().damage().energy()).isEqualTo(SECONDARY_DAMAGE);
    assertThat(built.lacks(P4kStatGap.WEAPON_AMMO)).isFalse();
  }

  @Test
  void anUnplacedAttachmentTheGameCannotMount_leavesThePrimaryStandInRead() {
    weapon();
    selection(
        attachmentMagazineWithUnplaced(
            false,
            "[{'portName':'grapple_attach','entityClassName':'tool_grapple',"
                + "'entityClassReference':null,'reasons':['undeclaredPort','unknownEntity']},"
                + "{'portName':null,'entityClassName':'tool_gone','entityClassReference':null,"
                + "'reasons':['unknownEntity']}]",
            mount(SECONDARY_AMMO, PRIMARY_CONTAINER)));

    assertThat(build().weapon().ammo().damage().energy()).isEqualTo(SECONDARY_DAMAGE);
  }

  @ParameterizedTest
  @ValueSource(
      strings = {
        "[{'portName':'grapple_attach','reasons':['ambiguousEntity']}]",
        "[{'portName':'grapple_attach','reasons':['undeclaredPort']},"
            + "{'portName':null,'reasons':['outsideScope']}]",
        "[{'portName':null,'entityClassName':null,'entityClassReference':null,"
            + "'reasons':['unreadable']}]",
        "[]",
        ""
      })
  void anUnplacedAttachmentTheGameMayMount_leavesTheAmmunitionGap(@NotNull String unplaced) {
    weapon();
    selection(
        attachmentMagazineWithUnplaced(
            false, unplaced.isEmpty() ? null : unplaced, mount(SECONDARY_AMMO, PRIMARY_CONTAINER)));

    assertThat(build().lacks(P4kStatGap.WEAPON_AMMO)).isTrue();
  }

  @Test
  void noPlacedAttachmentBesideOnesTheGameCannotMount_leavesTheAmmunitionGap() {
    weapon();
    selection(
        attachmentMagazineWithUnplaced(
            false,
            "[{'portName':'grapple_attach','entityClassName':'tool_grapple',"
                + "'entityClassReference':null,'reasons':['undeclaredPort','unknownEntity']}]"));

    assertThat(build().lacks(P4kStatGap.WEAPON_AMMO)).isTrue();
  }

  @Test
  void attachmentsWithoutAPrimaryStandIn_giveTheAmmunitionTheyAgreeOn() {
    weapon();
    selection(
        attachmentMagazine(
            true,
            mount(SECONDARY_AMMO, NO_CONTAINER),
            mount(SECONDARY_AMMO, "{'type':'secondary','slotIndex':0}")));

    assertThat(build().weapon().ammo().damage().energy()).isEqualTo(SECONDARY_DAMAGE);
  }

  @ParameterizedTest
  @ValueSource(
      strings = {
        "{'type':'secondary','slotIndex':0}|" + NO_CONTAINER,
        PRIMARY_CONTAINER + "|" + PRIMARY_CONTAINER,
      })
  void attachmentsThatDisagreeWithoutOnePrimaryStandIn_leaveTheAmmunitionGap(
      @NotNull String containers) {
    String[] types = containers.split("\\|", -1);
    weapon();
    selection(
        attachmentMagazine(true, mount(SECONDARY_AMMO, types[0]), mount(PRIMARY_AMMO, types[1])));

    assertThat(build().lacks(P4kStatGap.WEAPON_AMMO)).isTrue();
  }

  /**
   * A default attachment with the container its magazine matches.
   *
   * @param ammo the record index of its ammunition
   * @param container its {@code declaredContainer}
   * @return the attachment
   */
  @NotNull
  private static String mount(long ammo, @NotNull String container) {
    return "{'ammoRecordIndex':" + ammo + ",'declaredContainer':" + container + "}";
  }

  /**
   * An {@code otherMagazineRoute} selection whose weapon fires the magazine attached to it.
   *
   * @param complete whether the list of default attachments is complete
   * @param attachments the default attachments
   * @return the selection
   */
  @NotNull
  private static String attachmentMagazine(boolean complete, @NotNull String... attachments) {
    return attachmentMagazineWithUnplaced(complete, null, attachments);
  }

  /**
   * An {@code otherMagazineRoute} selection whose weapon fires the magazine attached to it, with
   * the attachments p4kx could not place.
   *
   * @param complete whether the list of default attachments is complete
   * @param unplaced its {@code unplacedAttachments} array, or {@code null} to leave it out
   * @param attachments the default attachments
   * @return the selection
   */
  @NotNull
  private static String attachmentMagazineWithUnplaced(
      boolean complete, @Nullable String unplaced, @NotNull String... attachments) {
    return "{'type':'otherMagazineRoute','reason':'attachmentMagazine',"
        + "'shouldIgnorePrimaryAmmoContainer':true,'linkedAmmoRecordIndex':1,"
        + "'defaultAttachments':["
        + String.join(",", attachments)
        + "],'defaultAttachmentsComplete':"
        + complete
        + (unplaced == null ? "" : ",'unplacedAttachments':" + unplaced)
        + "}";
  }

  @Test
  void aSalvageModifierInsideATraversal_isRead() {
    modifiers(traversal(SALVAGE));

    P4kItemStats built = build();

    assertThat(built.weaponModifier().salvage().radiusMultiplier()).isEqualTo(RADIUS);
    assertThat(built.lacks(P4kStatGap.WEAPON_MODIFIER)).isFalse();
  }

  @Test
  void authoredEffectsOfOtherSources_leaveNoModifierGap() {
    modifiers(
        authored("ItemWeaponBeamVFXParams")
            + ","
            + authored("TurretModifiersParams")
            + ","
            + SALVAGE);

    P4kItemStats built = build();

    assertThat(built.weaponModifier().salvage().radiusMultiplier()).isEqualTo(RADIUS);
    assertThat(built.lacks(P4kStatGap.WEAPON_MODIFIER)).isFalse();
  }

  @ParameterizedTest
  @ValueSource(strings = {"ItemWeaponModifiersParams", "ItemportTraversingModifiersParams"})
  void anAuthoredEffectThatMayHoldAWeaponModifier_beforeTheSalvage_isAGap(
      @NotNull String sourceType) {
    modifiers(authored(sourceType) + "," + SALVAGE);

    P4kItemStats built = build();

    assertThat(built.weaponModifier().salvage().radiusMultiplier()).isEqualTo(RADIUS);
    assertThat(built.lacks(P4kStatGap.WEAPON_MODIFIER)).isTrue();
  }

  @Test
  void anAuthoredEffectWithoutSourceType_isAGap() {
    modifiers("{'type':'authored','value':{}}");

    assertThat(build().lacks(P4kStatGap.WEAPON_MODIFIER)).isTrue();
  }

  @Test
  void anAuthoredEffectInsideAnEarlierTraversal_isAGap() {
    modifiers(traversal(authored("ItemportTraversingModifiersParams")) + "," + SALVAGE);

    P4kItemStats built = build();

    assertThat(built.weaponModifier().salvage().radiusMultiplier()).isEqualTo(RADIUS);
    assertThat(built.lacks(P4kStatGap.WEAPON_MODIFIER)).isTrue();
  }

  @Test
  void anAuthoredEffectAfterTheSalvage_isNoGap() {
    modifiers(SALVAGE + "," + authored("ItemWeaponModifiersParams"));

    assertThat(build().lacks(P4kStatGap.WEAPON_MODIFIER)).isFalse();
  }

  @Test
  void eachStatSource_keepsTheOriginOfItsOwnRows_andTheLinkedAmmunitionItsOwn() {
    stats.accept(
        P4kReducedItemStats.Paths.WEAPON_ACTIONS,
        json(
            "{"
                + UNENCRYPTED_CELL
                + ",'ownerGuid':'"
                + OWNER
                + "','actionNodes':[{'kind':{'type':'single','value':{'fireRate':60}}}],"
                + "'fireActions':[0]}"));
    stats.accept(
        P4kReducedItemStats.Paths.AMMO_SELECTIONS,
        json(
            "{"
                + UNENCRYPTED_CELL
                + ",'ownerGuid':'"
                + OWNER
                + "','selection':{'type':'selected','role':'primary','ammoRecordIndex':1}}"));
    ammunition(PRIMARY_AMMO, PRIMARY_DAMAGE);

    P4kItemStats built = build();

    assertThat(built.originOf(P4kStatSource.WEAPON_ACTIONS)).isEqualTo(P4kValueOrigin.UNENCRYPTED);
    assertThat(built.originOf(P4kStatSource.AMMO_SELECTIONS)).isEqualTo(P4kValueOrigin.UNENCRYPTED);
    assertThat(built.originOf(P4kStatSource.AMMUNITION)).isEqualTo(P4kValueOrigin.ENCRYPTED);
    assertThat(built.originOf(P4kStatSource.WEAPON_ACTIONS, P4kStatSource.AMMO_SELECTIONS))
        .isEqualTo(P4kValueOrigin.UNENCRYPTED);
    assertThat(built.originOf(P4kStatSource.SHIELD))
        .as("a source the item has no row of")
        .isEqualTo(P4kValueOrigin.ENCRYPTED);
    assertThat(built.origin()).isEqualTo(P4kValueOrigin.ENCRYPTED);
  }

  @Test
  void anArmour_keepsTheOriginOfItsRow_apartFromThatOfTheLinkedResistanceMacro() {
    stats.accept(
        P4kReducedItemStats.Paths.SUIT_ARMOR,
        json(
            "{"
                + UNENCRYPTED_CELL
                + ",'ownerGuid':'"
                + OWNER
                + "','damageResistance':'"
                + MACRO
                + "'}"));
    stats.accept(
        P4kReducedItemStats.Paths.RESISTANCE_MACROS,
        json(
            "{'source':{'guid':'"
                + MACRO
                + "'},'damageResistance':{'physical':{'multiplier':0.7}}}"));

    P4kItemStats built = build();

    assertThat(built.armor().damageResistance().physical().multiplier()).isEqualTo(0.7);
    assertThat(built.originOf(P4kStatSource.SUIT_ARMOR)).isEqualTo(P4kValueOrigin.UNENCRYPTED);
    assertThat(built.originOf(P4kStatSource.SUIT_ARMOR, P4kStatSource.DAMAGE_RESISTANCE))
        .isEqualTo(P4kValueOrigin.ENCRYPTED);
  }
}
