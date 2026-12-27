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

/**
 * Figures of two crowded levels from a p4kx export, for the tests of the starmap's drawing core. Each row
 * is a name, a kind or the type of a body, a position in kilometres, and the width of the name in Lato Bold as
 * a multiple of its font size.
 */

/** @typedef {[string, string, number, number, number, number]} Figure */

/**
 * What stands free in the star system Pyro and is on at first, around its star.
 *
 * @type {Figure[]}
 */
export const PYRO = [
    ['Bloom', 'PLANET', -16103895, 7587939, 0, 2.9],
    ['Monox', 'PLANET', 6057267, -8724931, 0, 3.18],
    ['Pyro', 'STAR', 0, 0, 0, 2.14],
    ['Pyro I', 'PLANET', -7920921, -2386977, 0, 2.64],
    ['Pyro IV', 'PLANET', -3704137, -43071659, 0, 3.35],
    ['Pyro V', 'PLANET', -3912426, -42758732, 0, 3.04],
    ['Terminus', 'PLANET', -48118274, 48503131, 0, 4.22],
    ['Nyx Gateway', 'GATEWAY', -35275901, -36052298, 7, 6.04],
    ['Stanton Gateway', 'GATEWAY', 34178604, 40592014, 7, 7.75],
    ['Checkmate', 'STATION', 10550860, -959305, 2571, 5.09],
    ['Dudley & Daughters', 'STATION', -62062406, -28602580, -10765, 9.02],
    ['Endgame', 'STATION', 52140941, -44113649, 2736, 4.13],
    ['Gaslight', 'STATION', -4296207, -47014547, 17665, 3.7],
    ['Megumi Refueling', 'STATION', 29108876, 61780163, 12706, 8.13],
    ['Patch City', 'STATION', 14526917, -10272845, 2753, 4.64],
    ["Rat's Nest", 'STATION', -42308391, -7276095, 18514, 4.55],
    ["Rod's Fuel 'N Supplies", 'STATION', 41418353, -11259077, -9519, 9.73],
    ['Starlight Service Station', 'STATION', -14605364, 6564832, 1358, 10.79],
    ['PYR1 L1', 'LAGRANGE_POINT', -7090225, -2272462, 0, 3.8],
    ['PYR1 L2', 'LAGRANGE_POINT', -8713010, -2625678, 0, 3.8],
    ['PYR1 L3', 'LAGRANGE_POINT', 8274711, 2229681, 0, 3.8],
    ['PYR1 L4', 'LAGRANGE_POINT', -1893296, -8053202, 0, 3.8],
    ['PYR1 L5', 'LAGRANGE_POINT', -6027627, 5666241, 0, 3.8],
    ['PYR2 L1', 'LAGRANGE_POINT', 5587581, -7754529, 0, 3.8],
    ['PYR2 L2', 'LAGRANGE_POINT', 6662974, -9597453, 0, 3.8],
    ['PYR2 L3', 'LAGRANGE_POINT', -2707847, 10270479, 0, 3.8],
    ['PYR2 L5', 'LAGRANGE_POINT', -6127061, -8676079, 0, 3.8],
    ['PYR3 L2', 'LAGRANGE_POINT', -17714301, 8346988, 0, 3.8],
    ['PYR3 L4', 'LAGRANGE_POINT', -14623508, -10152319, 0, 3.8],
    ['PYR3 L5', 'LAGRANGE_POINT', 12638431, 12537403, 0, 3.8],
    ['PYR5 L1', 'LAGRANGE_POINT', -3522320, -38482740, 0, 3.8],
    ['PYR5 L3', 'LAGRANGE_POINT', 18302065, 38841342, 0, 3.8],
    ['PYR6 L1', 'LAGRANGE_POINT', -47417386, 46159163, 0, 3.8],
    ['PYR6 L2', 'LAGRANGE_POINT', -49918483, 50320251, 0, 3.8],
];

/** The radius of Hurston in kilometres. */
export const HURSTON_RADIUS = 1000;

/**
 * What belongs to the planet Hurston and is on at first, around its centre.
 *
 * @type {Figure[]}
 */
export const AROUND_HURSTON = [
    ['Aberdeen', 'MOON', 55301, 40956, 0, 4.43],
    ['Arial', 'MOON', 42216, -31476, 0, 2.18],
    ['Ita', 'MOON', -20262, 114914, 0, 1.22],
    ['Magda', 'MOON', -57771, -74465, 0, 3.06],
    ['Lorville', 'LANDING_ZONE', -329, -752, 572, 3.38],
    ['Everus Harbor', 'STATION', -508, -903, 496, 6.48],
    ['Broken Patch', 'OUTPOST', -740, -402, -544, 6.06],
    ['Covalex Distribution Centre S1DC06', 'OUTPOST', 743, 15, 671, 16.47],
    ["Cutter's Rig", 'OUTPOST', -455, -200, 868, 5.27],
    ['Dupree Industrial Manufacturing Facility', 'OUTPOST', 239, -970, 69, 18.21],
    ["Finn's Folly", 'OUTPOST', -197, -198, 962, 5.04],
    ['Greycat Stanton I Production Complex-B', 'OUTPOST', -407, -656, 636, 18.23],
    ['HDMS-Edmond', 'OUTPOST', -284, -731, 621, 7.02],
    ['HDMS-Hadley', 'OUTPOST', 626, -584, -518, 6.52],
    ['HDMS-Oparei', 'OUTPOST', -556, -73, -828, 6.43],
    ['HDMS-Pinewood', 'OUTPOST', 986, 90, 150, 7.83],
    ['HDMS-Stanhope', 'OUTPOST', -649, 198, 735, 7.58],
    ['HDMS-Thedus', 'OUTPOST', 443, 892, 102, 6.6],
    ['HDPC-Cassillo', 'OUTPOST', -790, 615, -2, 6.61],
    ['HDPC-Farnesway', 'OUTPOST', 129, 64, 990, 8.04],
    ['HDRSO-Baier', 'OUTPOST', -434, 302, 851, 6.24],
    ['HDRSO-Bardie', 'OUTPOST', -420, 440, 795, 6.81],
    ['HDRSO-Bersch', 'OUTPOST', -436, 420, 796, 6.93],
    ['HDRSO-Bowes', 'OUTPOST', -436, 431, 790, 6.84],
    ['HDRSO-Brel', 'OUTPOST', -420, 406, 814, 5.72],
    ['HDRSO-Cronshaw', 'OUTPOST', -422, 383, 825, 8.39],
    ['HDRSO-Foster', 'OUTPOST', -407, 373, 836, 6.75],
    ['HDRSO-Franz', 'OUTPOST', -454, 372, 812, 6.38],
    ['HDRSO-Giblin', 'OUTPOST', -549, 246, 802, 6.53],
    ['HDRSO-Hosley', 'OUTPOST', -986, -173, -1, 6.95],
    ['HDRSO-Malloy', 'OUTPOST', -982, -189, 40, 6.95],
    ['HDRSO-Marling', 'OUTPOST', -864, -475, -171, 7.34],
    ['HDRSO-McKuen', 'OUTPOST', -834, -515, -198, 7.63],
    ['HDRSO-Newman', 'OUTPOST', -808, -562, -178, 7.87],
    ['HDRSO-Olliff', 'OUTPOST', -786, -584, -204, 6.17],
    ['HDRSO-Pearce', 'OUTPOST', -785, -590, -189, 6.96],
    ['HDRSO-Sheppard', 'OUTPOST', -786, -600, -151, 8.13],
    ['HDRSO-Sims', 'OUTPOST', -751, -631, -194, 5.94],
    ['HDRSO-Stott', 'OUTPOST', -677, -709, -199, 6.12],
    ['HDRSO-Tillman', 'OUTPOST', -729, -687, 10, 7.2],
    ['HDRSO-Walker', 'OUTPOST', -610, -794, -16, 7.19],
    ['HDRSO-Wyatt', 'OUTPOST', -567, -815, -128, 6.73],
    ['HDSF-Adlai', 'OUTPOST', -237, -811, 538, 5.31],
    ['HDSF-Barnabas', 'OUTPOST', -896, 366, -252, 7.17],
    ['HDSF-Breckinridge', 'OUTPOST', -558, 681, -478, 8.72],
    ['HDSF-Colfax', 'OUTPOST', 902, 384, -204, 5.88],
    ['HDSF-Damaris', 'OUTPOST', -899, 420, -142, 6.71],
    ['HDSF-Elbridge', 'OUTPOST', 449, 839, 311, 6.68],
    ['HDSF-Hendricks', 'OUTPOST', 64, -969, -243, 7.53],
    ['HDSF-Hiram', 'OUTPOST', -943, -317, 123, 5.76],
    ['HDSF-Hobart', 'OUTPOST', -492, 768, 411, 6.17],
    ['HDSF-Ishmael', 'OUTPOST', -267, -159, 952, 6.45],
    ['HDSF-Millerand', 'OUTPOST', -848, 517, 128, 7.31],
    ['HDSF-Rufus', 'OUTPOST', -65, 11, -998, 5.54],
    ['HDSF-Sherman', 'OUTPOST', 899, -406, 168, 6.94],
    ['HDSF-Tamar', 'OUTPOST', 121, -811, -574, 5.85],
    ['HDSF-Tompkins', 'OUTPOST', 375, 725, 580, 7.36],
    ['HDSF-Zacharias', 'OUTPOST', 249, 398, -885, 7.31],
    ['Lowdown', 'OUTPOST', -93, 891, -449, 4.37],
    ['Ludlow', 'OUTPOST', -879, -468, 111, 3.29],
    ["Maker's Point", 'OUTPOST', -154, 128, 980, 6.24],
    ["Picker's Field", 'OUTPOST', -680, 262, -686, 5.94],
    ['Rappel', 'OUTPOST', 353, -662, 664, 3.12],
    ['Reclamation & Disposal Orinth', 'OUTPOST', 1, -794, 608, 13.74],
    ["Rico's Remains", 'OUTPOST', -119, -24, 994, 6.67],
    ['Sakura Sun Magnolia Workcenter', 'OUTPOST', -229, -865, -447, 15.02],
    ['Trilo', 'OUTPOST', 421, -902, 115, 2.11],
    ['Weeping Cove', 'OUTPOST', -455, -203, 867, 6.54],
    ['Zephyr', 'OUTPOST', 108, -134, 987, 3.23],
];
