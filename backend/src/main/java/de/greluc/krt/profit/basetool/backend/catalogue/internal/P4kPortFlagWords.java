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

import java.util.Locale;
import java.util.Set;
import java.util.StringTokenizer;
import java.util.TreeSet;
import lombok.AccessLevel;
import lombok.NoArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Unmodifiable;

/**
 * The words of port flags the game uses, p4kx does not interpret and the Basetool does not need
 * (REQ-P4K-040): places, sides, body slots and the like. A word that looks like a damaged {@code
 * editable} or {@code uneditable} flag is not among them, because it leaves open whether the port
 * can be changed.
 */
@NoArgsConstructor(access = AccessLevel.PRIVATE)
final class P4kPortFlagWords {

  /** The known words in lower case. */
  @NotNull @Unmodifiable
  private static final Set<String> KNOWN =
      words(
          """
          +x +y +z -x -y -z 300i_seat 350r_seat 9x16 angled anvl_lightning_f8c_exec attach_helmet
          back battaglia_t3_head blue body_attach bottom bottomleft bottomright bow bright center
          cl clda_utility_heavy_explorer_04 copilot crus_starfighter docking_request_accepting
          dockingport1 dockingport2 dockingport3 dockingport4 dont_hide_entity eckhart_t2_head
          ejectcanopy ejectcanopycopilot ejectcanopyleft ejectcanopyright energy_barrel es ext
          exterior_lighting female female07_t2_head front front_bottom_left front_bottom_right
          front_left front_right front_top_left front_top_right frontback frontbottomleft
          frontbottomright frontsideleft frontsideright fronttopleft fronttopright hanging
          hanging_unrolling hatch headwear heldentity hurston_t3_head inner int int_cockpit
          intake_left intake_right inventory inventoryinternalonly invis_p1 invisble klim_t3_head
          left left1 leftfrontlower leftfrontupper leftlower leftrearlower leftrearupper leftupper
          ln lootcrate lower lowerleft lowerright lx macken_t2_head main male male02_t2_head
          male09_t1_head_mannequin male48_t0_head maneuver manuever mid midbottomleft
          midbottomright midsideleft midsideright midtopleft midtopright misc modshieldhermes04 mr
          nacelle_mav nontransferable nophys nose notbundled notractorbeam nphys orientation
          pacheco_t3_head parr_t1_head pile pilot placeinteractionlock port protos_head rear
          rear_bottom_left rear_bottom_right rear_left rear_right rear_top rear_top_left
          rear_top_right rearbottomback rearbottomfront rearbottomleft rearbottomright
          rearsideleft rearsideright reartopleft reartopright red regen_boss_t1_head
          restraint_attach retro right right2 rightfrontlower rightfrontupper rightlower
          rightrearupper rightupper rsi_meteor ruto_t1_head ruto_t1_imperator_head seat select
          selfphys side starboard starboardwing_lights start_hidden swappable tabledisplay
          tabledisplay3 tail top topbackleft topbackright topfrontleft topfrontright topleft
          topright transferable turret unlootable upper upperleft upperright usegripdata
          userbreathingpoint vanduul_t0_head varient webcustom wing
          """);

  /**
   * Tells whether a word is known and needs no report.
   *
   * @param word the word as the catalogue spells it
   * @return whether it is known, in any letter case
   */
  static boolean isKnown(@NotNull String word) {
    return KNOWN.contains(word.toLowerCase(Locale.ROOT));
  }

  @NotNull
  @Unmodifiable
  private static Set<String> words(@NotNull String text) {
    Set<String> words = new TreeSet<>();
    new StringTokenizer(text).asIterator().forEachRemaining(word -> words.add((String) word));
    return Set.copyOf(words);
  }
}
