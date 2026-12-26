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

package de.greluc.krt.profit.basetool.frontend.template;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Reads the colour tokens of a stylesheet and measures the contrast of two colours. */
final class CssColours {

  private CssColours() {}

  /**
   * Returns the hex value a custom property is declared with.
   *
   * @param css the stylesheet
   * @param name the custom property
   * @return its {@code #rrggbb} value
   */
  static String token(String css, String name) {
    Matcher m = Pattern.compile(Pattern.quote(name) + ":\\s*(#[0-9a-fA-F]{6});").matcher(css);
    assertThat(m.find()).as("%s is declared", name).isTrue();
    return m.group(1);
  }

  /**
   * Parses a {@code #rrggbb} colour.
   *
   * @param hex the colour
   * @return its red, green and blue channels in 0..255
   * @throws NumberFormatException when the text after {@code #} is not a hexadecimal {@code int}
   */
  static double[] rgb(String hex) throws NumberFormatException {
    int v = Integer.parseInt(hex.substring(1), 16);
    return new double[] {(v >> 16) & 0xff, (v >> 8) & 0xff, v & 0xff};
  }

  /**
   * Composites {@code top} at {@code alpha} over {@code bottom}, as {@code color-mix} with {@code
   * transparent} renders on an opaque surface.
   *
   * @param top the tint
   * @param bottom the surface
   * @param alpha the tint's share
   * @return the resulting channels
   */
  static double[] mix(double[] top, double[] bottom, double alpha) {
    double[] out = new double[3];
    for (int i = 0; i < 3; i++) {
      out[i] = top[i] * alpha + bottom[i] * (1 - alpha);
    }
    return out;
  }

  /**
   * Computes the WCAG contrast ratio of two colours.
   *
   * @param a the first colour
   * @param b the second colour
   * @return the ratio, at least 1
   */
  static double contrast(double[] a, double[] b) {
    double la = luminance(a);
    double lb = luminance(b);
    return (Math.max(la, lb) + 0.05) / (Math.min(la, lb) + 0.05);
  }

  /**
   * Computes the WCAG relative luminance of a colour.
   *
   * @param c the colour's channels in 0..255
   * @return the luminance in 0..1
   */
  static double luminance(double[] c) {
    double[] lin = new double[3];
    for (int i = 0; i < 3; i++) {
      double s = c[i] / 255.0;
      lin[i] = s <= 0.04045 ? s / 12.92 : Math.pow((s + 0.055) / 1.055, 2.4);
    }
    return 0.2126 * lin[0] + 0.7152 * lin[1] + 0.0722 * lin[2];
  }
}
