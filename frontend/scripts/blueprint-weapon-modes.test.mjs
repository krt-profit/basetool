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
 * Regression tests for the blueprint recipe's fire-mode lines (REQ-INV-069, ADR-0449): which stat
 * the entries replace, each line's key, the values per projectile and per discharge at a quality,
 * a beam's damage per second and damage ranges, a tool beam's values, an entry without values, and
 * a mining laser's line (REQ-P4K-105).
 */

import assert from 'node:assert/strict';
import vm from 'node:vm';
import { flattenModule } from './flatten-module.mjs';

/** A detached element with the members the module uses. */
class FakeElement {
    constructor(tag) {
        this.tagName = tag;
        this.children = [];
        this.attributes = {};
        this.className = '';
        this.title = '';
        this.text = '';
    }
    set textContent(value) {
        this.text = String(value);
        this.children = [];
    }
    get textContent() {
        return this.text + this.children.map((child) => child.textContent).join('');
    }
    appendChild(child) {
        this.children.push(child);
        return child;
    }
    setAttribute(name, value) {
        this.attributes[name] = String(value);
    }
}

const context = vm.createContext({
    Intl,
    Map,
    Set,
    Number,
    Math,
    String,
    document: {
        createElement(tag) {
            return new FakeElement(tag);
        },
        createTextNode(text) {
            return { textContent: text };
        },
    },
    window: {
        krtI18nText(value, key) {
            return value || key;
        },
    },
});
vm.runInContext(
    flattenModule('personalinventory/personal-inventory-blueprint-weapon-modes.js'),
    context,
);
const fn = (/** @type {string} */ name) => vm.runInContext(name, context);
const modeStatOf = fn('modeStatOf');
const modesStateValue = fn('modesStateValue');
const namesSeveralAmmunitions = fn('namesSeveralAmmunitions');
const modeLineKey = fn('modeLineKey');
const formatModeRange = fn('formatModeRange');
const renderWeaponModeLines = fn('renderWeaponModeLines');

const DICT = {
    modeLines: 'Values per fire mode',
    modeLabel: 'Mode',
    modeKindCONDITIONAL: 'Conditional',
    modeKindRAPID: 'Automatic',
    modeKindCHARGED: 'Charged',
    modeRolePRIMARY: 'Primary ammunition',
    modeRoleSECONDARY: 'Secondary ammunition',
    modePellets: '{0} projectiles',
    modeDamage: 'Damage',
    modeDamagePerPellet: 'Damage per projectile',
    modeDamagePerShot: 'Damage per shot',
    modeDamagePerSecond: 'Damage per second',
    modeRange: 'Range',
    modeFullDamageRange: 'Full damage up to',
    modeZeroDamageRange: 'No damage from',
    statUnitMETER: 'm',
    modeKindBEAM: 'Beam',
    modeFireRate: 'Fire rate',
    modeNoValue: 'no value in the catalogue',
    statValueTitle: 'Base value → value at the chosen quality',
    statSourceP4K: 'Source: P4K',
    modeKindSALVAGE_REPAIR: 'Salvage/repair',
    modeKindHEALING: 'Healing',
    modeKindGATHERING: 'Gathering',
    modeHealthRepairRate: 'Repair rate',
    modeDamageMapRepairRate: 'Damage-map repair',
    modeMaterialEfficiency: 'Material efficiency',
    modeHealingDoseRate: 'Dose',
    modeDoseUnit: 'mSCU/s',
    modeCollectionRate: 'Collection rate',
    laserLine: 'Laser',
    laserThrottleMinimum: 'Minimum power',
    laserInstability: 'Instability',
    laserOptimalWindowSize: 'Optimal charge window',
    laserOptimalWindowRate: 'Optimal charge rate',
    laserResistance: 'Resistance',
    laserShatterDamage: 'Shatter damage',
    laserClusterFactor: 'Cluster factor',
    laserCatastrophicWindowRate: 'Catastrophic charge rate',
    laserInertMaterial: 'Inert material',
    modeAlpha: 'Alpha',
    modeNominalDps: 'DPS',
    modeFlightDistance: 'Flight distance',
    modeBaseValue: 'Base value without ingredient quality',
};

const shotgunPrimary = {
    modeIndex: 0,
    modeKind: 'CONDITIONAL',
    ammunitionRole: 'PRIMARY',
    pellets: 8,
    damagePerPellet: 5.75,
    fireRate: 385,
};
const shotgunSecondary = {
    modeIndex: 0,
    modeKind: 'CONDITIONAL',
    ammunitionRole: 'SECONDARY',
    pellets: 1,
    damagePerPellet: 50,
    fireRate: 200,
};
const charged = {
    modeIndex: 1,
    modeKind: 'CHARGED',
    ammunitionRole: null,
    pellets: null,
    damagePerPellet: null,
    fireRate: null,
};
const rapid = {
    modeIndex: 0,
    modeKind: 'RAPID',
    ammunitionRole: 'PRIMARY',
    pellets: 1,
    damagePerPellet: 13,
    fireRate: null,
};
const beam = {
    modeIndex: 1,
    modeKind: 'BEAM',
    ammunitionRole: null,
    pellets: null,
    damagePerPellet: null,
    fireRate: null,
    damagePerSecond: 1750,
};

assert.equal(modeStatOf('weapon_damage'), 'damage');
assert.equal(modeStatOf('weapon_firerate'), 'fireRate');
assert.equal(modeStatOf('health_maxhealth'), null);
assert.equal(modeStatOf(null), null);

assert.equal(modesStateValue([charged, rapid], 'damage'), true);
assert.equal(modesStateValue([charged, rapid], 'fireRate'), false, 'no entry states a fire rate');
assert.equal(modesStateValue([], 'damage'), false);
assert.equal(modesStateValue(null, 'damage'), false);
assert.equal(modesStateValue([charged, beam], 'damage'), true, 'a beam states its damage');
assert.equal(modesStateValue([beam], 'fireRate'), false, 'a beam states no fire rate');

assert.equal(namesSeveralAmmunitions([shotgunPrimary, shotgunSecondary]), true);
assert.equal(namesSeveralAmmunitions([rapid, { ...rapid, modeIndex: 1 }]), false);
assert.equal(namesSeveralAmmunitions([rapid, charged]), true, 'no role counts as an ammunition');

assert.equal(
    modeLineKey(shotgunPrimary, true, DICT),
    'Mode 1 · Conditional · Primary ammunition · 8 projectiles',
);
assert.equal(modeLineKey(rapid, false, DICT), 'Mode 1 · Automatic', 'one ammunition is not named');
assert.equal(modeLineKey(charged, true, DICT), 'Mode 2 · Charged', 'an entry without a role');

assert.equal(formatModeRange(5.75, 1.2, false, 1, 'de'), '5,75 → 6,9');
assert.equal(formatModeRange(5.75, 1.2, false, 8, 'de'), '46 → 55,2', 'per discharge');
assert.equal(formatModeRange(5.75, null, false, 8, 'en'), '46 → ?', 'an unknown modifier value');
assert.equal(formatModeRange(50, 5, true, 1, 'en'), '50 → 55', 'a summand');

const lines = renderWeaponModeLines(
    [shotgunPrimary, shotgunSecondary, charged],
    ['damage', 'fireRate'],
    DICT,
    'en',
    'rpm',
);
assert.equal(lines.element.className, 'krt-bp-mode-lines');
assert.equal(lines.element.attributes.role, 'group');
assert.equal(lines.element.attributes['aria-label'], 'Values per fire mode');
assert.equal(lines.element.children.length, 3, 'one line per entry, the charged mode included');
lines.show('damage', 1.2, false);
lines.show('fireRate', 1.2, false);
const [primaryLine, secondaryLine, chargedLine] = lines.element.children;
assert.equal(primaryLine.className, 'chip-line');
assert.equal(primaryLine.children[0].className, 'chip-line__key');
assert.equal(
    primaryLine.textContent,
    'Mode 1 · Conditional · Primary ammunition · 8 projectiles' +
        'Damage per projectile 5.75 → 6.9' +
        'Damage per shot 46 → 55.2' +
        'Fire rate 385 → 462 rpm',
);
assert.equal(primaryLine.children[1].className, 'chip chip--data');
assert.equal(
    primaryLine.children[1].title,
    'Base value → value at the chosen quality · Source: P4K',
);
assert.equal(
    secondaryLine.textContent,
    'Mode 1 · Conditional · Secondary ammunition' + 'Damage 50 → 60' + 'Fire rate 200 → 240 rpm',
    'one projectile shows the damage once',
);
assert.equal(chargedLine.textContent, 'Mode 2 · Charged' + 'no value in the catalogue');
assert.equal(chargedLine.children[1].className, 'text-muted');

lines.show('damage', null, false);
assert.ok(primaryLine.textContent.includes('Damage per shot 46 → ?'), 'an unknown factor');
assert.ok(primaryLine.textContent.includes('Fire rate 385 → 462 rpm'), 'the other stat stays');

const rateOnly = renderWeaponModeLines([rapid], ['fireRate'], DICT, 'en', 'rpm');
assert.equal(
    rateOnly.element.children[0].textContent,
    'Mode 1 · Automatic' + 'no value in the catalogue',
    'an entry without the shown stat names no value',
);

const beamLines = renderWeaponModeLines([rapid, beam], ['damage', 'fireRate'], DICT, 'en', 'rpm');
beamLines.show('damage', 1.2, false);
beamLines.show('fireRate', 1.2, false);
/**
 * Lists the text of each child of a chip line: its key, then one entry per chip.
 *
 * @param {FakeElement} line the rendered chip line
 * @returns {string[]} the children's texts in order
 */
const partsOf = (line) => line.children.map((child) => child.textContent);
assert.deepEqual(
    partsOf(beamLines.element.children[1]),
    ['Mode 2 · Beam', 'Damage per second 1,750 → 2,100'],
    'a beam shows its damage per second, scaled by the damage modifier, and no fire rate',
);
assert.deepEqual(
    partsOf(beamLines.element.children[0]),
    ['Mode 1 · Automatic · Primary ammunition', 'Damage 13 → 15.6'],
    'a projectile keeps its damage label beside a beam',
);

const miningBeam = { ...beam, modeIndex: 0, fullDamageRange: 60, zeroDamageRange: 180 };
const rangedLines = renderWeaponModeLines([miningBeam], ['damage'], DICT, 'en', 'rpm');
rangedLines.show('damage', 1.2, false);
assert.deepEqual(
    partsOf(rangedLines.element.children[0]),
    [
        'Mode 1 · Beam',
        'Damage per second 1,750 → 2,100',
        'Full damage up to 60 m',
        'No damage from 180 m',
    ],
    'the ranges of a beam follow its damage and stay as they are at any quality',
);
assert.equal(rangedLines.element.children[0].children[2].title, 'Source: P4K');
assert.equal(rangedLines.element.children[0].children[2].className, 'chip chip--data');

const abruptBeam = { ...miningBeam, fullDamageRange: 10, zeroDamageRange: 10 };
const abruptLines = renderWeaponModeLines([abruptBeam], ['damage'], DICT, 'de', 'rpm');
abruptLines.show('damage', 1.2, false);
assert.deepEqual(
    partsOf(abruptLines.element.children[0]).slice(2),
    ['Range 10 m'],
    'a beam whose full damage reaches as far as the beam shows one range',
);

const halfStated = { ...miningBeam, fullDamageRange: 4000, zeroDamageRange: null };
assert.deepEqual(
    partsOf(
        renderWeaponModeLines([halfStated], ['damage'], DICT, 'en', 'rpm').element.children[0],
    ).slice(2),
    ['Full damage up to 4,000 m'],
    'an unstated range is left out',
);

assert.deepEqual(
    partsOf(
        renderWeaponModeLines([miningBeam], ['fireRate'], DICT, 'en', 'rpm').element.children[0],
    ),
    ['Mode 1 · Beam', 'no value in the catalogue'],
    'the ranges belong to the damage and stay off a line without it',
);
const repairBeam = {
    modeIndex: 0,
    modeKind: 'SALVAGE_REPAIR',
    healthRepairRate: 310,
    damageMapRepairRate: 10,
    materialEfficiency: 0.8,
};
const healingBeam = { modeIndex: 1, modeKind: 'HEALING', healingDoseRate: 8 };
const gatheringBeam = { modeIndex: 1, modeKind: 'GATHERING', collectionRate: 4 };
const toolLines = renderWeaponModeLines(
    [repairBeam, healingBeam, gatheringBeam],
    ['damage'],
    DICT,
    'en',
    'rpm',
);
toolLines.show('damage', 1.2, false);
assert.deepEqual(
    toolLines.element.children.map(partsOf),
    [
        [
            'Mode 1 · Salvage/repair',
            'Repair rate 310',
            'Damage-map repair 10',
            'Material efficiency 0.8',
        ],
        ['Mode 2 · Healing', 'Dose 8 mSCU/s'],
        ['Mode 2 · Gathering', 'Collection rate 4'],
    ],
    'a tool beam shows its own values, which stay as they are at any quality',
);
assert.equal(toolLines.element.children[2].children[1].title, 'Source: P4K');
assert.equal(toolLines.element.children[2].children[1].className, 'chip chip--data');

const miningWithGathering = renderWeaponModeLines(
    [{ ...miningBeam, fullDamageRange: null, zeroDamageRange: null }, gatheringBeam],
    ['damage'],
    DICT,
    'de',
    'rpm',
);
miningWithGathering.show('damage', 1.2, false);
assert.deepEqual(
    partsOf(miningWithGathering.element.children[1]),
    ['Mode 2 · Gathering', 'Collection rate 4'],
    'a gathering beam beside a mining beam shows its collection rate, not „no value"',
);

const hofstede = {
    throttleMinimum: 0.1,
    instability: 10,
    optimalWindowSize: 60,
    optimalWindowRate: 20,
    resistance: -30,
    shatterDamage: null,
    clusterFactor: null,
    catastrophicWindowRate: 0,
    inertMaterial: -40,
};
const withLaser = renderWeaponModeLines([miningBeam], ['damage'], DICT, 'en', 'rpm', hofstede);
withLaser.show('damage', 1.2, false);
assert.equal(withLaser.element.children.length, 2, 'the laser line follows the fire-mode lines');
assert.deepEqual(
    partsOf(withLaser.element.children[1]),
    [
        'Laser',
        'Minimum power 10 %',
        'Instability +10 %',
        'Optimal charge window +60 %',
        'Optimal charge rate +20 %',
        'Resistance -30 %',
        'Catastrophic charge rate ±0 %',
        'Inert material -40 %',
    ],
    'a mining laser shows its throttle minimum and each stated modifier, a present zero included',
);
assert.equal(withLaser.element.children[1].children[1].title, 'Source: P4K');
assert.equal(withLaser.element.children[1].children[1].className, 'chip chip--data');

const germanLaser = renderWeaponModeLines([miningBeam], ['damage'], DICT, 'de', 'rpm', {
    throttleMinimum: 0.25,
    resistance: 12.5,
});
assert.deepEqual(
    partsOf(germanLaser.element.children[1]),
    ['Laser', 'Minimum power 25 %', 'Resistance +12,5 %'],
    'a laser value is formatted in the page language',
);

const silentLaser = renderWeaponModeLines([miningBeam], ['damage'], DICT, 'en', 'rpm', {
    throttleMinimum: null,
    instability: null,
});
assert.equal(silentLaser.element.children.length, 1, 'a laser without values adds no line');
assert.equal(
    renderWeaponModeLines([miningBeam], ['damage'], DICT, 'en', 'rpm', null).element.children
        .length,
    1,
    'an item without a laser adds no line',
);
const projected = renderWeaponModeLines(
    [{ ...shotgunPrimary, alpha: 46, nominalDps: 295.1666666666667, flightDistance: 600 }],
    ['damage'],
    DICT,
    'en',
    'rpm',
);
projected.show('damage', 1.2, false);
const projectedLine = projected.element.children[0];
assert.deepEqual(
    partsOf(projectedLine).slice(3),
    ['Alpha 46', 'DPS 295', 'Flight distance 600 m'],
    'a projectile entry shows its base alpha, damage per second and flight distance',
);
assert.equal(
    projectedLine.children[3].title,
    'Base value without ingredient quality · Source: P4K',
    'the projection values are base values',
);
const unprojected = renderWeaponModeLines([charged], ['damage'], DICT, 'en', 'rpm');
assert.deepEqual(
    partsOf(unprojected.element.children[0]),
    ['Mode 2 · Charged', 'no value in the catalogue'],
    'a charged entry without alpha shows no projection values',
);
console.log('blueprint-weapon-modes: all assertions passed');
