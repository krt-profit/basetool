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
 * Regression tests for the P4K catalogue admin pages (REQ-P4K-037, REQ-P4K-048): each page module runs in a vm
 * context over a fake DOM, with the transport, the modal, the toasts and the section seam replaced by
 * recording stand-ins, and is driven through the functions its event handlers call.
 */

import assert from 'node:assert/strict';
import vm from 'node:vm';
import { flattenModule } from './flatten-module.mjs';

let failures = 0;

/** Runs one named async case, recording rather than throwing so every case reports. */
async function test(name, fn) {
    try {
        await fn();
        console.log(`ok - ${name}`);
    } catch (e) {
        failures += 1;
        console.error(`not ok - ${name}\n${e.stack}`);
    }
}

/** The stand-ins of the modules that reach the network, the DOM chrome or the live-sync socket. */
const STUBS = {
    '/js/kernel/toast.js': [
        'function showFrontendErrorToast(m) { __ui.errors.push(m); }',
        'function showFrontendSuccessToast(m) { __ui.successes.push(m); }',
        'function showKrtConfirm(title, message, confirm) {',
        '  __ui.confirms.push({ title, message, confirm });',
        '  return Promise.resolve(__ui.confirmAnswer);',
        '}',
    ].join('\n'),
    '/js/kernel/krt-modal.js':
        'const krtModal = { open(id) { __ui.opened.push(id); __ui.shown = id; }, close(id) { __ui.closed.push(id); __ui.shown = null; }, isOpen(id) { return __ui.shown === id; } };',
    '/js/kernel/krt-fetch.js': [
        'const krtFetch = {',
        '  get(url, opts) { return __net.read(url, opts || {}); },',
        '  getJson(url, opts) { return __net.read(url, opts || {}); },',
        '  write(opts) { __net.writes.push(opts); return Promise.resolve(__net.writeResult || { ok: false }); },',
        '};',
    ].join('\n'),
    '/js/kernel/krt-html.js': [
        'function krtHtml(strings, ...values) { return { strings, values }; }',
        'krtHtml.set = (el, markup) => { el.markup = markup; };',
    ].join('\n'),
    '/js/kernel/krt-i18n.js':
        'function krtI18nText(value, key) { return value == null ? key : value; }',
    '/js/kernel/krt-page-sections.js': [
        'const krtPageSections = { create(cfg) { __live.sections.push(cfg);',
        '  return { write(opts) { return krtFetch.write(opts); },',
        '    notify(keys) { __live.notified.push(keys); } }; } };',
    ].join('\n'),
};

/**
 * The shared helpers under the local names the starmap and shops pages import them as; the
 * flattened script has one scope, so the pages' own functions of the helpers' names would clash.
 */
const LINK_ADMIN_AS_IMPORTED = [
    'const $ = (id) => document.getElementById(id);',
    'const dictionaryLabels = () => (key) => __ui.labels[key] ?? key;',
    'const filterValue = (id) => ($(id) ? $(id).value.trim() : "");',
    'const idOf = (entry) => entry.id || "";',
    'const jsonReader = () => (url, target) => krtFetch.getJson(url, { key: target });',
    'const forgetRead = () => {};',
    'const sendLinkChange = (change) => { __ui.linkChanges.push(change); return Promise.resolve(false); };',
    'const showCandidates = () => {};',
    'const swapRow = () => null;',
    'const bindTypedFilter = () => {};',
    'const bindLinkRowActions = () => {};',
    'const createLinkPicker = (cfg) => {',
    '  const picker = { cfg, opened: [], dismissed: 0,',
    '    open(entry) { picker.opened.push(entry); }, dismiss() { picker.dismissed += 1; } };',
    '  __ui.pickers.push(picker);',
    '  return picker;',
    '};',
].join('\n');

/** The starmap page's stand-ins: the shared helpers. */
const STARMAP_STUBS = {
    '/js/catalogue/catalogue-link-admin.js': LINK_ADMIN_AS_IMPORTED,
};

/** A fake element with the properties the page modules read and write. */
class FakeElement {
    /** @param {string} id the element id */
    constructor(id) {
        this.id = id;
        this.value = '';
        this.textContent = '';
        this.hidden = false;
        this.dataset = {};
        this.markup = null;
        this.listeners = {};
        this.attributes = {};
        this.classes = new Set();
        this.classList = {
            add: (name) => this.classes.add(name),
            remove: (name) => this.classes.delete(name),
        };
    }

    addEventListener(type, listener) {
        this.listeners[type] = listener;
    }

    setAttribute(name, value) {
        this.attributes[name] = String(value);
    }

    getAttribute(name) {
        return this.attributes[name] ?? null;
    }

    removeAttribute(name) {
        delete this.attributes[name];
    }

    focus() {
        this.focused = true;
    }

    querySelectorAll() {
        return [];
    }

    hasChildNodes() {
        return this.markup !== null;
    }

    reset() {
        this.value = '';
    }
}

class FakeInput extends FakeElement {}
class FakeSelect extends FakeElement {}
class FakeTextArea extends FakeElement {}
class FakeForm extends FakeElement {
    /** @param {string} id the element id @param {FakeElement[]} fields the fields it resets */
    constructor(id, fields) {
        super(id);
        this.fields = fields;
    }

    reset() {
        this.fields.forEach((f) => f.reset());
    }
}

/**
 * Loads a page module into a fresh context whose document is still loading, so its init does not
 * run and the test drives the handlers itself.
 *
 * @param {string} entry the module below `static/js`
 * @param {Record<string, FakeElement>} elements the elements by id
 * @param {(url: string, opts: object) => Promise<unknown>} read answers the transport's reads
 * @param {Record<string, string>} [extraStubs] further modules to replace, keyed by path
 */
function load(entry, elements, read = () => new Promise(() => {}), extraStubs = {}) {
    const ui = {
        errors: [],
        successes: [],
        opened: [],
        closed: [],
        shown: null,
        pickers: [],
        linkChanges: [],
        confirms: [],
        confirmAnswer: true,
        labels: {},
    };
    const net = { read, writes: [] };
    const live = { sections: [], notified: [] };
    const context = vm.createContext({
        console,
        Promise,
        Map,
        Set,
        URLSearchParams,
        FormData: class {
            append() {}
        },
        __ui: ui,
        __net: net,
        __live: live,
        HTMLElement: FakeElement,
        Element: FakeElement,
        HTMLInputElement: FakeInput,
        HTMLSelectElement: FakeSelect,
        HTMLTextAreaElement: FakeTextArea,
        HTMLFormElement: FakeForm,
        HTMLButtonElement: class extends FakeElement {},
        CSS: { escape: (s) => s },
        window: {
            setTimeout,
            setInterval: () => 1,
            clearInterval() {},
            krtStarmapI18n: {},
            krtShopsI18n: {},
            krtFactionsI18n: {},
            krtP4kImportI18n: {},
        },
        document: {
            readyState: 'loading',
            documentElement: { lang: 'de' },
            addEventListener() {},
            getElementById: (id) => elements[id] || null,
            querySelector: () => null,
            createElement: () => new FakeElement(''),
        },
    });
    vm.runInContext(flattenModule(entry, { ...STUBS, ...extraStubs }), context);
    return { fn: (name) => vm.runInContext(name, context), ui, net, live };
}

await test('the storage-place dialog starts with an empty name, never the game-text P4K name', async () => {
    const name = new FakeInput('starmap-storage-name');
    const description = new FakeTextArea('starmap-storage-description');
    const elements = {
        'starmap-storage-form': new FakeForm('starmap-storage-form', [name, description]),
        'starmap-storage-object': new FakeElement('starmap-storage-object'),
        'starmap-storage-name': name,
        'starmap-storage-description': description,
    };
    const page = load('catalogue/starmap.js', elements, undefined, {
        '/js/catalogue/catalogue-link-admin.js': LINK_ADMIN_AS_IMPORTED,
    });
    page.fn('openStorageDialog')({
        id: 'o-1',
        name: 'Seraphim Station',
        nameDe: 'Seraphim-Station',
        className: 'station_seraphim',
    });
    assert.equal(name.value, '', 'the admin types the curated name');
    assert.equal(
        elements['starmap-storage-object'].textContent,
        'Seraphim Station',
        'the dialog shows the English game name of the object the place goes on',
    );
    assert.deepEqual(page.ui.opened, ['starmap-storage-modal']);

    page.fn('openStorageDialog')({
        id: 'o-2',
        name: 'Area18',
        className: 'Stanton3_Area18',
        uexPlaces: [
            { kind: 'CITY', id: 'c-1', name: 'Area 18' },
            { kind: 'SPACE_STATION', id: 's-1', name: 'Area 18 Port' },
        ],
    });
    assert.equal(name.value, 'Area 18', 'a UEX place gives the curated name its first value');
});

/**
 * Renders the stand-in `krtHtml` markup to text, its nested markup included.
 *
 * @param {unknown} markup a value the stand-in returned, or a plain value
 * @returns {string} the text
 */
function rendered(markup) {
    if (Array.isArray(markup)) return markup.map(rendered).join('');
    if (markup && typeof markup === 'object' && 'strings' in markup) {
        const { strings, values } = /** @type {{ strings: string[], values: unknown[] }} */ (
            markup
        );
        return strings.reduce(
            (out, part, i) => out + part + (i < values.length ? rendered(values[i]) : ''),
            '',
        );
    }
    return markup == null ? '' : String(markup);
}

await test('the storage cell shows the registration, its noteworthy flags and the inventory it uses', async () => {
    const page = load('catalogue/starmap.js', {}, undefined, {
        '/js/catalogue/catalogue-link-admin.js': LINK_ADMIN_AS_IMPORTED,
    });
    const storageCell = page.fn('storageCell');

    const registered = rendered(
        storageCell({
            id: 'o-1',
            storage: { slots: 2, visibleToPlayer: false, lawful: false, impoundLocation: true },
        }),
    );
    assert.match(registered, /chip--info">storageRegistered</);
    assert.match(registered, /chip--data">storageSlots: 2</);
    assert.match(registered, /chip--muted">storageNotVisibleToPlayer</);
    assert.match(registered, /chip--warning">storageImpound</);
    assert.match(registered, /chip--warning">storageUnlawful</);

    const plain = rendered(
        storageCell({
            id: 'o-2',
            storage: { slots: 1, visibleToPlayer: true, lawful: true, impoundLocation: false },
        }),
    );
    assert.match(plain, /storageRegistered/);
    assert.doesNotMatch(
        plain,
        /storageSlots|storageNotVisibleToPlayer|storageImpound|storageUnlawful/,
    );

    const redirected = rendered(
        storageCell({
            id: 'o-3',
            storageInventory: {
                id: 'o-4',
                name: 'Lazarus Hub',
                nameDe: 'Lazarus-Knoten',
                className: 'hub',
            },
        }),
    );
    assert.doesNotMatch(redirected, /chip/);
    assert.match(redirected, /cell-sub">storageInventory: Lazarus Hub</);

    assert.equal(
        rendered(storageCell({ id: 'o-5' })),
        '',
        'an unregistered object leaves the cell empty',
    );
});

await test('a name gets the symbol of its place when the map shows it', async () => {
    const reads = [];
    const answers = [() => Promise.resolve(['o-1']), () => Promise.reject(new Error('down'))];
    const page = load(
        'catalogue/starmap.js',
        {},
        (url) => {
            reads.push(url);
            return answers.shift()();
        },
        STARMAP_STUBS,
    );
    page.ui.labels.mapLink = 'Show {0} on the map';
    const place = (id, name) =>
        Object.assign(new FakeElement(''), { dataset: { mapObject: id, mapName: name } });
    const list = new FakeElement('starmap-objects');
    const [shown, hidden] = [place('o-1', 'Gold $& Co'), place('o-2', 'Yela')];
    list.querySelectorAll = () => [shown, hidden];

    page.fn('showSymbols')(list);
    await settled();

    assert.deepEqual(reads, ['/starmap/shown?id=o-1&id=o-2']);
    assert.match(rendered(shown.markup), /href="\/starmap\?object=o-1&tab=overview"/);
    assert.match(rendered(shown.markup), /aria-label="Show Gold \$& Co on the map"/);
    assert.equal(hidden.markup, null, 'an object the map does not show has no symbol');

    shown.markup = null;
    page.fn('showSymbols')(list);
    await settled();
    assert.equal(shown.markup, null, 'without the map the list stands without symbols');

    page.fn('showSymbols')(new FakeElement('empty'));
    await settled();
    assert.equal(reads.length, 2, 'a list without places asks for nothing');

    const row = rendered(page.fn('placeRow')({ id: 'c-1', name: 'Area 18' }));
    assert.doesNotMatch(row, /data-map-object/, 'an unlinked row has no place');
});

/** A moon as the object list shows it. */
const MOON = {
    id: 'o-1',
    version: 3,
    className: 'Stanton2b',
    type: 'Moon',
    visible: true,
    visibilityOverride: null,
    surfaceType: 'DESERT',
    hasSurface: true,
};

await test('only a planet or moon offers a surface type, with the current one marked', () => {
    const page = load('catalogue/starmap.js', {}, undefined, STARMAP_STUBS);
    const objectRow = page.fn('objectRow');

    const moon = rendered(objectRow(MOON));
    assert.match(moon, /data-setting="visibility" data-current="" aria-label="overrideLabel"/);
    assert.match(moon, /data-setting="surface" data-current="DESERT" aria-label="surfaceLabel"/);
    assert.match(
        moon,
        /<span aria-hidden="true">surfaceLabel:<\/span><select data-setting="surface"/,
    );
    assert.match(moon, /<option value="VOLCANIC">surface.VOLCANIC</);

    const station = rendered(objectRow({ ...MOON, surfaceType: null, hasSurface: false }));
    assert.match(station, /data-setting="visibility"/);
    assert.doesNotMatch(station, /data-setting="surface"/);
});

await test('a changed setting is sent with the version shown and falls back when refused', async () => {
    const page = load('catalogue/starmap.js', {}, undefined, STARMAP_STUBS);
    page.fn('shownObjects').set(MOON.id, MOON);
    const row = new FakeElement('row');
    row.dataset.objectId = MOON.id;
    const change = async (setting, current, value) => {
        const select = new FakeSelect('select');
        Object.assign(select.dataset, { setting, current });
        select.value = value;
        select.closest = () => row;
        page.fn('onSettingChange')(select);
        await settled();
        return select;
    };

    const refused = await change('surface', 'DESERT', 'ICE');
    await change('visibility', '', 'HIDDEN');
    await change('surface', 'DESERT', '');
    assert.deepEqual(
        page.net.writes.map(({ url, payload }) => [url, { ...payload }]),
        [
            ['/admin/starmap/objects/o-1/surface-type', { surfaceType: 'ICE', version: 3 }],
            ['/admin/starmap/objects/o-1/visibility', { override: 'HIDDEN', version: 3 }],
            ['/admin/starmap/objects/o-1/surface-type', { surfaceType: null, version: 3 }],
        ],
    );
    assert.equal(refused.value, 'DESERT', 'a refused change shows the stored type again');
});

await test('a link row with a storage place names it and offers no clear', () => {
    const page = load('catalogue/starmap.js', {}, undefined, {
        '/js/catalogue/catalogue-link-admin.js': LINK_ADMIN_AS_IMPORTED,
    });
    const placeRow = page.fn('placeRow');
    const linked = {
        id: 'c-1',
        kind: 'CITY',
        name: 'Area 18',
        starmapObjectId: 'o-1',
        starmapObjectClassName: 'Stanton3_Area18',
        manual: true,
    };

    const free = rendered(placeRow({ ...linked, starSystem: 'Stanton' }));
    assert.match(free, /<td data-label="system">Stanton<\/td><td data-label="linkedObject">/);
    assert.match(free, /data-link-action="CLEAR"/);
    assert.doesNotMatch(free, /storagePlace/);

    const placed = rendered(
        placeRow({ ...linked, storagePlaceId: 'l-1', storagePlaceName: 'Area18 Lager' }),
    );
    assert.match(placed, /cell-sub">storagePlace: Area18 Lager</);
    assert.doesNotMatch(placed, /data-link-action="CLEAR"/);
    assert.match(placed, /data-link-action="RELEASE"/);
});

/** A city row whose storage place stands for the object it links to. */
const PLACED_CITY = {
    id: 'c-1',
    kind: 'CITY',
    name: 'Area 18',
    starmapObjectId: 'o-1',
    manual: false,
    storagePlaceId: 'o-1',
    storagePlaceName: 'Area18 Lager',
    storagePlaceObject: { id: 'o-1', guid: 'g-1', name: 'Area18', className: 'Stanton3_Area18' },
};

/** The dictionary entries of the link's questions, with their placeholders. */
const LINK_QUESTIONS = {
    relinkText: '{2} on {1} as {0}, to {3}',
    leaveText: '{0} stays on {1}.',
    joinText: '{0} on {1} takes {2}.',
};

/** A button of the storage-place choice, as a click's target. */
class ChoiceButton extends FakeElement {
    /** @param {string} choice what the button decides */
    constructor(choice) {
        super('');
        this.dataset = { relinkChoice: choice };
    }

    closest(selector) {
        return selector === '[data-relink-choice]' ? this : null;
    }
}

/**
 * Loads the starmap page with three candidates in its link picker, the last one with a storage
 * place, and its storage-place choice wired.
 *
 * @param {string[]} reads collects the URLs the page reads
 * @returns {Promise<object>} the loaded page with its choice dialog and that dialog's text
 */
async function pickerPage(reads = []) {
    const dialog = new FakeElement('starmap-relink-modal');
    const question = new FakeElement('starmap-relink-text');
    const page = load(
        'catalogue/starmap.js',
        { [dialog.id]: dialog, [question.id]: question },
        (url) => {
            reads.push(url);
            return Promise.resolve({
                content: [
                    { id: 'o-1', guid: 'g-1', name: 'Area18', className: 'Stanton3_Area18' },
                    { id: 'o-2', guid: 'g-2', name: 'Area18', className: 'Stanton3_Area18_New' },
                    {
                        id: 'o-3',
                        guid: 'g-3',
                        name: 'Lorville',
                        className: 'Stanton1_Lorville',
                        storagePlaceId: 'o-3',
                        storagePlaceName: 'Lorville Lager',
                    },
                ],
            });
        },
        STARMAP_STUBS,
    );
    page.ui.labels = LINK_QUESTIONS;
    page.fn('bindLinkChoice')();
    page.fn('loadCandidates')();
    await settled();
    return { ...page, dialog, question };
}

/**
 * Answers the open storage-place choice.
 *
 * @param {object} page the page
 * @param {string | null} choice the button to click, or null to dismiss the dialog
 */
function answerChoice(page, choice) {
    if (choice) page.dialog.listeners.click({ target: new ChoiceButton(choice) });
    page.dialog.listeners.close();
}

/** A city row on no storage place. */
const FREE_CITY = {
    ...PLACED_CITY,
    storagePlaceId: null,
    storagePlaceName: null,
    storagePlaceObject: null,
};

await test('another object for a row with a storage place asks what the place does and names it and both objects', async () => {
    const page = await pickerPage();
    const [picker] = page.ui.pickers;

    const dismissed = picker.cfg.link(PLACED_CITY, 'o-2', null);
    assert.deepEqual(page.ui.opened, ['starmap-relink-modal']);
    assert.equal(
        page.question.textContent,
        'Area 18 on Area18 (Stanton3_Area18) as Area18 Lager, to Area18 (Stanton3_Area18_New)',
    );
    answerChoice(page, null);
    assert.equal(await dismissed, false);
    assert.equal(page.ui.linkChanges.length, 0, 'a dismissed choice sends nothing');

    const moved = picker.cfg.link(PLACED_CITY, 'o-2', null);
    answerChoice(page, 'MOVE');
    await moved;
    assert.deepEqual(page.ui.closed, ['starmap-relink-modal']);
    const [change] = page.ui.linkChanges;
    assert.equal(change.payload.action, 'SET');
    assert.equal(change.payload.starmapObjectId, 'o-2');
    assert.equal(change.payload.expectedStarmapObjectId, 'o-1');
    assert.equal(change.payload.starmapObjectGuid, 'g-2');
    assert.equal(change.payload.expectedStoragePlaceId, 'o-1');
    assert.equal(change.payload.expectedStoragePlaceGuid, 'g-1');
    assert.equal(change.payload.storagePlaceChange, 'MOVE');
    assert.equal(change.labels.saved, 'toastRelinked');
    assert.equal(change.labels.conflict, 'relinkConflict');
});

await test('a row can leave its storage place where it is', async () => {
    const page = await pickerPage();

    const left = page.ui.pickers[0].cfg.link(PLACED_CITY, 'o-2', null);
    answerChoice(page, 'LEAVE');
    await left;

    const [change] = page.ui.linkChanges;
    assert.equal(change.payload.starmapObjectId, 'o-2');
    assert.equal(change.payload.expectedStoragePlaceId, 'o-1');
    assert.equal(change.payload.expectedStoragePlaceGuid, 'g-1');
    assert.equal(change.payload.storagePlaceChange, 'LEAVE');
    assert.equal('joinsStoragePlace' in change.payload, false);
    assert.equal(change.labels.saved, 'toastLeft');
    assert.equal(change.labels.conflict, 'linkConflict');
});

await test('a link to an object with a storage place asks first and names the place', async () => {
    const page = await pickerPage();
    const [picker] = page.ui.pickers;

    page.ui.confirmAnswer = false;
    assert.equal(await picker.cfg.link(FREE_CITY, 'o-3', null), false);
    assert.equal(page.ui.linkChanges.length, 0, 'a declined confirmation sends nothing');
    assert.equal(
        page.ui.confirms[0].message,
        'Lorville Lager on Lorville (Stanton1_Lorville) takes Area 18.',
    );

    page.ui.confirmAnswer = true;
    await picker.cfg.link(FREE_CITY, 'o-3', null);
    const [change] = page.ui.linkChanges;
    assert.equal(change.payload.joinsStoragePlace, true);
    assert.equal('storagePlaceChange' in change.payload, false);
    assert.equal(change.labels.saved, 'toastLinked');
    assert.equal(change.labels.conflict, 'linkConflict');
});

await test('a row with a storage place only leaves it for an object that carries another one', async () => {
    const page = await pickerPage();

    await page.ui.pickers[0].cfg.link(PLACED_CITY, 'o-3', null);

    assert.deepEqual(page.ui.opened, [], 'two storage places on one object are no choice');
    assert.equal(
        page.ui.confirms[0].message,
        'Area18 Lager stays on Area18 (Stanton3_Area18).' +
            ' Lorville Lager on Lorville (Stanton1_Lorville) takes Area 18.',
    );
    const [change] = page.ui.linkChanges;
    assert.equal(change.payload.storagePlaceChange, 'LEAVE');
    assert.equal(change.payload.joinsStoragePlace, true);
    assert.equal(change.labels.saved, 'toastLeft');
});

await test('a link that changes a storage place reloads every list in place', async () => {
    const reads = [];
    const page = await pickerPage(reads);
    for (const [row, objectId, choice] of [
        [PLACED_CITY, 'o-2', 'MOVE'],
        [PLACED_CITY, 'o-2', 'LEAVE'],
        [FREE_CITY, 'o-3', null],
    ]) {
        page.ui.linkChanges.length = 0;
        const linked = page.ui.pickers[0].cfg.link(row, objectId, null);
        if (choice) answerChoice(page, choice);
        await linked;
        reads.length = 0;

        page.ui.linkChanges[0].show(row);

        for (const list of [
            '/objects?',
            '/places/CITY?',
            '/storage-proposals?',
            '/waiting-places?',
        ]) {
            assert.ok(
                reads.some((url) => url.includes(list)),
                `${list} reloads`,
            );
        }
    }
});

await test('a link that touches no storage place is sent without asking', async () => {
    const page = await pickerPage();
    const [picker] = page.ui.pickers;

    await picker.cfg.link(PLACED_CITY, 'o-1', null);
    await picker.cfg.link(FREE_CITY, 'o-2', null);
    await picker.cfg.link({ ...FREE_CITY, kind: 'OUTPOST' }, 'o-3', null);

    assert.equal(page.ui.confirms.length, 0);
    assert.equal(page.ui.opened.length, 0);
    assert.equal(page.ui.linkChanges.length, 3);
    assert.deepEqual(
        page.ui.linkChanges.map((change) => change.payload.starmapObjectGuid),
        ['g-1', 'g-2', 'g-3'],
        'a link names the game object the admin saw',
    );
    page.ui.linkChanges.forEach((change) => {
        assert.equal('expectedStoragePlaceId' in change.payload, false);
        assert.equal('joinsStoragePlace' in change.payload, false);
        assert.equal(change.labels.conflict, 'linkConflict');
        assert.equal('saved' in change.labels, false, 'a plain link keeps the toast of its action');
    });
});

/**
 * Loads the starmap page with the proposal list wired to a section seam whose writes the test
 * answers, and records every read of the transport.
 *
 * @param {{ ok: boolean }} writeResult what each write of the seam answers
 */
function proposalPage(writeResult = { ok: true }) {
    const reads = [];
    const writes = [];
    const created = [];
    const elements = {
        'starmap-proposals': new FakeElement('starmap-proposals'),
        'starmap-proposals-empty': new FakeElement('starmap-proposals-empty'),
    };
    const page = load(
        'catalogue/starmap.js',
        elements,
        (url) => {
            reads.push(url);
            return new Promise(() => {});
        },
        STARMAP_STUBS,
    );
    page.fn('bindProposals')({
        sections: {
            write(opts) {
                writes.push(opts);
                return Promise.resolve(writeResult);
            },
        },
        createPlace(p) {
            created.push(p);
        },
    });
    return { page, reads, writes, created, elements };
}

/** Lets the confirm, the write and their continuations settle. */
function settled() {
    return new Promise((resolve) => setTimeout(resolve, 0));
}

const PROPOSAL = {
    id: 'o-7',
    guid: 'g-7',
    className: 'rest_stop',
    name: 'Rest Stop',
    nameDe: 'Rastplatz',
    type: 'Outpost',
    starSystem: 'stanton',
    hiddenInStarmap: false,
    storage: { slots: 1, visibleToPlayer: true, lawful: true, impoundLocation: false },
    sharedBy: [
        { id: 'o-8', className: 'apron', name: 'Apron', nameDe: 'Vorfeld' },
        { id: 'o-9', className: 'bay', name: null, nameDe: null },
    ],
};

await test('a proposal row names its object, its registration, the objects sharing it and both actions', async () => {
    const { page } = proposalPage();
    const row = rendered(page.fn('proposalRow')(PROPOSAL));
    assert.match(row, /data-proposal-id="o-7"/);
    assert.match(row, /cell-title">Rest Stop</);
    assert.match(
        row,
        /<td data-testid="starmap-proposal-storage"><span>type: Outpost · system: stanton<\/span><span class="cell-sub"><span class="chip chip--info">/,
    );
    assert.match(row, /chip--info">storageRegistered</);
    assert.match(row, /cell-sub">proposalSharedBy: Apron, bay</);
    assert.match(row, /data-proposal-create>storageCreate</);
    assert.match(row, /btn-quiet-danger btn-xs" data-proposal-dismiss>proposalDismiss</);

    assert.doesNotMatch(row, /proposalHiddenInStarmap/, 'a visible object carries no hidden chip');

    const alone = rendered(page.fn('proposalRow')({ ...PROPOSAL, sharedBy: [] }));
    assert.doesNotMatch(alone, /proposalSharedBy/, 'a proposal nobody shares names no sharer');
});

await test('a proposal on an object the game hides in the starmap says so', async () => {
    const { page } = proposalPage();
    const row = rendered(page.fn('proposalRow')({ ...PROPOSAL, hiddenInStarmap: true }));
    assert.match(
        row,
        /chip chip--muted" data-testid="starmap-proposal-hidden">proposalHiddenInStarmap</,
    );
});

await test('a proposal of a UEX place names it and says that the game registers no player storage', async () => {
    const { page } = proposalPage();
    const row = rendered(
        page.fn('proposalRow')({
            ...PROPOSAL,
            storage: null,
            sharedBy: [],
            uexPlaces: [
                { kind: 'CITY', id: 'c-1', name: 'Area 18' },
                { kind: 'SPACE_STATION', id: 's-1', name: 'Area 18 Port' },
            ],
        }),
    );
    assert.match(row, /data-testid="starmap-proposal-uex">proposalUex: Area 18, Area 18 Port</);
    assert.match(row, /chip--muted" data-testid="starmap-proposal-no-storage">proposalNoStorage</);
    assert.doesNotMatch(row, /storageRegistered/);

    const plain = rendered(page.fn('proposalRow')(PROPOSAL));
    assert.doesNotMatch(plain, /proposalUex|proposalNoStorage/);
});

await test('the proposal list renders its page and shows the empty state only without proposals', async () => {
    const answers = [
        { content: [PROPOSAL], page: 0, totalPages: 1 },
        { content: [], page: 0, totalPages: 0 },
    ];
    const elements = {
        'starmap-proposals': new FakeElement('starmap-proposals'),
        'starmap-proposals-empty': new FakeElement('starmap-proposals-empty'),
    };
    const reads = [];
    const page = load(
        'catalogue/starmap.js',
        elements,
        (url) => {
            reads.push(url);
            return Promise.resolve(answers.shift());
        },
        STARMAP_STUBS,
    );

    page.fn('loadProposals')(0);
    await settled();
    assert.deepEqual(reads, ['/admin/starmap/storage-proposals?page=0']);
    assert.equal(elements['starmap-proposals-empty'].hidden, true);
    assert.equal(elements['starmap-proposals'].markup.length, 1);
    assert.equal(elements['starmap-proposals'].attributes['aria-busy'], 'false');

    page.fn('reloadProposals')();
    await settled();
    assert.equal(elements['starmap-proposals-empty'].hidden, false);
    assert.deepEqual(elements['starmap-proposals'].markup, []);
});

await test('the waiting list names each UEX place without an object and its empty state', async () => {
    const answers = [
        {
            content: [{ kind: 'CITY', id: 'c-1', name: 'Area 18', starSystem: 'Stanton' }],
            page: 0,
            totalPages: 1,
        },
        { content: [], page: 0, totalPages: 0 },
    ];
    const elements = {
        'starmap-waiting': new FakeElement('starmap-waiting'),
        'starmap-waiting-empty': new FakeElement('starmap-waiting-empty'),
    };
    const reads = [];
    const page = load(
        'catalogue/starmap.js',
        elements,
        (url) => {
            reads.push(url);
            return Promise.resolve(answers.shift());
        },
        STARMAP_STUBS,
    );

    page.fn('loadWaiting')(0);
    await settled();
    assert.deepEqual(reads, ['/admin/starmap/waiting-places?page=0']);
    assert.equal(elements['starmap-waiting-empty'].hidden, true);
    const row = rendered(elements['starmap-waiting'].markup[0]);
    assert.match(row, /cell-title">Area 18</);
    assert.match(
        row,
        /<td data-label="type">waitingKind.CITY<\/td><td data-label="system">Stanton<\/td>/,
    );

    page.fn('reloadWaiting')();
    await settled();
    assert.equal(elements['starmap-waiting-empty'].hidden, false);
});

await test('an own link change and a peer change reload the proposals and the waiting places', async () => {
    const reads = [];
    const page = load(
        'catalogue/starmap.js',
        {},
        (url) => {
            reads.push(url);
            return new Promise(() => {});
        },
        STARMAP_STUBS,
    );
    const unconfirmed = [
        '/admin/starmap/storage-proposals?page=0',
        '/admin/starmap/waiting-places?page=0',
    ];

    page.fn('changeLink')({ id: 'c-1', kind: 'CITY' }, 'SET', 'o-1', null);
    page.ui.linkChanges[0].show({ id: 'c-1', kind: 'CITY', starmapObjectId: 'o-1' });
    assert.deepEqual(reads, unconfirmed);

    reads.length = 0;
    page.live.sections[0].receiver.refresh();
    assert.deepEqual(reads.slice(0, 2), unconfirmed);
});

await test('a confirmed dismissal posts once, toasts and reloads the proposals', async () => {
    const { page, reads, writes } = proposalPage({ ok: true });
    const button = new FakeElement('dismiss');

    page.ui.labels.proposalDismissText = 'Dismiss {0} for good.';
    page.fn('dismissProposal')(PROPOSAL, button);
    await settled();

    assert.equal(page.ui.confirms.length, 1);
    assert.equal(
        page.ui.confirms[0].message,
        'Dismiss Rest Stop (rest_stop) for good.',
        'the final warning names the object unmistakably',
    );
    assert.equal(page.ui.confirms[0].confirm, 'proposalDismissConfirm');
    assert.equal(writes.length, 1);
    assert.equal(writes[0].method, 'POST');
    assert.equal(writes[0].url, '/admin/starmap/storage-proposals/o-7/dismissal');
    assert.equal(writes[0].payload.starmapObjectGuid, 'g-7');
    assert.equal(writes[0].submitter, button);
    assert.deepEqual(page.ui.successes, ['toastDismissed']);
    assert.deepEqual(reads, ['/admin/starmap/storage-proposals?page=0']);
});

await test('a cancelled dismissal sends nothing', async () => {
    const { page, writes } = proposalPage();
    page.ui.confirmAnswer = false;

    page.fn('dismissProposal')(PROPOSAL, new FakeElement('dismiss'));
    await settled();

    assert.equal(page.ui.confirms.length, 1);
    assert.deepEqual(writes, []);
});

await test('a proposal settled meanwhile reloads the list with the conflict toast', async () => {
    const { page, reads, writes } = proposalPage({ ok: false });

    page.fn('dismissProposal')(PROPOSAL, new FakeElement('dismiss'));
    await settled();
    assert.deepEqual(page.ui.successes, [], 'a refused dismissal is not reported as done');
    assert.deepEqual(reads, []);

    assert.equal(writes[0].onConflict(), true, 'the conflict replaces the generic confirm');
    assert.deepEqual(page.ui.errors, ['conflict']);
    assert.deepEqual(reads, ['/admin/starmap/storage-proposals?page=0']);
});

for (const [list, subject] of [
    ['the proposal list', PROPOSAL],
    [
        'the object list',
        { id: 'o-7', guid: 'g-7', className: 'rest_stop', name: 'Rest Stop', nameDe: 'Rastplatz' },
    ],
]) {
    await test(`a place created from ${list} reloads the proposals, so its proposal leaves`, async () => {
        const name = new FakeInput('starmap-storage-name');
        const elements = {
            'starmap-storage-form': new FakeForm('starmap-storage-form', [name]),
            'starmap-storage-object': new FakeElement('starmap-storage-object'),
            'starmap-storage-name': name,
        };
        const reads = [];
        const page = load(
            'catalogue/starmap.js',
            elements,
            (url) => {
                reads.push(url);
                return new Promise(() => {});
            },
            STARMAP_STUBS,
        );

        page.fn('openStorageDialog')(subject);
        assert.equal(name.value, '', 'the admin types the curated name');
        assert.equal(elements['starmap-storage-object'].textContent, 'Rest Stop');
        assert.deepEqual(page.ui.opened, ['starmap-storage-modal']);

        name.value = ' Lager Rastplatz ';
        page.net.writeResult = { ok: true, body: { id: 'loc-1' } };
        page.fn('onStorageSubmit')({ preventDefault() {} });
        await settled();

        assert.equal(page.net.writes.length, 1);
        assert.equal(page.net.writes[0].url, '/admin/starmap/objects/o-7/storage-place');
        assert.equal(page.net.writes[0].payload.starmapObjectGuid, 'g-7');
        assert.equal(page.net.writes[0].payload.name, 'Lager Rastplatz');
        assert.deepEqual(page.ui.successes, ['toastStorage']);
        assert.deepEqual(page.ui.closed, ['starmap-storage-modal']);
        assert.deepEqual(reads, ['/admin/starmap/storage-proposals?page=0']);
    });
}

/** Loads the page with the storage-place dialog open on the proposal of a shared game name. */
function storageDialogPage() {
    const elements = Object.fromEntries(
        ['starmap-storage-object', 'starmap-storage-object-key', 'starmap-storage-name-error'].map(
            (id) => [id, new FakeElement(id)],
        ),
    );
    const name = new FakeInput('starmap-storage-name');
    elements['starmap-storage-name'] = name;
    elements['starmap-storage-form'] = new FakeForm('starmap-storage-form', [name]);
    const page = load('catalogue/starmap.js', elements, undefined, STARMAP_STUBS);
    page.fn('openStorageDialog')({
        ...PROPOSAL,
        className: 'Nyx_TSG_QVExtractionStation_022',
        name: 'QV Extraction Station',
        starSystem: 'nyx',
    });
    return { page, elements, name, error: elements['starmap-storage-name-error'] };
}

await test('the storage-place dialog tells objects of one name apart by class name and system', async () => {
    const { elements } = storageDialogPage();
    assert.equal(elements['starmap-storage-object'].textContent, 'QV Extraction Station');
    assert.equal(
        elements['starmap-storage-object-key'].textContent,
        'Nyx_TSG_QVExtractionStation_022 · nyx',
    );
});

await test('a link candidate separates only the facts it has', () => {
    const candidateRow = load('catalogue/starmap.js', {}, undefined, STARMAP_STUBS).fn(
        'candidateRow',
    );
    const facts = (/** @type {Record<string, string | null>} */ o) =>
        /data-value--mono">([^<]*)</.exec(
            rendered(candidateRow({ id: 'o-1', name: 'A', ...o })),
        )?.[1];

    assert.equal(
        facts({ className: 'Stanton3', type: 'Planet', starSystem: 'stanton' }),
        'Stanton3 · Planet · stanton',
    );
    assert.equal(
        facts({ className: 'Stanton3', type: 'Planet', starSystem: null }),
        'Stanton3 · Planet',
    );
    assert.equal(
        facts({ className: 'Stanton3', type: null, starSystem: 'stanton' }),
        'Stanton3 · stanton',
    );
    assert.equal(facts({ className: null, type: null, starSystem: null }), '');
});

await test('a taken name is told at the name field and keeps the dialog with its input', async () => {
    const { page, name, error } = storageDialogPage();
    name.value = 'QV Extraction Station';
    page.fn('onStorageSubmit')({ preventDefault() {} });

    assert.equal(page.net.writes[0].onConflict({ code: 'DUPLICATE_ENTITY' }), true);
    assert.equal(error.textContent, 'nameTaken');
    assert.equal(name.attributes['aria-invalid'], 'true');
    assert.equal(name.classes.has('input-error'), true);
    assert.equal(name.focused, true);
    assert.equal(name.value, 'QV Extraction Station');
    assert.deepEqual(page.ui.errors, []);
    assert.deepEqual(page.ui.closed, []);

    page.fn('initStarmap')();
    name.listeners.input();
    assert.equal(error.textContent, '', 'typing another name clears the message');
    assert.equal(name.attributes['aria-invalid'], undefined);
    assert.equal(name.classes.has('input-error'), false);
});

await test('a taken name is told in a toast once its dialog is closed', async () => {
    const { page, error } = storageDialogPage();
    page.fn('onStorageSubmit')({ preventDefault() {} });
    page.fn('krtModal').close('starmap-storage-modal');

    assert.equal(page.net.writes[0].onConflict({ code: 'DUPLICATE_ENTITY' }), true);
    assert.deepEqual(page.ui.errors, ['nameTaken']);
    assert.equal(error.textContent, '');
});

await test('a late answer leaves the dialog opened again on the same object alone', async () => {
    const { page, name, error } = storageDialogPage();
    const again = { id: 'o-same', guid: 'g-same', name: 'Same' };
    page.fn('openStorageDialog')(again);
    page.net.writeResult = { ok: true, body: { id: 'loc-1' } };
    page.fn('onStorageSubmit')({ preventDefault() {} });
    page.fn('krtModal').close('starmap-storage-modal');
    page.fn('openStorageDialog')(again);
    name.value = 'Krt Second Name';
    page.net.writes[0].onConflict({ code: 'DUPLICATE_ENTITY' });
    page.net.writes[0].onConflict({ code: 'BUSINESS_CONFLICT' });
    await settled();

    assert.deepEqual(page.ui.errors, ['nameTaken', 'conflict']);
    assert.equal(error.textContent, '');
    assert.equal(name.value, 'Krt Second Name');
    assert.deepEqual(page.ui.closed, ['starmap-storage-modal'], 'only the admin closed it');
});

await test('an answer for one object leaves the dialog opened for another one alone', async () => {
    const { page, name, error } = storageDialogPage();
    page.net.writeResult = { ok: true, body: { id: 'loc-1' } };
    page.fn('onStorageSubmit')({ preventDefault() {} });
    page.fn('openStorageDialog')({ id: 'o-other', guid: 'g-other', name: 'Other' });
    name.value = 'Krt Other Depot';
    await settled();

    assert.deepEqual(page.ui.successes, ['toastStorage']);
    page.net.writes[0].onConflict({ code: 'DUPLICATE_ENTITY' });
    page.net.writes[0].onConflict({ code: 'BUSINESS_CONFLICT' });
    assert.deepEqual(page.ui.errors, ['nameTaken', 'conflict']);
    assert.equal(error.textContent, '');
    assert.deepEqual(page.ui.closed, [], 'the other dialog stays open');

    page.fn('onStorageSubmit')({ preventDefault() {} });
    assert.equal(page.net.writes[1].payload.name, 'Krt Other Depot');
    assert.equal(page.net.writes[1].payload.starmapObjectGuid, 'g-other');
});

await test('an object that changed meanwhile closes the dialog with the conflict toast', async () => {
    const { page, error } = storageDialogPage();
    page.fn('onStorageSubmit')({ preventDefault() {} });

    assert.equal(page.net.writes[0].onConflict({ code: 'BUSINESS_CONFLICT' }), true);
    assert.equal(error.textContent, '');
    assert.deepEqual(page.ui.errors, ['conflict']);
    assert.deepEqual(page.ui.closed, ['starmap-storage-modal']);
});

await test('an object row says what each fact means and keeps the setting beside the actions', async () => {
    const page = load('catalogue/starmap.js', {}, undefined, STARMAP_STUBS);
    const object = {
        id: 'o-1',
        name: 'Area04',
        className: 'Area04',
        type: 'Outpost',
        starSystem: 'stanton',
        hasPosition: true,
        hideInStarmap: null,
        visible: true,
    };
    const row = rendered(page.fn('objectRow')(object));
    assert.match(
        row,
        /<td data-testid="starmap-object-data"><span>type: Outpost · system: stanton<\/span>/,
    );
    assert.match(row, /<td class="cell-status starmap-phone-label" data-label="visibility">/);
    assert.match(row, /<span class="cell-sub">position: yes<\/span>/);
    assert.match(row, /<span class="cell-sub">hiddenInGame: unknown<\/span>/);
    assert.match(
        row,
        /<td class="cell-actions"><button [^>]*data-storage-create>storageCreate<\/button> <span class="starmap-override starmap-phone-label" data-label="overrideLabel"><select data-setting="visibility"/,
    );

    const systemless = rendered(page.fn('objectRow')({ ...object, starSystem: null }));
    assert.match(
        systemless,
        /<span>type: Outpost<\/span>/,
        'a missing system leaves nothing behind',
    );
    assert.doesNotMatch(row, /retired|storagePlace/);

    const placed = rendered(
        page.fn('objectRow')({
            ...object,
            storagePlaceId: 'o-1',
            storagePlaceName: 'Depot Area04',
            retired: true,
        }),
    );
    assert.match(
        placed,
        /<span class="cell-sub">storagePlace: Depot Area04<\/span><span class="cell-sub"><span class="chip chip--warning">retired<\/span><\/span><\/td>/,
        'the storage place and a retired object show with the name',
    );
    assert.doesNotMatch(placed, /data-storage-create/);
});

/**
 * A read the test settles by hand.
 *
 * @returns {{ promise: Promise<unknown>, resolve: (v: unknown) => void, reject: (e: unknown) => void }}
 */
function pending() {
    let resolve;
    let reject;
    const promise = new Promise((res, rej) => {
        resolve = res;
        reject = rej;
    });
    return { promise, resolve, reject };
}

/**
 * Loads the shared link-admin module with a transport whose reads the test settles in any order.
 */
function linkAdmin() {
    const reads = [];
    const page = load('catalogue/catalogue-link-admin.js', {}, (url, opts) => {
        const read = pending();
        reads.push({ url, key: opts.key, ...read });
        return read.promise;
    });
    return { readJson: page.fn('readJson'), forgetRead: page.fn('forgetRead'), reads, ui: page.ui };
}

await test('a slower earlier read of a render target never overwrites the newer one', async () => {
    const admin = linkAdmin();
    const older = admin.readJson('/a?page=0', 'load failed', 'list');
    const newer = admin.readJson('/a?page=1', 'load failed', 'list');
    assert.deepEqual(
        admin.reads.map((r) => r.key),
        ['list', 'list'],
        'both reads carry the supersede key',
    );
    admin.reads[1].resolve({ page: 1 });
    admin.reads[0].resolve({ page: 0 });
    assert.deepEqual(await newer, { page: 1 });
    assert.equal(await older, null, 'the superseded answer is dropped');
    assert.deepEqual(admin.ui.errors, []);
});

await test('a superseded read that fails shows no toast; a current one does', async () => {
    const admin = linkAdmin();
    const older = admin.readJson('/a', 'load failed', 'list');
    const newer = admin.readJson('/b', 'load failed', 'list');
    admin.reads[0].reject(new Error('AbortError'));
    admin.reads[1].reject(new Error('boom'));
    assert.equal(await older, null);
    assert.equal(await newer, null);
    assert.deepEqual(admin.ui.errors, ['load failed']);
});

await test('reads of different render targets do not supersede each other', async () => {
    const admin = linkAdmin();
    const objects = admin.readJson('/objects', 'load failed', 'objects');
    const places = admin.readJson('/places', 'load failed', 'places');
    admin.reads[1].resolve(['p']);
    admin.reads[0].resolve(['o']);
    assert.deepEqual(await objects, ['o']);
    assert.deepEqual(await places, ['p']);
});

await test('a target emptied without a read drops the answer still pending', async () => {
    const admin = linkAdmin();
    const pendingRead = admin.readJson('/terminals?query=a', 'load failed', 'terminals');
    admin.forgetRead('terminals');
    admin.reads[0].resolve(['late']);
    assert.equal(await pendingRead, null);
});

await test('a result region stays busy until the current read of its target settles', async () => {
    const admin = linkAdmin();
    const list = new FakeElement('list');
    const older = admin.readJson('/a?page=0', 'load failed', 'list', list);
    const newer = admin.readJson('/a?page=1', 'load failed', 'list', list);
    assert.equal(list.getAttribute('aria-busy'), 'true');
    admin.reads[0].resolve({ page: 0 });
    await older;
    assert.equal(
        list.getAttribute('aria-busy'),
        'true',
        'a superseded answer does not end the loading state',
    );
    admin.reads[1].reject(new Error('boom'));
    await newer;
    assert.equal(list.getAttribute('aria-busy'), 'false', 'a failed current read ends it');
});

await test('an answered read and an emptied target end the loading state of their regions', async () => {
    const admin = linkAdmin();
    const runs = new FakeElement('runs');
    const members = new FakeElement('members');
    const answered = admin.readJson('/runs', 'load failed', 'runs', runs);
    admin.readJson('/members', 'load failed', 'members', members);
    admin.forgetRead('members');
    assert.equal(members.getAttribute('aria-busy'), 'false', 'emptying the target ends it');
    admin.reads[0].resolve(['run']);
    assert.deepEqual(await answered, ['run']);
    assert.equal(runs.getAttribute('aria-busy'), 'false');
});

for (const [entry, loadList, rowsId] of [
    ['catalogue/shops.js', 'loadShops', 'shops-rows'],
    ['catalogue/factions.js', 'loadFactions', 'factions-rows'],
    ['catalogue/admin-items.js', 'loadItems', 'admin-items-rows'],
]) {
    await test(`${entry} keeps its list busy while it reads a page of it`, () => {
        const rows = new FakeElement(rowsId);
        const regions = [];
        const page = load(entry, { [rowsId]: rows }, undefined, {
            '/js/catalogue/catalogue-link-admin.js': LINK_ADMIN_AS_IMPORTED.replace(
                /const jsonReader = .*/,
                'const jsonReader = () => (...args) => __ui.read(...args);',
            ),
        });
        page.ui.read = (_url, _target, busy) => {
            regions.push(busy);
            return new Promise(() => {});
        };
        page.fn(loadList)(0);
        assert.deepEqual(regions, [rows]);
    });
}

/**
 * Loads the P4K report module with a transport whose reads the test settles by URL.
 *
 * @param {Record<string, FakeElement>} [elements] the mounted review elements
 * @param {string} [linkAdmin] the stand-in of the shared link-admin helpers
 */
function p4kReport(elements = {}, linkAdmin = LINK_ADMIN_AS_IMPORTED) {
    const reads = [];
    const page = load(
        'catalogue/p4k-report.js',
        elements,
        (url) => {
            const read = pending();
            reads.push({ url, ...read });
            return read.promise;
        },
        {
            '/js/catalogue/catalogue-link-admin.js': linkAdmin,
            '/js/catalogue/p4k-due.js':
                'function refreshDueBanner() { __ui.banners = (__ui.banners || 0) + 1; }',
        },
    );
    const answer = async (path, body) => {
        const read = reads.find((r) => r.url.startsWith(`/admin/p4k-import${path}`) && !r.done);
        assert.ok(read, `a read of ${path}`);
        read.done = true;
        read.resolve(body);
        await new Promise((resolve) => setTimeout(resolve, 0));
    };
    const paths = () => reads.map(({ url }) => url.replace('/admin/p4k-import', ''));
    return { fn: page.fn, paths, answer, ui: page.ui, live: page.live };
}

await test('after an APPLY the assignment options reload before the review queue renders', async () => {
    const cases = new FakeElement('krt-p4k-cases');
    const report = p4kReport({ [cases.id]: cases });
    report.fn('refreshAfterApply')();
    const { paths } = report;
    const queueRequested = () => paths().some((path) => path.startsWith('/review-workspace?'));
    assert.ok(paths().includes('/resource-groups'), 'the resource groups reload');
    assert.ok(paths().includes('/materials'), 'the materials reload');
    assert.ok(!queueRequested(), 'the review queue waits for the options');
    await report.answer('/resource-groups', [{ id: 'g-new', name: 'New group' }]);
    assert.ok(!queueRequested(), 'the review queue still waits for materials');
    await report.answer('/materials', [{ id: 'm-new', name: 'New ore' }]);
    await report.answer('/review-workspace?', {
        content: [
            { count: 1, representative: { id: 'c-group', reason: 'NO_RESOURCE_GROUP' } },
            { count: 1, representative: { id: 'c-material', reason: 'RESOURCE_JOIN_NONE' } },
        ],
        page: 0,
        totalPages: 1,
    });
    assert.match(JSON.stringify(cases.markup[0]), /"g-new","New group"/);
    assert.match(JSON.stringify(cases.markup[1]), /"m-new","New ore"/);
});

await test('a peer admin resolution or APPLY refreshes the workspace in place', async () => {
    const report = p4kReport();
    const room = report.live.sections.find((s) => s.topicClass === 'CATALOGUE_ADMIN');
    assert.ok(room, 'the page joins the admin catalogue room');
    assert.equal(room.topic, 'catalogue-admin');
    assert.deepEqual(Object.keys(room.sections).sort(), ['review', 'runs']);
    const { paths } = report;

    room.receiver.refresh(['review']);
    assert.deepEqual(
        paths().map((path) => path.split('?')[0]),
        ['/review-workspace'],
        'a resolution reloads only the review queue',
    );
    await report.answer('/review-workspace?', { content: [], page: 0, totalPages: 0 });

    const readsBeforeApply = paths().length;
    room.receiver.refresh(['runs', 'review']);
    assert.ok(
        paths().some((p) => p.startsWith('/runs')),
        'an APPLY reloads the runs',
    );
    assert.ok(paths().includes('/resource-groups'), 'and the options its cases offer');
    assert.ok(paths().includes('/materials'), 'and the material options');
    assert.equal(report.ui.banners, 1, 'and the import-due banner');
    await report.answer('/resource-groups', []);
    await report.answer('/materials', []);
    assert.ok(
        paths()
            .slice(readsBeforeApply)
            .some((path) => path.startsWith('/review-workspace?')),
        'an APPLY also reloads the review queue',
    );
});

await test('a detail refresh keeps the same preview and clears a stale one', async () => {
    const panel = new FakeElement('krt-p4k-review-detail');
    const content = new FakeElement('krt-p4k-review-detail-content');
    panel.focus = () => {};
    content.replaceChildren = () => {
        content.markup = null;
    };
    const reads = [];
    const page = load(
        'catalogue/p4k-review-detail.js',
        { [panel.id]: panel, [content.id]: content },
        (url) => {
            assert.equal(url, '/review-workspace/c-1');
            const read = pending();
            reads.push(read);
            return read.promise;
        },
        { '/js/catalogue/catalogue-link-admin.js': LINK_ADMIN_AS_IMPORTED },
    );
    const answer = async (detail, status = 200) => {
        assert.equal(reads.length, 1);
        reads.shift().resolve({ status, ok: status === 200, json: async () => detail });
        await new Promise((resolve) => setTimeout(resolve, 0));
    };
    const pane = page.fn('createReviewDetail')({
        pageUrl: (path) => path,
        t: (key) => key,
        sections: { write: page.fn('krtFetch').write },
    });
    const Button = page.fn('HTMLButtonElement');
    const click = (attribute) => {
        const target = new Button(attribute);
        target.dataset.reviewPreview = '0';
        target.closest = (selector) => (selector === 'button' ? target : null);
        target.hasAttribute = (name) => name === attribute;
        panel.listeners.click({ target });
    };
    const confirm = new Button('confirm');
    const focusCalls = [];
    confirm.scrollIntoView = () => focusCalls.push('scroll');
    confirm.focus = () => focusCalls.push('focus');
    content.querySelector = () => confirm;

    const detail = {
        review: { id: 'c-1', version: 1 },
        options: {
            candidates: [
                {
                    action: 'JOIN_STORAGE_PLACE',
                    targetId: 'target-1',
                    targetVersion: 2,
                    storagePlaceName: 'Everus Lager',
                },
            ],
            storagePlace: { name: 'Area18 Lager', objectPath: 'Stanton / Area18' },
        },
    };
    pane.open('c-1');
    await answer(detail);
    assert.match(
        JSON.stringify(content.markup),
        /Area18 Lager · Stanton \/ Area18/,
        'the case names the storage place and the object it stands for',
    );
    assert.match(
        JSON.stringify(content.markup),
        /reviewStoragePlace.*Everus Lager/,
        'a candidate names the storage place that would take the location',
    );
    assert.doesNotMatch(
        JSON.stringify(content.markup),
        /p4k-review-evidence/,
        'a candidate without a signal shows no empty list',
    );
    click('data-review-preview');
    const preview = content.markup;
    assert.match(JSON.stringify(preview), /data-review-confirm/);

    pane.refresh();
    assert.equal(content.markup, preview, 'the preview remains usable during the read');
    await answer(structuredClone(detail));
    assert.equal(content.markup, preview, 'the same response preserves the preview DOM');
    assert.deepEqual(focusCalls, ['scroll', 'focus'], 'refresh leaves focus in place');
    click('data-review-confirm');
    assert.equal(page.net.writes.length, 1);
    assert.equal(page.net.writes[0].payload.version, 1);
    assert.equal(page.net.writes[0].payload.targetVersion, 2);

    pane.refresh();
    await answer({ ...detail, review: { ...detail.review, version: 2 } });
    assert.doesNotMatch(JSON.stringify(content.markup), /data-review-confirm/);
    click('data-review-confirm');
    assert.equal(page.net.writes.length, 1, 'the stale preview cannot send a write');

    pane.refresh();
    await answer(null, 404);
    assert.equal(panel.hidden, true);
    assert.equal(content.markup, null);
});

for (const [action, toast] of [
    ['MOVE_STORAGE_PLACE', 'relinkConflict'],
    ['LINK_UEX_PLACE', 'conflict'],
]) {
    await test(`a refused ${action} tells the reason of that action`, async () => {
        const panel = new FakeElement('krt-p4k-review-detail');
        const content = new FakeElement('krt-p4k-review-detail-content');
        panel.focus = () => {};
        content.querySelector = () => null;
        const page = load(
            'catalogue/p4k-review-detail.js',
            { [panel.id]: panel, [content.id]: content },
            () =>
                Promise.resolve({
                    status: 200,
                    ok: true,
                    json: async () => ({
                        review: { id: 'c-1', version: 1 },
                        options: { candidates: [{ action, targetId: 'o-1', targetVersion: 2 }] },
                    }),
                }),
            { '/js/catalogue/catalogue-link-admin.js': LINK_ADMIN_AS_IMPORTED },
        );
        let reloads = 0;
        const pane = page.fn('createReviewDetail')({
            pageUrl: (path) => path,
            t: (key) => key,
            sections: { write: page.fn('krtFetch').write },
            onConflict: () => {
                reloads += 1;
            },
        });
        const Button = page.fn('HTMLButtonElement');
        const click = (attribute) => {
            const target = new Button(attribute);
            target.dataset.reviewPreview = '0';
            target.closest = () => target;
            target.hasAttribute = (name) => name === attribute;
            panel.listeners.click({ target });
        };
        pane.open('c-1');
        await settled();
        click('data-review-preview');
        click('data-review-confirm');

        assert.equal(page.net.writes[0].onConflict({}), true);
        assert.deepEqual(page.ui.errors, [toast]);
        assert.equal(reloads, 1);
    });
}

await test('a failed read of the review list has a text of its own', async () => {
    const report = p4kReport(
        {},
        LINK_ADMIN_AS_IMPORTED.replace(
            /const jsonReader = .*/,
            'const jsonReader = (label) => (url) => krtFetch.getJson(url).catch(() => { __ui.errors.push(label()); return null; });',
        ),
    );
    report.fn('reviewWorkspace').refresh();
    await report.answer('/review-workspace?', Promise.reject(new Error('boom')));
    report.fn('loadRuns')(0);
    await report.answer('/runs?', Promise.reject(new Error('boom')));

    assert.deepEqual(report.ui.errors, ['reviewLoadError', 'error']);
});

await test('refreshing a review queue that shrank reloads its last page', async () => {
    const pager = new FakeElement('krt-p4k-cases-pager');
    const cases = new FakeElement('krt-p4k-cases');
    const report = p4kReport({ [pager.id]: pager, [cases.id]: cases });
    const workspace = report.fn('reviewWorkspace');
    workspace.init();
    await report.answer('/resource-groups', []);
    await report.answer('/materials', []);
    await report.answer('/review-workspace?page=0', { content: [], page: 0, totalPages: 2 });

    const next = new (report.fn('HTMLButtonElement'))('next');
    next.dataset.page = '1';
    next.closest = (selector) => (selector === 'button[data-page]' ? next : null);
    pager.listeners.click({ target: next });
    await report.answer('/review-workspace?page=1', {
        content: [{ count: 2, name: 'Last group' }],
        page: 1,
        totalPages: 2,
    });
    workspace.refresh();
    await report.answer('/review-workspace?page=1', { content: [], page: 1, totalPages: 1 });
    await report.answer('/review-workspace?page=0', {
        content: [{ count: 2, name: 'Remaining group' }],
        page: 0,
        totalPages: 1,
    });
    assert.match(JSON.stringify(cases.markup), /Remaining group/);
    assert.equal(pager.hidden, true);
});

await test('the reason of a case is an element beside its readiness, so the stacked list separates them', async () => {
    const rows = new FakeElement('krt-p4k-cases');
    const report = p4kReport({ [rows.id]: rows });
    const cell = /\["<span>","<\/span>"\],"values":\["reason\.NAME_TAKEN"\]/;
    const one = { id: 'c-1', version: 0, kind: 'ITEM', reason: 'NAME_TAKEN', guid: 'g' };
    report.fn('refreshAfterApply')();
    await report.answer('/resource-groups', []);
    await report.answer('/materials', []);
    await report.answer('/review-workspace?', {
        content: [
            { id: 'g-1', count: 1, readiness: 'NEEDS_MAPPING', representative: one },
            { id: 'g-2', count: 2, readiness: 'NEEDS_MAPPING', kind: 'ITEM', reason: 'NAME_TAKEN' },
        ],
    });
    assert.equal(rows.markup.length, 2);
    rows.markup.forEach((row) => assert.match(JSON.stringify(row), cell));
});

await test('a pledge-dataset case offers KEEP but never HIDE', async () => {
    const cases = new FakeElement('krt-p4k-cases');
    const report = p4kReport({ [cases.id]: cases });
    report.fn('refreshAfterApply')();
    await report.answer('/resource-groups', []);
    await report.answer('/materials', []);
    await report.answer('/review-workspace?', {
        content: [
            {
                count: 1,
                representative: { id: 'c-pledge', kind: 'SHIP_PLEDGE', reason: 'PLEDGE_AMBIGUOUS' },
            },
            { count: 1, representative: { id: 'c-ship', kind: 'SHIP', reason: 'AMBIGUOUS' } },
        ],
        page: 0,
        totalPages: 1,
    });
    const pledge = JSON.stringify(cases.markup[0]);
    assert.match(pledge, /data-resolution=\\"KEEP\\"/);
    assert.doesNotMatch(pledge, /data-resolution=\\"HIDE\\"/, 'the backend refuses HIDE');
    assert.match(JSON.stringify(cases.markup[1]), /data-resolution=\\"HIDE\\"/);
});

await test("a correction's case offers KEEP and LIFT but never HIDE", async () => {
    const cases = new FakeElement('krt-p4k-cases');
    const report = p4kReport({ [cases.id]: cases });
    report.fn('refreshAfterApply')();
    await report.answer('/resource-groups', []);
    await report.answer('/materials', []);
    await report.answer('/review-workspace?', {
        content: [
            {
                count: 1,
                representative: {
                    id: 'c-fixed',
                    kind: 'MANUFACTURER',
                    reason: 'CORRECTION_SOURCE_FIXED',
                },
            },
            {
                count: 1,
                representative: {
                    id: 'c-missing',
                    kind: 'SHOP',
                    reason: 'CORRECTION_TARGET_MISSING',
                },
            },
        ],
        page: 0,
        totalPages: 1,
    });
    for (const markup of cases.markup.slice(0, 2).map((row) => JSON.stringify(row))) {
        assert.match(markup, /data-resolution=\\"KEEP\\"/);
        assert.match(markup, /data-resolution=\\"LIFT\\"/);
        assert.doesNotMatch(markup, /data-resolution=\\"HIDE\\"/, 'the backend refuses HIDE');
    }
});

/** The link-admin stand-ins with a dictionary that reads the page's labels. */
const LINK_ADMIN_WITH_LABELS = LINK_ADMIN_AS_IMPORTED.replace(
    'const dictionaryLabels = () => (key) => __ui.labels[key] ?? key;',
    'const dictionaryLabels = (read) => (key) => (read() || {})[key] ?? key;',
);

await test('a run and its report stamp the pledge dataset it read and a report row names its match key', async () => {
    const runs = new FakeElement('krt-p4k-runs');
    const rows = new FakeElement('krt-p4k-report-rows');
    const stamp = new FakeElement('krt-p4k-report-pledges');
    stamp.hidden = true;
    const report = p4kReport(
        { [runs.id]: runs, [rows.id]: rows, [stamp.id]: stamp },
        LINK_ADMIN_WITH_LABELS,
    );
    Object.assign(report.fn('window.krtP4kImportI18n'), {
        'kind.SHIP_PLEDGE': 'Pledge-Datensatz',
        pledgesSourceRevision: 'Quelle {0}',
        pledgesCapturedOn: 'erfasst {0}',
        pledgesReviewedOn: 'geprüft {0}',
        pledgesRevision: 'Revision {0}',
        'matchKey.RSI_ID': 'per RSI-ID',
    });

    report.fn('loadRuns')(0);
    await report.answer('/runs?page=0', {
        runs: {
            content: [
                {
                    id: 'r-1',
                    pledges: {
                        source: 'p4kx',
                        sourceRevision: '0123456789abcdef',
                        capturedOn: '2026-10-28',
                        reviewedOn: '2026-10-30',
                        revision: 3,
                    },
                },
                { id: 'r-0', pledges: null },
            ],
            page: 0,
            totalPages: 1,
        },
        adminNames: {},
    });
    const text =
        'Pledge-Datensatz: Quelle 0123456 · erfasst 28.10.2026 · geprüft 30.10.2026 · Revision 3';
    const stamped = JSON.stringify(runs.markup[0]);
    assert.match(stamped, /data-testid=\\"p4k-run-pledges\\"/);
    assert.match(stamped, /"p4kx 0123456789abcdef"/, 'the title carries the full revision');
    assert.ok(stamped.includes(JSON.stringify(text)), 'the row names the shortened stamp');
    assert.doesNotMatch(JSON.stringify(runs.markup[1]), /p4k-run-pledges/);

    report.fn('openReport')('runs', 'r-0', '4.3.0');
    assert.equal(stamp.hidden, true, 'a run without a dataset shows no stamp');
    report.fn('openReport')('jobs', 'r-1', 'catalogue.json.zst');
    assert.equal(stamp.hidden, true, 'a preview shows no stamp');
    report.fn('openReport')('runs', 'r-1', '4.4.0');
    assert.equal(stamp.hidden, false);
    assert.equal(stamp.textContent, text, 'the report heading repeats the stamp');
    await report.answer('/runs/r-1/changes?', {
        content: [
            { kind: 'SHIP_PLEDGE', changeType: 'CHANGED', matchKey: 'RSI_ID' },
            { kind: 'SHIP', changeType: 'CHANGED', matchKey: null },
        ],
        page: 0,
        totalPages: 1,
    });
    const matched = JSON.stringify(rows.markup[0]);
    assert.match(matched, /data-testid=\\"p4k-change-match-key\\"/);
    assert.match(matched, /"per RSI-ID"/);
    assert.doesNotMatch(JSON.stringify(rows.markup[1]), /p4k-change-match-key/);
});

await test('a blueprint conflict names the item and the other blueprint', () => {
    const report = p4kReport({}, LINK_ADMIN_WITH_LABELS);
    Object.assign(report.fn('window.krtP4kImportI18n'), {
        blueprintConflict: 'Item: {0} · Andere Baupläne: {1}',
    });
    assert.equal(
        report.fn('valueChange')({
            changeType: 'BLUEPRINT_CONFLICT',
            oldValue: 'Main Powerplant',
            newValue: 'BP_OTHER',
        }),
        'Item: Main Powerplant · Andere Baupläne: BP_OTHER',
    );
});

/**
 * Loads the shops page with the shared link-admin stand-ins and a transport the test settles.
 */
function shopsPage() {
    const reads = [];
    const page = load(
        'catalogue/shops.js',
        {},
        (url) => {
            const read = pending();
            reads.push({ url, ...read });
            return read.promise;
        },
        {
            '/js/catalogue/catalogue-link-admin.js': `${STUBS['/js/kernel/krt-fetch.js']}\n${LINK_ADMIN_AS_IMPORTED}`,
        },
    );
    return { fn: page.fn, reads, ui: page.ui };
}

await test('a link conflict closes the picker, so no further pick is sent against the stale link', () => {
    const shops = shopsPage();
    const picker = shops.ui.pickers[0];
    assert.ok(picker, 'the page wires its terminal picker');
    const shop = { id: 's-1', terminalId: 't-1', manual: false };
    picker.open(shop);
    shops.fn('changeLink')(shop, 'SET', 't-2', null);
    shops.ui.linkChanges[0].reload();
    assert.equal(picker.dismissed, 1, 'the picker is dismissed');
    assert.ok(
        shops.reads.some((r) => r.url.startsWith('/admin/shops/entries')),
        'and the list reloads',
    );
});

await test('a shop list that shrank below the asked page reloads its last page', async () => {
    const shops = shopsPage();
    shops.fn('loadShops')(3);
    shops.reads[0].resolve({ content: [], page: 3, totalPages: 3 });
    await new Promise((resolve) => setTimeout(resolve, 0));
    assert.ok(shops.reads[1].url.includes('page=2'), 'the last page is read');
});

/**
 * Loads the factions page with the shared link-admin stand-ins and a transport the test settles.
 */
function factionsPage() {
    const reads = [];
    const page = load(
        'catalogue/factions.js',
        {},
        (url) => {
            const read = pending();
            reads.push({ url, ...read });
            return read.promise;
        },
        {
            '/js/catalogue/catalogue-link-admin.js': `${STUBS['/js/kernel/krt-fetch.js']}\n${LINK_ADMIN_AS_IMPORTED}`,
        },
    );
    return { fn: page.fn, reads, ui: page.ui };
}

await test('a faction link change echoes the UEX faction link the row shows', () => {
    const factions = factionsPage();
    const faction = { id: 'f-1', uexFactionId: 'u-1', manual: true };
    factions.fn('changeLink')(faction, 'RELEASE', null, null);
    const change = factions.ui.linkChanges[0];
    assert.equal(change.url, '/admin/factions/f-1/uex-link');
    assert.deepEqual(
        { ...change.payload },
        {
            action: 'RELEASE',
            uexFactionId: null,
            expectedUexFactionId: 'u-1',
            expectedManual: true,
        },
    );
});

await test('a faction link conflict closes the picker and reloads the list', () => {
    const factions = factionsPage();
    const picker = factions.ui.pickers[0];
    assert.ok(picker, 'the page wires its UEX faction picker');
    const faction = { id: 'f-1', uexFactionId: null, manual: false };
    picker.open(faction);
    factions.fn('changeLink')(faction, 'SET', 'u-2', null);
    factions.ui.linkChanges[0].reload();
    assert.equal(picker.dismissed, 1, 'the picker is dismissed');
    assert.ok(
        factions.reads.some((r) => r.url.startsWith('/admin/factions/entries')),
        'and the list reloads',
    );
});

/** A list whose click listener the test calls itself. */
class FakeList extends FakeElement {
    addEventListener(type, listener) {
        this.listener = listener;
    }
}

await test('the shared link picker sends a pick only for the entry it is open for', async () => {
    const candidates = new FakeList('cands');
    const page = load('catalogue/catalogue-link-admin.js', {
        cands: candidates,
        subject: new FakeElement('subject'),
        search: new FakeInput('search'),
    });
    const links = [];
    let answer = false;
    const picker = page.fn('createLinkPicker')({
        modalId: 'modal',
        subjectId: 'subject',
        searchId: 'search',
        candidatesId: 'cands',
        subject: (e) => e.name,
        search: (e) => e.name,
        loadCandidates() {},
        link(entry, candidateId) {
            links.push([entry.id, candidateId]);
            return Promise.resolve(answer);
        },
    });
    const Button = page.fn('HTMLButtonElement');
    const pick = (id) => {
        const btn = new Button('pick');
        btn.dataset.candidateId = id;
        btn.closest = () => btn;
        candidates.listener({ target: btn });
    };
    picker.dismiss();
    assert.deepEqual(page.ui.closed, [], 'a picker that is not open closes nothing');

    picker.open({ id: 'e-1', name: 'Area18' });
    assert.deepEqual(page.ui.opened, ['modal']);
    pick('c-1');
    await Promise.resolve();
    assert.deepEqual(page.ui.closed, [], 'a refused pick keeps the dialog');

    picker.dismiss();
    assert.deepEqual(page.ui.closed, ['modal']);
    pick('c-2');
    assert.deepEqual(links, [['e-1', 'c-1']], 'no pick after the dismiss');

    answer = true;
    picker.open({ id: 'e-2', name: 'Lorville' });
    pick('c-3');
    await new Promise((resolve) => setTimeout(resolve, 0));
    assert.deepEqual(page.ui.closed, ['modal', 'modal'], 'a saved pick closes the dialog');
});

await test('a slower earlier read of the due signal never overwrites the newer banner', async () => {
    const reads = [];
    const banner = new FakeElement('krt-p4k-due');
    banner.hidden = true;
    const page = load(
        'catalogue/p4k-due.js',
        { 'krt-p4k-due': banner, 'krt-p4k-due-detail': new FakeElement('detail') },
        (url, opts) => {
            const read = pending();
            reads.push({ key: opts.key, ...read });
            return read.promise;
        },
    );
    const older = page.fn('refreshDueBanner')();
    const newer = page.fn('refreshDueBanner')();
    assert.deepEqual(
        reads.map((r) => r.key),
        ['p4k-due', 'p4k-due'],
        'both reads carry the supersede key',
    );
    reads[1].resolve({ due: true });
    await newer;
    reads[0].resolve({ due: false });
    await older;
    assert.equal(banner.hidden, false, 'the banner shows the newer signal');
});

/**
 * Loads the P4K import module with the report module replaced by a recorder.
 *
 * @param {string} [fetchStub] the transport stand-in
 * @param {Record<string, FakeElement>} [elements] the elements by id
 */
function p4kImport(fetchStub, elements = {}) {
    const extra = {
        '/js/catalogue/p4k-report.js': [
            'function openReport() {}',
            'function refreshAfterApply() { __ui.applied = (__ui.applied || 0) + 1; }',
        ].join('\n'),
    };
    if (fetchStub) extra['/js/kernel/krt-fetch.js'] = fetchStub;
    return load('catalogue/p4k-import.js', elements, undefined, extra);
}

/**
 * Lets the page read a job list.
 *
 * @param {ReturnType<typeof p4kImport>} page the page
 * @param {object[]} jobs the jobs the server lists
 */
async function readList(page, jobs) {
    page.net.read = () => Promise.resolve({ ok: true, json: () => Promise.resolve(jobs) });
    page.fn('jobPoll').refresh();
    await new Promise((resolve) => setTimeout(resolve, 0));
}

await test('a finished PREVIEW leaves the runs and cases alone; a finished APPLY refreshes them', async () => {
    const page = p4kImport();
    await readList(page, [{ id: 'p-1', kind: 'PREVIEW', status: 'RUNNING' }]);
    await readList(page, [{ id: 'p-1', kind: 'PREVIEW', status: 'SUCCEEDED' }]);
    assert.equal(page.ui.applied, undefined, 'a preview changes no run');

    await readList(page, [
        { id: 'a-1', kind: 'APPLY', status: 'RUNNING' },
        { id: 'p-2', kind: 'PREVIEW', status: 'RUNNING' },
    ]);
    await readList(page, [
        { id: 'a-1', kind: 'APPLY', status: 'RUNNING' },
        { id: 'p-2', kind: 'PREVIEW', status: 'SUCCEEDED' },
    ]);
    assert.equal(page.ui.applied, undefined, 'the APPLY still runs');
    await readList(page, [{ id: 'a-1', kind: 'APPLY', status: 'SUCCEEDED' }]);
    assert.equal(page.ui.applied, 1, 'the finished APPLY refreshes once');
});

await test('the pledge dataset counts towards the created rows and the would-be creations', () => {
    const page = p4kImport();
    const result = {
        manufacturers: { created: 5 },
        items: { created: 2 },
        ships: { created: 1 },
        shipPledges: { created: 3 },
    };
    assert.equal(page.fn('createdTotal')(result), 11);
    assert.equal(page.fn('wouldCreate')(result), 6, 'the box also creates the concept ships');
    assert.equal(page.fn('wouldCreate')({ ...result, shipPledges: null }), 3);
});

await test('the counts of an import carry the thousands separators of the page language', () => {
    const elements = Object.fromEntries(
        [
            'krt-p4k-rows',
            'krt-p4k-sweeps',
            'krt-p4k-ingredients',
            'krt-p4k-mass-guard',
            'krt-p4k-mass-guard-standing',
        ].map((id) => [id, new FakeElement(id)]),
    );
    const page = p4kImport(undefined, elements);
    const i18n = page.fn('window.krtP4kImportI18n');
    i18n.colCreated = 'created';
    i18n['massGuard.before'] = '{0} rows before';
    i18n['sweep.heldBase'] = '{0} stored';
    const sweep = {
        kind: 'ITEM',
        outcome: 'SKIPPED_MASS_GUARD',
        known: 24606,
        toStamp: 1234,
        stored: 30500,
    };
    const result = {
        items: { created: 8457, matched: 16149 },
        ships: { created: 117 },
        ingredientsResolved: 5021,
        sweeps: [sweep],
        standingHolds: [{ kind: 'SHIP', known: 1049 }],
    };

    assert.equal(page.fn('summaryText')({ status: 'SUCCEEDED', result }), '8.574 created');
    page.fn('wouldCreateEl = { textContent: "" }');
    page.fn('showApply')({ id: 'p-1', result });
    assert.equal(page.fn('wouldCreateEl.textContent'), '8.574');
    assert.match(JSON.stringify(elements['krt-p4k-mass-guard'].markup), /1\.234.*24\.606.*30\.500/);
    assert.match(
        JSON.stringify(elements['krt-p4k-mass-guard-standing'].markup),
        /1\.049 rows before/,
    );
    page.fn('renderSweeps')(result.sweeps);
    assert.match(
        JSON.stringify(elements['krt-p4k-sweeps'].markup),
        /24\.606.*30\.500 stored.*1\.234/,
    );
    page.fn('renderResult')(result);
    assert.match(JSON.stringify(elements['krt-p4k-rows'].markup), /16\.149.*8\.457/);
    assert.equal(elements['krt-p4k-ingredients'].textContent, '5.021');
});

await test('a sweep measured against the rows before a held import says so beside the number', () => {
    const rows = new FakeElement('krt-p4k-sweeps');
    const list = new FakeElement('krt-p4k-mass-guard');
    const page = p4kImport(undefined, { [rows.id]: rows, [list.id]: list });
    page.fn('window.krtP4kImportI18n')['sweep.heldBase'] = 'before the held import; {0} stored';
    const held = { kind: 'ITEM', outcome: 'SKIPPED_MASS_GUARD', known: 50, toStamp: 3 };
    const sweeps = [held, { ...held, stored: 80 }];

    page.fn('renderSweeps')(sweeps);
    page.fn('renderMassGuard')({ sweeps });

    [rows, list].forEach(({ markup }) => {
        assert.doesNotMatch(JSON.stringify(markup[0]), /before the held import/);
        assert.match(JSON.stringify(markup[1]), /before the held import; 80 stored/);
    });
});

await test('a hold that merely stands shows the box and is listed by its name', () => {
    const elements = Object.fromEntries(
        [
            'krt-p4k-mass-guard-wrap',
            'krt-p4k-mass-guard',
            'krt-p4k-mass-guard-hint',
            'krt-p4k-mass-guard-standing',
            'krt-p4k-mass-guard-standing-hint',
        ].map((id) => [id, new FakeElement(id)]),
    );
    const page = p4kImport(undefined, elements);
    const i18n = page.fn('window.krtP4kImportI18n');
    i18n['kind.ITEM'] = 'Items';
    i18n['table.itemTags'] = 'Tags';
    i18n['massGuard.before'] = '{0} rows before';
    const hidden = () => Object.values(elements).map((element) => element.hidden);
    const show = (sweeps, standingHolds) =>
        page.fn('renderMassGuard')({ sweeps, standingHolds, massGuardPercent: 5 });

    show([{ kind: 'ITEM', outcome: 'SWEPT', known: 80, toStamp: 1 }], []);
    assert.equal(elements['krt-p4k-mass-guard-wrap'].hidden, true);

    show([], [{ kind: 'ITEM', dataset: 'itemTags', known: 50 }]);
    assert.deepEqual(hidden(), [false, true, true, false, false]);
    assert.match(
        JSON.stringify(elements['krt-p4k-mass-guard-standing'].markup),
        /Items: Tags.*50 rows before/,
    );

    show([{ kind: 'ITEM', outcome: 'SKIPPED_MASS_GUARD', known: 50, toStamp: 3 }], undefined);
    assert.deepEqual(hidden(), [false, false, false, true, true]);
});

await test('the dialog of an outdated preview says so and offers no box', () => {
    const elements = Object.fromEntries(
        ['krt-p4k-mass-guard-wrap', 'krt-p4k-mass-guard-outdated'].map((id) => [
            id,
            new FakeElement(id),
        ]),
    );
    const page = p4kImport(undefined, elements);
    const result = { sweeps: [{ kind: 'ITEM', outcome: 'SKIPPED_MASS_GUARD', known: 50 }] };
    const hidden = () => Object.values(elements).map((element) => element.hidden);

    page.fn('showApply')({ id: 'p-1', result, outdated: true });
    assert.deepEqual(hidden(), [true, false]);

    page.fn('showApply')({ id: 'p-1', result, outdated: false });
    assert.deepEqual(hidden(), [false, true]);
});

await test('the result panel lists the holds that stand and says why the box had no effect', () => {
    const elements = Object.fromEntries(
        ['krt-p4k-result-holds', 'krt-p4k-result-holds-hint', 'krt-p4k-mass-guard-ignored'].map(
            (id) => [id, new FakeElement(id)],
        ),
    );
    const page = p4kImport(undefined, elements);
    const i18n = page.fn('window.krtP4kImportI18n');
    i18n['kind.ITEM'] = 'Items';
    i18n['massGuard.before'] = '{0} rows before';
    i18n['massGuardIgnored.PREVIEW_OUTDATED'] = 'an import was applied';
    const hidden = () => Object.values(elements).map((element) => element.hidden);

    page.fn('renderResult')({
        standingHolds: [{ kind: 'ITEM', known: 50 }],
        massGuardIgnored: 'PREVIEW_OUTDATED',
    });
    assert.deepEqual(hidden(), [false, false, false]);
    assert.match(JSON.stringify(elements['krt-p4k-result-holds'].markup), /Items.*50 rows before/);
    assert.equal(elements['krt-p4k-mass-guard-ignored'].textContent, 'an import was applied');

    page.fn('renderResult')({});
    assert.deepEqual(hidden(), [true, true, true]);
});

await test('a failed job shows the text of its reason, and one that committed says the data are applied', () => {
    const page = p4kImport();
    const i18n = page.fn('window.krtP4kImportI18n');
    i18n['failure.INTERRUPTED'] = 'nothing written';
    i18n['failure.applied'] = 'data applied';
    const failed = { kind: 'APPLY', status: 'FAILED', failureReason: 'INTERRUPTED' };
    const committed = { ...failed, applied: true };

    assert.equal(page.fn('summaryText')(failed), 'nothing written');
    assert.equal(page.fn('statusChip')(failed), 'chip--danger');
    assert.equal(page.fn('summaryText')(committed), 'data applied');
    assert.equal(page.fn('statusChip')(committed), 'chip--warning');
    assert.equal(page.fn('statusLabel')(committed), 'krtP4kImportI18n.statusApplied');
    assert.equal(
        page.fn('summaryText')({ status: 'FAILED', errorMessage: 'stored text' }),
        'stored text',
        'a job without a reason shows its message',
    );
});

await test('a job without a Build has no Build label in the stacked list', () => {
    const rows = new FakeElement('krt-p4k-jobs');
    rows.closest = () => null;
    const page = p4kImport(undefined, { [rows.id]: rows });
    page.fn('jobsBody = document.getElementById("krt-p4k-jobs")');
    page.fn('window.krtP4kImportI18n').colBuild = 'Build';
    page.fn('renderJobs')([{ id: 'j-1', kind: 'APPLY', status: 'RUNNING' }]);
    assert.doesNotMatch(JSON.stringify(rows.markup), /Build/);
    page.fn('renderJobs')([
        { id: 'j-2', kind: 'APPLY', status: 'SUCCEEDED', result: { build: { version: '4.10' } } },
    ]);
    assert.match(JSON.stringify(rows.markup), /"values":\["Build",/);
});

await test('the job list is busy until its first read is answered, and not while it polls', async () => {
    const answers = [
        (read) => read.resolve({ ok: true, json: () => Promise.resolve([]) }),
        (read) => read.resolve({ ok: false }),
        (read) => read.reject(new TypeError('offline')),
    ];
    for (const answer of answers) {
        const rows = new FakeElement('krt-p4k-jobs');
        rows.closest = () => null;
        const page = p4kImport(undefined, { [rows.id]: rows });
        const first = pending();
        page.net.read = () => first.promise;
        page.fn('init')();
        assert.equal(rows.getAttribute('aria-busy'), 'true');

        answer(first);
        await settled();
        assert.equal(rows.getAttribute('aria-busy'), 'false');

        page.net.read = () => new Promise(() => {});
        page.fn('jobPoll').refresh();
        assert.equal(rows.getAttribute('aria-busy'), 'false', 'a later read does not mark it');
    }
});

/** The lost answers of a request that creates a job: a gateway error, and none at all. */
const LOST_ANSWERS = [502, 504, null];

/**
 * Opens the page with the APPLY dialog of the preview `p-1` and a request the test answers.
 *
 * @param {object[]} [before] the jobs the page lists when the dialog is confirmed
 */
async function applyPage(before = []) {
    const note = new FakeElement('krt-p4k-apply-note');
    note.hidden = true;
    const page = p4kImport(
        [
            'const krtFetch = {',
            '  write(opts) { __net.writes.push(opts);',
            '    return new Promise((resolve) => { __net.settle = resolve; }); },',
            '  get(url, opts) { __ui.reads = (__ui.reads || 0) + 1; return __net.read(url, opts); },',
            '};',
        ].join('\n'),
        { [note.id]: note },
    );
    page.note = note;
    await readList(page, before);
    page.ui.reads = 0;
    page.fn('applyTargetId = "p-1"');
    page.fn('confirmApply')();
    return page;
}

/**
 * Lets the APPLY request fail.
 *
 * @param {ReturnType<typeof p4kImport>} page the page
 * @param {number | null} status the HTTP status, null for no answer at all
 */
async function fail(page, status) {
    const [request] = page.net.writes;
    if (status === null) request.onNetworkError(new Error('gone'));
    else request.onError(status, null);
    page.net.settle({ ok: false });
    await new Promise((resolve) => setTimeout(resolve, 0));
}

/** The state of the page's poll. */
const pollState = (page) => page.fn('jobPoll').state();

await test('an APPLY without an answer closes the dialog, says so and waits for its job', async () => {
    const older = { id: 'a-0', kind: 'APPLY', status: 'SUCCEEDED', previewJobId: 'p-1' };
    for (const status of LOST_ANSWERS) {
        const page = await applyPage([older]);
        await fail(page, status);
        assert.equal(page.note.hidden, false);
        assert.equal(page.ui.closed.length, 1);
        assert.equal(page.ui.reads, 1, 'the list is read at once');
        assert.equal(pollState(page), 'awaiting');
        assert.equal(page.ui.applied, undefined, 'an earlier APPLY refreshes nothing');

        await readList(page, [{ ...older, id: 'a-1' }, older]);
        assert.equal(page.ui.applied, 1);
        assert.equal(pollState(page), 'idle');
        assert.equal(page.note.hidden, true);
    }
});

await test('Cancel during the request leaves the wait for its job alone', async () => {
    const page = await applyPage();
    page.fn('cancelApply')();
    page.fn('applyTargetId = "p-2"');
    await fail(page, 504);
    assert.equal(page.ui.closed.length, 1, 'the dialog opened since stays open');
    assert.equal(page.fn('applyTargetId'), 'p-2');
    assert.equal(pollState(page), 'awaiting');

    await readList(page, [{ id: 'a-1', kind: 'APPLY', status: 'SUCCEEDED', previewJobId: 'p-1' }]);
    assert.equal(pollState(page), 'idle');
});

await test('a job the poll lists before the answer is lost is the one the page waits for', async () => {
    const own = { id: 'a-1', kind: 'APPLY', status: 'SUCCEEDED', previewJobId: 'p-1' };
    const page = await applyPage();
    await readList(page, [own]);
    await fail(page, 504);
    assert.equal(pollState(page), 'idle');
});

await test('a started APPLY is followed also when the next read of the list fails', async () => {
    const page = await applyPage();
    page.net.read = () => Promise.resolve({ ok: false });
    page.net.settle({ ok: true, body: { id: 'a-1', kind: 'APPLY', status: 'PENDING' } });
    await new Promise((resolve) => setTimeout(resolve, 0));
    assert.equal(page.ui.reads, 1);
    assert.equal(page.ui.closed.length, 1);
    assert.equal(pollState(page), 'active');
});

await test('a page a gate leaves reads the list no more', async () => {
    const page = await applyPage();
    page.net.read = (_url, opts) => {
        opts.onGate();
        return Promise.resolve(null);
    };
    await fail(page, 502);
    page.fn('jobPoll').refresh();
    assert.equal(page.ui.reads, 1);
    assert.equal(pollState(page), 'idle');
});

await test('an answer refused as redirected is a failed read, and the page goes on', async () => {
    const page = await applyPage();
    page.net.read = () => Promise.resolve(null);
    await fail(page, 502);
    assert.equal(pollState(page), 'awaiting');
    page.fn('jobPoll').refresh();
    assert.equal(page.ui.reads, 2);
    assert.equal(page.fn('gated'), false);
});

await test('opening the dialog reads the list again', async () => {
    const page = p4kImport();
    const preview = { id: 'p-1', kind: 'PREVIEW', status: 'SUCCEEDED' };
    await readList(page, [preview]);
    const urls = [];
    page.net.read = (url) => {
        urls.push(url);
        return new Promise(() => {});
    };
    page.fn('openApply')('p-1');
    assert.deepEqual(urls, ['/admin/p4k-import/jobs', '/admin/p4k-import/jobs/p-1']);
});

await test('the page says why it reads the list no more, until the next job', () => {
    const note = new FakeElement('krt-p4k-poll-note');
    const page = p4kImport(undefined, { [note.id]: note });
    page.fn('showPollEnd')('UNCONFIRMED');
    assert.equal(note.hidden, false);
    assert.equal(note.textContent, 'krtP4kImportI18n.poll.UNCONFIRMED');
    page.fn('followNewJob')();
    assert.equal(note.hidden, true);
});

await test('the note goes once the poll runs again, and stays beside a list without a job', async () => {
    const note = new FakeElement('krt-p4k-poll-note');
    const page = p4kImport(undefined, { [note.id]: note });
    const job = { id: 'a-1', kind: 'APPLY', previewJobId: 'p-1' };
    page.fn('showPollEnd')('UNREADABLE');
    await readList(page, [{ ...job, status: 'SUCCEEDED' }]);
    assert.equal(note.hidden, false);
    await readList(page, [{ ...job, status: 'RUNNING' }]);
    assert.equal(note.hidden, true);
});

await test('an APPLY refused beside a running one says so and reads the list; another error keeps the dialog', async () => {
    const refused = await applyPage();
    await fail(refused, 409);
    assert.deepEqual(refused.ui.errors, ['krtP4kImportI18n.applyActive']);
    assert.equal(refused.ui.closed.length, 1);
    assert.equal(refused.ui.reads, 1);

    const failed = await applyPage();
    await fail(failed, 400);
    assert.deepEqual(failed.ui.errors, ['krtP4kImportI18n.error']);
    assert.equal(failed.ui.closed.length, 0);
    assert.equal(failed.ui.reads, 1);
    assert.equal(pollState(failed), 'idle');
});

/** A file input, whose files go when its value is emptied. */
class FakeFileInput extends FakeInput {
    get value() {
        return this.files.length > 0 ? this.files[0].name : '';
    }

    set value(value) {
        assert.equal(value, '', 'a page can only empty a file input');
        this.files = [];
    }
}

/** The upload's elements, without a chosen file. */
function uploadElements() {
    const input = new FakeFileInput('krt-p4k-file');
    const button = new FakeElement('krt-p4k-upload-btn');
    button.disabled = true;
    const note = new FakeElement('krt-p4k-upload-note');
    note.hidden = true;
    return {
        input,
        button,
        note,
        pick: new FakeElement('krt-p4k-pick'),
        name: new FakeElement('krt-p4k-filename'),
    };
}

/**
 * Opens the page, chooses a file and uploads it; the request behaves like `krtFetch.submitForm`,
 * which turns its submitter on again when it ends.
 *
 * @param {object[]} [before] the jobs the page lists when the file is uploaded
 */
async function uploadPage(before = []) {
    const elements = uploadElements();
    const page = p4kImport(
        [
            'const krtFetch = {',
            '  submitForm(opts) { __net.writes.push(opts); opts.submitter.disabled = true;',
            '    return new Promise((resolve) => { __net.settle = (result) => {',
            '      opts.submitter.disabled = false; resolve(result); }; }); },',
            '  get(url, opts) { __ui.reads = (__ui.reads || 0) + 1; return __net.read(url, opts); },',
            '};',
        ].join('\n'),
        Object.fromEntries(Object.values(elements).map((element) => [element.id, element])),
    );
    page.fn('init')();
    await readList(page, before);
    page.net.read = () => new Promise(() => {});
    chooseFile(elements);
    page.fn('upload')();
    page.ui.reads = 0;
    return { page, ...elements };
}

/**
 * Chooses a file as the browser does.
 *
 * @param {{ input: FakeFileInput }} elements the upload's elements
 */
function chooseFile({ input }) {
    input.files = [{ name: 'catalogue.json.zst' }];
    input.listeners.change();
}

await test('an upload without an answer keeps its file and its button off until its job is listed', async () => {
    const older = { id: 'p-0', kind: 'PREVIEW', status: 'SUCCEEDED' };
    for (const status of LOST_ANSWERS) {
        const { page, input, button, note } = await uploadPage([older]);
        await fail(page, status);
        assert.equal(note.hidden, false);
        assert.equal(page.ui.reads, 1, 'the list is read at once');
        assert.equal(input.value, 'catalogue.json.zst', 'the admin sees what was sent');
        assert.equal(button.disabled, true);

        page.net.read = () => Promise.resolve({ ok: false });
        page.fn('jobPoll').refresh();
        await new Promise((resolve) => setTimeout(resolve, 0));
        await readList(page, [older]);
        assert.equal(button.disabled, true, 'a list without the job does not turn it on');
        assert.equal(note.hidden, false);

        await readList(page, [{ ...older, id: 'p-1' }, older]);
        assert.equal(pollState(page), 'idle');
        assert.equal(note.hidden, true);
        assert.equal(input.value, '', 'the file arrived');
    }
});

await test('a file chosen while the page looks for the lost upload stays chosen', async () => {
    const { page, input, button } = await uploadPage();
    await fail(page, 504);
    chooseFile({ input });
    assert.equal(button.disabled, true);
    await readList(page, [{ id: 'p-1', kind: 'PREVIEW', status: 'SUCCEEDED' }]);
    assert.equal(input.value, 'catalogue.json.zst');
    assert.equal(button.disabled, false);
});

await test('choosing a file or reading the list during an upload does not allow a second one', async () => {
    const { page, input, button, pick } = await uploadPage();
    assert.equal(pick.disabled, true, 'the picker is off');
    chooseFile({ input });
    assert.equal(button.disabled, true);
    await readList(page, []);
    assert.equal(button.disabled, true);
});

await test('a refused upload keeps its file and can be sent again', async () => {
    const { page, input, button, pick } = await uploadPage();
    await fail(page, 500);
    assert.equal(pick.disabled, false);
    assert.deepEqual(page.ui.errors, ['krtP4kImportI18n.error']);
    assert.equal(input.value, 'catalogue.json.zst');
    assert.equal(button.disabled, false);
    assert.equal(page.ui.reads, 0);
});

await test('a confirmed upload clears the file and follows its job', async () => {
    const { page, input, button } = await uploadPage();
    page.net.settle({ ok: true, body: { id: 'p-1', kind: 'PREVIEW', status: 'PENDING' } });
    await new Promise((resolve) => setTimeout(resolve, 0));
    assert.deepEqual(page.ui.successes, ['krtP4kImportI18n.toastUploaded']);
    assert.equal(input.value, '');
    assert.equal(button.disabled, true);
    assert.equal(pollState(page), 'active');
});

await test('choosing a file reads the list, so that the upload knows the earlier previews', async () => {
    const elements = uploadElements();
    const page = p4kImport(undefined, { [elements.input.id]: elements.input });
    page.fn('init')();
    const urls = [];
    page.net.read = (url) => {
        urls.push(url);
        return new Promise(() => {});
    };
    chooseFile(elements);
    assert.deepEqual(urls, ['/admin/p4k-import/jobs']);
});

await test('an upload above the multipart limit names the size limit', async () => {
    const page = p4kImport(
        [
            'const krtFetch = {',
            '  submitForm(opts) { opts.onError(413, { code: "UPLOAD_TOO_LARGE" });',
            '    return Promise.resolve({ ok: false }); },',
            '};',
        ].join('\n'),
    );
    page.fn('fileInput = { files: [{ name: "catalogue.json.zst" }], value: "" }');
    page.fn('upload')();
    await new Promise((resolve) => setTimeout(resolve, 0));
    assert.deepEqual(page.ui.errors, ['krtP4kImportI18n.tooLarge']);
});

/**
 * Loads the admin items page with the shared link-admin stand-ins, a transport whose reads the test
 * records and a write that answers `__net.answer`.
 *
 * @param {Record<string, FakeElement>} [elements] the elements by id
 */
function itemsPage(elements = {}) {
    const reads = [];
    const page = load(
        'catalogue/admin-items.js',
        elements,
        (url) => {
            reads.push(url);
            return new Promise(() => {});
        },
        {
            '/js/catalogue/catalogue-link-admin.js': [
                'const krtFetch = {',
                '  getJson(url, opts) { return __net.read(url, opts || {}); },',
                '  write(opts) { __net.writes.push(opts);',
                '    return Promise.resolve(__net.answer || { ok: false }); },',
                '};',
                LINK_ADMIN_AS_IMPORTED,
            ].join('\n'),
        },
    );
    return { fn: page.fn, reads, ui: page.ui, live: page.live, net: page.net };
}

await test('the items page follows the admin room items section and reloads its list', () => {
    const page = itemsPage();
    const room = page.live.sections.find((s) => s.topicClass === 'CATALOGUE_ADMIN');
    assert.ok(room, 'the page joins the admin catalogue room');
    assert.equal(room.topic, 'catalogue-admin');
    assert.deepEqual(Object.keys(room.sections), ['items']);

    room.receiver.refresh(['items']);
    assert.deepEqual(page.reads, ['/admin/items/list?page=0']);
});

await test('a hide names the wanted state, and a running sync shows the busy toast', () => {
    const page = itemsPage();
    page.fn('changeObtainability')({ id: 'i-1', name: 'Railgun' }, false, null);
    const [write] = page.net.writes;
    assert.equal(write.method, 'POST');
    assert.equal(write.url, '/admin/items/i-1/obtainability');
    assert.deepEqual(JSON.parse(JSON.stringify(write.payload)), { obtainable: false });

    assert.equal(write.onConflict(), true, 'the 409 is handled by the page');
    assert.deepEqual(page.ui.errors, ['busy']);
});

await test('an item offered again leaves the hidden-only list, which reloads in place', async () => {
    const toggle = new FakeInput('admin-items-unobtainable');
    toggle.checked = true;
    const page = itemsPage({ 'admin-items-unobtainable': toggle });
    page.net.answer = { ok: true, body: { id: 'i-1', name: 'Railgun', unobtainableSince: null } };

    page.fn('changeObtainability')({ id: 'i-1', name: 'Railgun' }, true, null);
    await new Promise((resolve) => setTimeout(resolve, 0));

    assert.deepEqual(page.ui.successes, ['toastShown']);
    assert.deepEqual(page.reads, ['/admin/items/list?page=0&unobtainableOnly=true']);
});

/** The scmdb state the panel cases read: a set in force while scmdb has no list for the build. */
const SCMDB_STATE = {
    setVersion: '4.4.0-live.12913000',
    setReadAt: '2026-12-01T09:00:00Z',
    blueprintRecords: 12,
    blueprintPools: 3,
    entities: 5,
    contracts: 2,
    buildChangeNumber: 12913470,
    lastAttemptAt: '2026-12-03T09:00:00Z',
    lastOutcome: 'NO_FILE_FOR_BUILD',
    lastSuccessAt: '2026-12-01T09:00:00Z',
    mismatchSince: '2026-12-02T09:00:00Z',
    corrections: [
        {
            id: 'c-1',
            version: 2,
            kind: 'BLUEPRINT',
            recordGuid: 'g-1',
            fieldPath: 'craftTimeSeconds',
            listIndex: null,
            correctedValue: '120',
            reasonEn: 'Craft time is 120 s in game',
        },
    ],
    disables: [
        {
            id: 'd-1',
            version: 3,
            kind: 'BLUEPRINT',
            recordGuid: 'g-2',
            fieldPath: 'quantity',
            expectedValue: '4',
            reason: 'The game data is right',
            disabledAt: '2026-12-02T10:00:00Z',
        },
    ],
};

/** The labels the scmdb panel cases give a text; every other key reads as itself. */
const SCMDB_LABELS = {
    scmdbMismatch: 'no list for build {0} since {1}; {2} stays',
    scmdbToastRead: 'read: {0}',
    'scmdbOutcome.FAILED': 'failed',
};

/** The ids of the scmdb panel's plain elements; the form and its reason field are built apart. */
const SCMDB_ELEMENT_IDS = [
    'krt-p4k-scmdb',
    'krt-p4k-scmdb-read',
    'krt-p4k-scmdb-set',
    'krt-p4k-scmdb-set-read-at',
    'krt-p4k-scmdb-blueprint-records',
    'krt-p4k-scmdb-blueprint-pools',
    'krt-p4k-scmdb-entities',
    'krt-p4k-scmdb-contracts',
    'krt-p4k-scmdb-last-read',
    'krt-p4k-scmdb-mismatch',
    'krt-p4k-scmdb-corrections',
    'krt-p4k-scmdb-corrections-empty',
    'krt-p4k-scmdb-disables',
    'krt-p4k-scmdb-disables-empty',
    'krt-p4k-scmdb-disable-address',
    'krt-p4k-scmdb-disable-confirm',
    'krt-p4k-scmdb-disable-cancel',
];

/**
 * Builds the scmdb panel over a mounted fake panel, with a reader that answers the current state
 * and a room whose writes all settle with one outcome.
 *
 * @param {object} [writeResult] the outcome of every write
 */
function scmdbPanel(writeResult = { ok: true, status: 200, body: null }) {
    const elements = Object.fromEntries(SCMDB_ELEMENT_IDS.map((id) => [id, new FakeElement(id)]));
    const reason = new FakeInput('krt-p4k-scmdb-disable-reason');
    reason.focused = 0;
    reason.focus = () => {
        reason.focused += 1;
    };
    const form = new FakeForm('krt-p4k-scmdb-disable', [reason]);
    form.hidden = true;
    elements[reason.id] = reason;
    elements[form.id] = form;
    const page = load('catalogue/p4k-scmdb.js', elements, undefined, {
        '/js/catalogue/catalogue-link-admin.js': LINK_ADMIN_AS_IMPORTED,
    });
    const reads = [];
    const writes = [];
    const notified = [];
    let state = SCMDB_STATE;
    let changes = 0;
    const panel = page.fn('createScmdbPanel')({
        pageUrl: (path) => `/admin/p4k-corrections${path}`,
        readJson: (url) => {
            reads.push(url);
            return Promise.resolve(state);
        },
        t: (key) => SCMDB_LABELS[key] ?? key,
        sections: {
            write(opts) {
                writes.push(opts);
                return Promise.resolve(writeResult);
            },
            notify(key) {
                notified.push(key);
            },
        },
        onChanged() {
            changes += 1;
        },
    });
    const Button = page.fn('HTMLButtonElement');
    const click = (containerId, data) => {
        const button = new Button('row-action');
        button.dataset = data;
        button.closest = () => button;
        elements[containerId].listeners.click({ target: button });
        return button;
    };
    const submit = () => form.listeners.submit({ preventDefault() {} });
    const markupOf = (id) => elements[id].markup.map(rendered).join('');
    const answer = (next) => {
        state = next;
    };
    return {
        panel,
        elements,
        form,
        reason,
        reads,
        writes,
        notified,
        changes: () => changes,
        ui: page.ui,
        click,
        submit,
        markupOf,
        answer,
    };
}

await test('the scmdb panel shows the set, its counts, the last read and the build mismatch', async () => {
    const scmdb = scmdbPanel();
    scmdb.panel.init();
    await settled();
    const { elements } = scmdb;
    assert.deepEqual(scmdb.reads, ['/admin/p4k-corrections/scmdb']);
    assert.equal(elements['krt-p4k-scmdb-set'].textContent, '4.4.0-live.12913000');
    assert.equal(elements['krt-p4k-scmdb-blueprint-records'].textContent, '12');
    assert.equal(elements['krt-p4k-scmdb-blueprint-pools'].textContent, '3');
    assert.equal(elements['krt-p4k-scmdb-contracts'].textContent, '2');
    const lastRead = rendered(elements['krt-p4k-scmdb-last-read'].markup);
    assert.match(
        lastRead,
        /chip chip--warning" data-testid="p4k-scmdb-outcome">scmdbOutcome\.NO_FILE_FOR_BUILD</,
    );
    assert.match(lastRead, /scmdbLastSuccess/);
    const banner = elements['krt-p4k-scmdb-mismatch'];
    assert.equal(banner.hidden, false);
    assert.equal(
        banner.textContent,
        `no list for build 12913470 since ${new Date(SCMDB_STATE.mismatchSince).toLocaleString('de')}; 4.4.0-live.12913000 stays`,
    );
    assert.match(scmdb.markupOf('krt-p4k-scmdb-corrections'), /craftTimeSeconds/);
    assert.match(
        scmdb.markupOf('krt-p4k-scmdb-corrections'),
        /data-scmdb-disable="c-1">scmdbDisable</,
    );
    assert.equal(elements['krt-p4k-scmdb-corrections-empty'].hidden, true);
    assert.match(scmdb.markupOf('krt-p4k-scmdb-disables'), /The game data is right/);
    assert.match(scmdb.markupOf('krt-p4k-scmdb-disables'), /data-scmdb-enable="d-1">scmdbEnable</);

    scmdb.answer({
        ...SCMDB_STATE,
        lastOutcome: 'READ',
        mismatchSince: null,
        corrections: [],
        disables: [],
    });
    scmdb.panel.refresh();
    await settled();
    assert.equal(banner.hidden, true, 'a list for the build clears the warning');
    assert.equal(elements['krt-p4k-scmdb-corrections-empty'].hidden, false);
    assert.equal(elements['krt-p4k-scmdb-disables-empty'].hidden, false);
});

await test('a disable sends the correction, its version and the trimmed reason, then tells the room', async () => {
    const scmdb = scmdbPanel({ ok: true, status: 201, body: { id: 'd-9' } });
    scmdb.panel.init();
    await settled();
    scmdb.click('krt-p4k-scmdb-corrections', { scmdbDisable: 'c-1' });
    assert.equal(scmdb.form.hidden, false, 'the inline form opens');
    assert.equal(
        scmdb.elements['krt-p4k-scmdb-disable-address'].textContent,
        'g-1 · craftTimeSeconds',
    );
    assert.equal(scmdb.reason.focused, 1);

    scmdb.reason.value = '  The game data is right  ';
    scmdb.submit();
    const [write] = scmdb.writes;
    assert.equal(write.method, 'POST');
    assert.equal(write.url, '/admin/p4k-corrections/scmdb/disables');
    assert.equal(write.sectionKey, 'scmdb');
    assert.equal(write.submitter, scmdb.elements['krt-p4k-scmdb-disable-confirm']);
    assert.deepEqual(JSON.parse(JSON.stringify(write.payload)), {
        correctionId: 'c-1',
        version: 2,
        reason: 'The game data is right',
    });
    await settled();
    assert.deepEqual(scmdb.notified, ['scmdb']);
    assert.equal(scmdb.changes(), 1, 'the page reloads its corrections list');
    assert.deepEqual(scmdb.ui.successes, ['scmdbToastDisabled']);
    assert.equal(scmdb.form.hidden, true, 'the form closes');
    assert.equal(scmdb.reason.value, '');
    assert.equal(scmdb.reads.length, 2, 'the panel re-reads in place');
});

await test('a disable without a reason is refused before any write', async () => {
    const scmdb = scmdbPanel();
    scmdb.panel.init();
    await settled();
    scmdb.click('krt-p4k-scmdb-corrections', { scmdbDisable: 'c-1' });
    scmdb.reason.value = '   ';
    scmdb.submit();
    assert.equal(scmdb.writes.length, 0);
    assert.deepEqual(scmdb.ui.errors, ['scmdbReasonRequired']);
    assert.equal(scmdb.reason.focused, 2, 'the reason field takes the focus again');
});

await test('an enable deletes the disable with the version the panel showed', async () => {
    const scmdb = scmdbPanel({ ok: true, status: 204, body: null });
    scmdb.panel.init();
    await settled();
    const button = scmdb.click('krt-p4k-scmdb-disables', { scmdbEnable: 'd-1' });
    const [write] = scmdb.writes;
    assert.equal(write.method, 'DELETE');
    assert.equal(write.url, '/admin/p4k-corrections/scmdb/disables/d-1?version=3');
    assert.equal(write.submitter, button);
    await settled();
    assert.deepEqual(scmdb.notified, ['scmdb']);
    assert.deepEqual(scmdb.ui.successes, ['scmdbToastEnabled']);
    assert.equal(scmdb.reads.length, 2);
});

await test('a refused scmdb write shows the backend detail and re-reads without telling the room', async () => {
    const scmdb = scmdbPanel({ ok: false, status: 409, body: null });
    scmdb.panel.init();
    await settled();
    scmdb.click('krt-p4k-scmdb-disables', { scmdbEnable: 'd-1' });
    const [write] = scmdb.writes;
    assert.equal(write.errorMessage, 'scmdbError');
    assert.equal(write.onConflict({ detail: 'The scmdb entry changed meanwhile.' }), true);
    assert.equal(write.onConflict(null), true);
    assert.deepEqual(scmdb.ui.errors, ['The scmdb entry changed meanwhile.', 'scmdbConflict']);
    await settled();
    assert.deepEqual(scmdb.notified, []);
    assert.equal(scmdb.reads.length, 2, 'the panel shows the current state again');
});

await test('a read now renders the state it left, and a failed read is an error toast', async () => {
    const scmdb = scmdbPanel({
        ok: true,
        status: 200,
        body: { ...SCMDB_STATE, lastOutcome: 'FAILED', mismatchSince: null },
    });
    scmdb.panel.init();
    await settled();
    const read = scmdb.elements['krt-p4k-scmdb-read'];
    read.listeners.click();
    const [write] = scmdb.writes;
    assert.equal(write.method, 'POST');
    assert.equal(write.url, '/admin/p4k-corrections/scmdb/read');
    assert.equal(write.submitter, read);
    await settled();
    assert.deepEqual(scmdb.ui.errors, ['read: failed']);
    assert.deepEqual(scmdb.ui.successes, []);
    assert.match(rendered(scmdb.elements['krt-p4k-scmdb-last-read'].markup), /chip--danger/);
    assert.equal(scmdb.elements['krt-p4k-scmdb-mismatch'].hidden, true);
    assert.deepEqual(scmdb.notified, ['scmdb']);
    assert.equal(scmdb.reads.length, 1, 'the answer renders without a second read');
});

await test('the corrections page reloads its list and its scmdb panel on a peer change', () => {
    const reads = [];
    const page = load(
        'catalogue/p4k-corrections.js',
        { 'krt-p4k-scmdb': new FakeElement('krt-p4k-scmdb') },
        (url) => {
            reads.push(url);
            return new Promise(() => {});
        },
        {
            '/js/catalogue/catalogue-link-admin.js': `${LINK_ADMIN_AS_IMPORTED}\n${STUBS['/js/kernel/krt-fetch.js']}`,
        },
    );
    const room = page.live.sections.find((s) => s.topicClass === 'CATALOGUE_ADMIN');
    assert.ok(room, 'the page joins the admin catalogue room');
    assert.equal(room.topic, 'catalogue-admin');
    assert.deepEqual(Object.keys(room.sections).sort(), ['corrections', 'scmdb']);
    const paths = () => reads.map((url) => url.replace('/admin/p4k-corrections', ''));

    room.receiver.refresh(['corrections']);
    assert.deepEqual(
        paths(),
        ['/corrections?lifted=false&page=0'],
        'a peer correction write reloads only the list',
    );
    room.receiver.refresh(['scmdb', 'corrections']);
    assert.deepEqual(
        paths().slice(1).sort(),
        ['/corrections?lifted=false&page=0', '/scmdb'],
        'an scmdb write or an APPLY reloads the panel and the list',
    );
});
if (failures > 0) {
    console.error(`${failures} catalogue admin test(s) failed`);
    process.exit(1);
}
