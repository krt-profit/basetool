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
 * Regression tests for the mark of an estimated value in the recipe view (REQ-INV-075,
 * REQ-LCALC-001): a ship weapon's changed fire rate, the DPS computed from it and the DPS of a
 * sequence carry it with their assumption; an alpha, another base DPS and a personal weapon do not.
 * A line at the qualities names the entry its values belong to (REQ-INV-074).
 */

import assert from 'node:assert/strict';
import vm from 'node:vm';
import { flattenModule } from './flatten-module.mjs';

/** A detached element with the members the modules use. */
class FakeElement {
    constructor(tag) {
        this.tagName = tag;
        this.children = [];
        this.className = '';
        this.title = '';
        this.text = '';
        this.classList = {
            add: (name) => {
                this.className = `${this.className} ${name}`.trim();
            },
        };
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
    replaceChildren() {
        this.children = [];
        this.text = '';
    }
    setAttribute() {}
    removeAttribute() {}
    /** @returns {FakeElement[]} this element and every element below it */
    all() {
        return [this, ...this.children.flatMap((child) => (child.all ? child.all() : []))];
    }
}

const ASSUMED = ['SHIP_WEAPON_FIRE_RATE'];
const DICT = {
    estimated: 'geschätzt',
    assumptionSHIP_WEAPON_FIRE_RATE: 'Nur angenommen.',
    modeLabel: 'Modus',
    modeRolePRIMARY: 'Primärmunition',
    modeRoleSECONDARY: 'Sekundärmunition',
    modePellets: '{0} Projektile',
    modeKindRAPID: 'Dauerfeuer',
    modeAlpha: 'Alpha',
    modeNominalDps: 'DPS',
    modeSequenceDps: 'DPS der Abfolge',
    modeKindSEQUENCE: 'Abfolge',
    assumptionSEQUENCE_TIMING: 'Pausen angenommen.',
    modeDamage: 'Schaden',
    modeFireRate: 'Feuerrate',
};

let answer = null;
let pending = null;
const context = vm.createContext({
    Intl,
    Map,
    Set,
    JSON,
    document: {
        createElement: (tag) => new FakeElement(tag),
        createTextNode: (text) => ({ textContent: text }),
    },
    answerRequest: async () => ({ ok: true, body: answer }),
    window: {
        krtI18nText: (value, key) => value || key,
        clearTimeout() {},
        setTimeout(callback) {
            pending = callback;
        },
    },
});
vm.runInContext(
    flattenModule('personalinventory/personal-inventory-blueprint-quality.js', {
        '/js/kernel/krt-fetch.js': 'const krtFetch = { write: () => answerRequest() };',
    }),
    context,
);
const fn = (name) => vm.runInContext(name, context);
const estimatedMark = fn('estimatedMark');
const assumptionNote = fn('assumptionNote');
const markedAssumptions = fn('markedAssumptions');
const showMark = fn('showMark');
const renderWeaponModeLines = fn('renderWeaponModeLines');
const createQualityView = fn('createQualityView');

/**
 * Lists the marks below an element.
 *
 * @param {FakeElement} element the element
 * @returns {FakeElement[]} the marks
 */
const marksOf = (element) =>
    element.all().filter((e) => e.className === 'krt-bp-estimated' && !e.hidden);

const mark = estimatedMark(ASSUMED, DICT);
assert.equal(mark.textContent, 'geschätzt');
assert.equal(mark.title, 'Nur angenommen.', 'the mark names its assumption');
assert.equal(estimatedMark([], DICT), null, 'an evidenced value has no mark');
assert.equal(estimatedMark(undefined, DICT), null);
assert.equal(
    assumptionNote(ASSUMED, DICT).textContent,
    'geschätzt Nur angenommen.',
    'the note reads without a tooltip',
);
assert.equal(assumptionNote([], DICT), null);

const TIMED = ['SEQUENCE_TIMING'];
const timedModes = [
    { modeIndex: 0, nominalDpsAssumptions: TIMED },
    { modeIndex: 0, nominalDpsAssumptions: TIMED },
    { modeIndex: 1, nominalDpsAssumptions: [] },
];
assert.equal(
    assumptionNote(markedAssumptions(ASSUMED, timedModes), DICT).textContent,
    'geschätzt Nur angenommen. Pausen angenommen.',
    'the note names each assumption once',
);
assert.equal(markedAssumptions(undefined, [{ modeIndex: 0 }]).length, 0);

const rapid = {
    modeIndex: 0,
    modeKind: 'RAPID',
    pellets: 1,
    damagePerPellet: 10,
    fireRate: 600,
    alpha: 10,
    nominalDps: 100,
};
const { element: shipLines, show } = renderWeaponModeLines(
    [rapid],
    ['damage', 'fireRate'],
    DICT,
    'de',
    'rpm',
    null,
    ASSUMED,
);
assert.equal(marksOf(shipLines).length, 0, 'no quality is shown yet');
show('fireRate', 1, false);
assert.equal(marksOf(shipLines).length, 0, 'a factor of 1 changes nothing');
show('fireRate', 0, true);
assert.equal(marksOf(shipLines).length, 0, 'a summand of 0 changes nothing');
show('damage', 1.2, false);
assert.equal(marksOf(shipLines).length, 0, 'a changed damage is evidenced');
show('fireRate', 1.2, false);
const markedChips = shipLines
    .all()
    .filter((e) => e.className === 'chip chip--data' && marksOf(e).length > 0);
assert.equal(markedChips.length, 1, 'only the fire rate is marked, not damage, alpha or base DPS');
assert.match(markedChips[0].textContent, /^Feuerrate .* geschätzt$/);
assert.equal(
    marksOf(
        renderWeaponModeLines([rapid], ['damage', 'fireRate'], DICT, 'de', 'rpm', null, []).element,
    ).length,
    0,
    'a personal weapon has no mark',
);

const chipMark = estimatedMark(ASSUMED, DICT);
showMark(chipMark, 1, false);
assert.equal(chipMark.hidden, true, 'a chip without a change has no mark');
showMark(chipMark, null, false);
assert.equal(chipMark.hidden, true, 'an unknown change has no mark');
showMark(chipMark, 0.9, false);
assert.equal(chipMark.hidden, false, 'a chip with a change has the mark');
showMark(chipMark, 1, true);
assert.equal(chipMark.hidden, false, 'a summand of 1 is a change');
showMark(null, 0.9, false);

const modifier = (propertyKey, index) => ({
    propertyKey,
    label: propertyKey,
    valueKind: 'MULTIPLIER',
    recipePosition: {
        tierIndex: 0,
        slotPath: [{ type: 'mandatory' }, { type: 'option', index }],
    },
});

/**
 * Creates the quality view of a weapon.
 *
 * @param {...object} modes the fire-mode entries
 * @returns {object} the view
 */
const viewOf = (...modes) =>
    createQualityView(
        {
            requirementGroups: [
                {
                    recipePosition: modifier('', 0).recipePosition,
                    modifiers: [modifier('weapon_damage', 0), modifier('weapon_firerate', 0)],
                },
            ],
            weaponModes: modes,
        },
        '/quality',
        DICT,
        'de',
        {},
    );

/**
 * Shows the answer in the view.
 *
 * @param {any} shown the view
 * @returns {Promise<FakeElement[]>} the lines
 */
async function linesOf(shown) {
    shown.refresh();
    pending();
    await new Promise((resolve) => setImmediate(resolve));
    return shown.element.all().filter((e) => e.tagName === 'li');
}

/**
 * Shows a computed answer in the view.
 *
 * @param {any} shown the view
 * @param {string[]} fireRateAssumptions the assumptions of the changed fire rate
 * @param {string[]} nominalDpsAssumptions the assumptions of the DPS
 * @returns {Promise<FakeElement[]>} the lines
 */
async function linesAt(shown, fireRateAssumptions, nominalDpsAssumptions) {
    answer = {
        rejection: null,
        stats: [
            { propertyKey: 'weapon_damage', state: 'ADJUSTED', change: 1.1, assumptions: [] },
            {
                propertyKey: 'weapon_firerate',
                state: 'ADJUSTED',
                change: 1.2,
                assumptions: fireRateAssumptions,
            },
        ],
        weaponModes: [
            {
                modeIndex: 0,
                alpha: 11,
                nominalDps: 132,
                fireRateAssumptions,
                nominalDpsAssumptions,
            },
        ],
    };
    return linesOf(shown);
}

const [damage, fireRate, modeLine] = await linesAt(viewOf(rapid), ASSUMED, ASSUMED);
assert.equal(marksOf(damage).length, 0, 'the changed damage is evidenced');
assert.match(fireRate.textContent, /geschätzt$/);
assert.match(modeLine.textContent, /Alpha 11 · DPS 132 geschätzt$/, 'the mark follows the DPS');
assert.equal(
    (await linesAt(viewOf(rapid), [], [])).flatMap(marksOf).length,
    0,
    'a personal weapon has no mark',
);

const sequence = { ...rapid, modeKind: 'SEQUENCE', nominalDpsAssumptions: TIMED };
const [, , sequenceMode] = await linesAt(viewOf(sequence), [], TIMED);
assert.match(sequenceMode.textContent, /Alpha 11 · DPS der Abfolge 132 geschätzt$/);
assert.equal(marksOf(sequenceMode)[0].title, 'Pausen angenommen.');

const sequenceChips = renderWeaponModeLines(
    [sequence],
    ['damage'],
    DICT,
    'de',
    'rpm',
    null,
    ASSUMED,
)
    .element.all()
    .filter((e) => e.className === 'chip chip--data' && marksOf(e).length > 0);
assert.equal(sequenceChips.length, 1, 'of the base values only the DPS of the sequence is marked');
assert.equal(sequenceChips[0].textContent, 'DPS der Abfolge 100 geschätzt');

const primary = { ...rapid, ammunitionRole: 'PRIMARY' };
const secondary = { ...rapid, ammunitionRole: 'SECONDARY', pellets: 8 };
answer = {
    stats: [],
    weaponModes: [
        { modeIndex: 0, alpha: 11, nominalDps: 110 },
        { modeIndex: 0, alpha: 88, nominalDps: 880 },
    ],
};
assert.equal(
    (await linesOf(viewOf(primary, secondary))).map((line) => line.textContent).join('\n'),
    [
        'Modus 1 · Dauerfeuer · Primärmunition Alpha 11 · DPS 110',
        'Modus 1 · Dauerfeuer · Sekundärmunition · 8 Projektile Alpha 88 · DPS 880',
    ].join('\n'),
    'two entries of one fire mode keep their own names',
);
assert.equal(
    (await linesOf(viewOf({ ...primary, modeIndex: 1 }, secondary))).length,
    1,
    'values of another fire mode than the shown entry have no line',
);

console.log('blueprint-evidence: all assertions passed');
