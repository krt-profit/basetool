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
 * The loadout page of one ship (REQ-LOADOUT-027): the switcher opens a loadout in place, and
 * creating, copying, naming, marking and deleting one render the editor anew and tell the member's
 * other open pages.
 */

import { krtEvents } from '/js/kernel/event-delegation.js';
import { krtFetch } from '/js/kernel/krt-fetch.js';
import { krtPageSections } from '/js/kernel/krt-page-sections.js';
import { askLast } from '/js/kernel/last-wish.js';
import { openOwnDialog } from '/js/kernel/own-dialog.js';
import { runOnce } from '/js/kernel/run-once.js';
import { showFrontendErrorToast, showFrontendSuccessToast } from '/js/kernel/toast.js';
import { hasUnsavedChanges } from '/js/kernel/unsaved-changes.js';
import { isSameText } from '/js/loadout/loadout-text.js';
import { initValuesBar } from '/js/loadout/loadout-values-bar.js';
import {
    HTTP_NOT_FOUND,
    STALE_WRITE,
    createLoadoutDraft,
    loadoutOnView,
} from '/js/loadout/ship-loadout-draft.js';
import { keepHands } from '/js/loadout/ship-loadout-hands.js';
import { initMoveDialog } from '/js/loadout/ship-loadout-move.js';
import { initNotes } from '/js/loadout/ship-loadout-notes.js';
import { initPartDialog } from '/js/loadout/ship-loadout-parts.js';
import { initSharing } from '/js/loadout/ship-loadout-share.js';
import { initValueReport } from '/js/loadout/ship-loadout-value-report.js';

/** @typedef {ApiDto<'LoadoutDto'>} Loadout */
/** @typedef {import('/js/kernel/own-dialog.js').OwnDialog} OwnDialog */
/** @typedef {'create' | 'copy' | 'label'} LabelMode */
/** @typedef {{ name: string, erkulUrl?: string | null, labelVersion?: number }} Label */

/**
 * What one opening of the name dialog saves: the mode, the loadout and the counter of its name.
 *
 * @typedef {{ dialog: OwnDialog, mode: LabelMode, loadoutId: string, labelVersion: number }} Naming
 */

const LABEL_MODAL = 'loadout-label-modal';
const DELETE_MODAL = 'loadout-delete-modal';

const editor = document.getElementById('loadout-editor');
const pageUrl = editor?.dataset.pageUrl || location.pathname;
const labelForm = /** @type {HTMLFormElement | null} */ (
    document.getElementById('loadout-label-form')
);
const deleteForm = /** @type {HTMLFormElement | null} */ (
    document.getElementById('loadout-delete-form')
);

/** The queue the marks of the active loadout are written in. */
const ACTIVE_QUEUE = 'loadout-active';

/** The present opening of the name dialog. */
let naming = /** @type {Naming | null} */ (null);

/** The present opening of the delete dialog and its loadout. */
let deleting = /** @type {{ dialog: OwnDialog, loadoutId: string } | null} */ (null);

/** The loadout the member marked active last, empty once the page shows that. */
let marking = '';

/** The counter of the active mark after the last write of this page. */
let markVersion = 0;

/**
 * Reads a text the page carries for its script.
 *
 * @param {string} name the data attribute's name
 * @returns {string} the text, empty without one
 */
function pageText(name) {
    return editor?.dataset[name] || '';
}

const sections = krtPageSections.create({
    topicClass: 'LOADOUTS_OWN',
    sections: { loadouts: { container: '#loadout-editor', fragmentValue: 'editor' } },
    pageUrl: () => location.pathname + location.search,
    topic: editor?.dataset.liveSyncTopic || null,
    dict: () => ({ refreshError: pageText('loadError') }),
    keys: { refreshErrorKey: 'refreshError' },
    receiver: {
        coalesceMs: 1500,
        refresh(keys, run) {
            void draft?.refresh(() => run(keys));
        },
    },
});

/**
 * Puts the focus on the name of the loadout now shown, since the focused element left the page. The
 * target stands above the editor: focus inside it would hold back every change of another page.
 */
function focusShown() {
    const target = document.getElementById('loadout-shown');
    const current = editor?.querySelector('[data-loadout-tab][aria-current] > span');
    if (!target) return;
    target.textContent = current?.textContent || '';
    target.focus({ preventScroll: true });
}

/** @type {ReturnType<typeof initNotes> | null} */
let notes = null;
const hands = editor ? keepHands({ editor, loadoutId: loadoutOnView, focusShown }) : null;
const draft =
    editor && hands
        ? createLoadoutDraft({
              editor,
              pageUrl,
              sections,
              text: pageText,
              hands,
              focusShown,
              noteTexts: () => notes?.texts() || [],
              unsavedNote: () => notes?.unsavedForm() || null,
          })
        : null;
if (editor && hands && draft) {
    initPartDialog({ sections, text: pageText, draft });
    initMoveDialog({ sections, text: pageText, draft });
    initValueReport({ sections, text: pageText, draft });
    notes = initNotes({ editor, sections, text: pageText, hands, draft });
    initValuesBar(hands.onReplaced);
}
initSharing({ sections, text: pageText, pageUrl, showStored: async () => draft?.refresh() });

/**
 * Shows the state another page saved and keeps what is not saved here.
 *
 * @returns {Promise<boolean>} whether the state could be read
 */
async function showStoredState() {
    return !!(await draft?.refresh({ broadcast: false }));
}

/**
 * Loads a loadout and tells the member's other pages. The page's address names it, unless it could
 * not be loaded.
 *
 * @param {string} loadoutId the loadout, empty for the default loadout
 * @returns {Promise<boolean>} whether it is shown
 */
async function load(loadoutId) {
    const query = loadoutId ? `?loadout=${encodeURIComponent(loadoutId)}` : '';
    const before = location.href;
    history.replaceState(history.state, '', pageUrl + query);
    const [shown] = await sections.refresh('loadouts');
    if (!shown) history.replaceState(history.state, '', before);
    return shown;
}

/**
 * Shows the state another page saved after a refused write. When it cannot be read, the failed
 * refresh reports itself.
 *
 * @param {any} body the problem body
 * @returns {Promise<boolean>} true once the refusal is handled
 */
async function showRefusal(body) {
    if (body?.code !== STALE_WRITE) {
        showFrontendErrorToast(body?.detail || pageText('conflict'));
        return true;
    }
    if (await showStoredState()) showFrontendErrorToast(pageText('conflict'));
    return true;
}

/**
 * Shows the name and link another page saved above the typed ones and takes over their counter, so
 * the next save goes through. When they are the typed ones, as after a save whose answer got lost, they
 * count as saved. The dialog closes when the loadout can no longer be named; a refusal whose dialog
 * the member closed is told.
 *
 * @param {Naming} opening what the refused write saved
 * @param {Label} sent the refused name and link
 * @param {any} body the problem body
 * @returns {Promise<boolean>} true once the refusal is handled and the counter is fresh
 */
async function keepTyped(opening, sent, body) {
    if (opening.mode !== 'label' || body?.code !== STALE_WRITE) return showRefusal(body);
    if (!(await showStoredState())) return true;
    const stored = editor?.querySelector(
        `[data-trigger="loadout-label"][data-loadout-id="${CSS.escape(opening.loadoutId)}"]`,
    );
    if (stored instanceof HTMLElement && isStored(sent, stored.dataset)) {
        opening.dialog.close();
        showFrontendSuccessToast(pageText('labelled'));
        sections.notify('loadouts');
    } else if (stored instanceof HTMLElement && opening.dialog.isShown()) {
        opening.labelVersion = Number(stored.dataset.labelVersion);
        showStored(stored.dataset);
    } else {
        opening.dialog.close();
        showFrontendErrorToast(pageText('conflict'));
    }
    return true;
}

/**
 * Tells whether a sent name and link are the stored ones.
 *
 * @param {Label} sent what was sent
 * @param {DOMStringMap} data the stored values
 * @returns {boolean} true when they are
 */
function isStored({ name, erkulUrl }, data) {
    return isSameText(name, data.name || '') && isSameText(erkulUrl || '', data.erkulUrl || '');
}

/**
 * Shows or hides what is stored in place of the typed name and link.
 *
 * @param {DOMStringMap | null} data the stored values, or null to hide them
 */
function showStored(data) {
    const box = labelForm?.querySelector('[data-stored-label]');
    const name = box?.querySelector('[data-stored-name]');
    const link = box?.querySelector('[data-stored-link]');
    if (!(box instanceof HTMLElement) || !name || !link) return;
    name.textContent = data?.name || '';
    link.textContent = data?.erkulUrl || '';
    box.hidden = !data;
}

/**
 * Opens the name dialog.
 *
 * @param {LabelMode} mode what saving it does
 * @param {DOMStringMap} data the loadout's values the opener carries
 */
function openNaming(mode, data) {
    if (!labelForm) return;
    labelForm.reset();
    showStored(null);
    field('name').value = mode === 'label' ? data.name || '' : '';
    field('erkulUrl').value = data.erkulUrl || '';
    labelForm.querySelectorAll('[data-mode-hint]').forEach((hint) => {
        if (hint instanceof HTMLElement) hint.hidden = hint.dataset.modeHint !== mode;
    });
    const unsaved = labelForm.querySelector('[data-copy-unsaved]');
    if (unsaved instanceof HTMLElement) {
        unsaved.hidden = mode !== 'copy' || !draft?.holdsChanges();
    }
    const link = labelForm.querySelector('[data-link-field]');
    if (link instanceof HTMLElement) link.hidden = mode === 'copy';
    naming = {
        dialog: openOwnDialog(LABEL_MODAL, { focus: field('name') }),
        mode,
        loadoutId: data.loadoutId || '',
        labelVersion: Number(data.labelVersion || 0),
    };
}

/**
 * Finds a field of the name dialog.
 *
 * @param {string} name the field's name
 * @returns {HTMLInputElement} the field
 */
function field(name) {
    return /** @type {HTMLInputElement} */ (labelForm?.elements.namedItem(name));
}

/**
 * Builds the write of the name dialog.
 *
 * @param {Naming} opening what the dialog was opened for
 * @returns {{method: string, url: string, payload: Label, successMessage: string}} the
 *     request and its success text
 */
function namingWrite({ mode, loadoutId, labelVersion }) {
    const name = field('name').value.trim();
    const erkulUrl = field('erkulUrl').value.trim() || null;
    const own = `${pageUrl}/${encodeURIComponent(loadoutId)}`;
    switch (mode) {
        case 'copy':
            return {
                method: 'POST',
                url: `${own}/copies`,
                payload: { name },
                successMessage: pageText('copied'),
            };
        case 'label':
            return {
                method: 'PUT',
                url: `${own}/label`,
                payload: { name, erkulUrl, labelVersion },
                successMessage: pageText('labelled'),
            };
        default:
            return {
                method: 'POST',
                url: pageUrl,
                payload: { name, erkulUrl },
                successMessage: pageText('created'),
            };
    }
}

/**
 * Saves the name dialog and shows the outcome: a new loadout, or the stored state after a new name.
 *
 * @param {Naming} opening what the dialog was opened for
 * @returns {Promise<boolean>} whether it is saved
 */
async function saveNaming(opening) {
    const write = namingWrite(opening);
    const result = await sections.write({
        ...write,
        onConflict: (/** @type {any} */ body) => keepTyped(opening, write.payload, body),
    });
    if (!result.ok) return false;
    const saved = /** @type {Loadout} */ (result.body);
    opening.dialog.close();
    if (opening.mode === 'label') await draft?.refresh();
    else await draft?.follow(() => load(saved.id || ''));
    return true;
}

/**
 * Deletes a loadout and shows the default one in its place. One that is gone already, as after a
 * deletion whose answer got lost, counts as deleted.
 *
 * @param {string} loadoutId the loadout
 * @param {OwnDialog} dialog the opening that asked
 * @returns {Promise<boolean>} whether it is deleted
 */
async function deleteLoadout(loadoutId, dialog) {
    const given = draft?.work();
    const { ok, status } = await sections.write({
        method: 'DELETE',
        url: `${pageUrl}/${encodeURIComponent(loadoutId)}`,
        toast: false,
        onConflict: showRefusal,
        onError: (/** @type {number} */ refusal) => refusal === HTTP_NOT_FOUND,
    });
    if (!ok && status !== HTTP_NOT_FOUND) return false;
    showFrontendSuccessToast(pageText('deleted'));
    dialog.close();
    if (given) await showDefault(loadoutId, await given);
    return true;
}

/**
 * Shows the default loadout in place of a deleted one, once the tool answers again when it does not
 * now.
 *
 * @param {string} loadoutId the deleted loadout
 * @param {import('/js/loadout/ship-loadout-draft.js').Work} given the work the member gave up with it
 */
async function showDefault(loadoutId, given) {
    if (await draft?.leave(loadoutId, given, () => load(''))) return;
    document.addEventListener('krt:reachable', () => void showDefault(loadoutId, given), {
        once: true,
    });
}

labelForm?.addEventListener('submit', (event) => {
    event.preventDefault();
    const opening = naming;
    if (!opening) return;
    const kind = opening.mode === 'label' ? 'stored' : 'other';
    void draft?.writes.send(opening.dialog, kind, () => saveNaming(opening));
});

deleteForm?.addEventListener('submit', async (event) => {
    event.preventDefault();
    if (!deleting) return;
    const { dialog, loadoutId } = deleting;
    const isDeleted = await draft?.writes.run(
        'other',
        () => runOnce(`delete ${loadoutId}`, () => deleteLoadout(loadoutId, dialog)),
        dialog,
    );
    if (isDeleted) dialog.close();
});

krtEvents.on('click', 'loadout-create', (button) => openNaming('create', button.dataset));
krtEvents.on('click', 'loadout-copy', (button) => openNaming('copy', button.dataset));
krtEvents.on('click', 'loadout-label', (button) =>
    draft?.writes.afterStored(button, ({ dataset }) => openNaming('label', dataset)),
);

krtEvents.on('click', 'loadout-delete', (button) => {
    if (!deleteForm) return;
    const name = deleteForm.querySelector('[data-delete-name]');
    if (name) name.textContent = button.dataset.name || '';
    const active = deleteForm.querySelector('[data-delete-active]');
    if (active instanceof HTMLElement) active.hidden = button.dataset.active !== 'true';
    const missions = deleteForm.querySelector('[data-delete-missions]');
    const names = deleteForm.querySelector('[data-delete-mission-names]');
    if (missions instanceof HTMLElement) missions.hidden = !button.dataset.missions;
    if (names) names.textContent = button.dataset.missions || '';
    deleting = { dialog: openOwnDialog(DELETE_MODAL), loadoutId: button.dataset.loadoutId || '' };
});

/**
 * Marks a loadout active with the counter the page or its last write knows.
 *
 * @param {string} loadoutId the loadout
 * @param {number} shownVersion the counter the page shows
 * @returns {Promise<boolean>} whether it is marked
 */
async function markActive(loadoutId, shownVersion) {
    const result = await sections.write({
        method: 'PUT',
        url: `${pageUrl}/active`,
        payload: { loadoutId, activeVersion: Math.max(shownVersion, markVersion) },
        successMessage: pageText('activated'),
        onConflict: showRefusal,
    });
    if (!result.ok) return false;
    const mark = /** @type {ApiDto<'ActiveLoadoutDto'>} */ (result.body);
    markVersion = mark.activeVersion ?? markVersion;
    return true;
}

krtEvents.on('click', 'loadout-activate', async (button) => {
    const loadoutId = button.dataset.loadoutId || '';
    if (marking === loadoutId) return;
    marking = loadoutId;
    const shownVersion = Number(button.dataset.activeVersion);
    try {
        const isMarked = await krtFetch.serialize(ACTIVE_QUEUE, () =>
            markActive(loadoutId, shownVersion),
        );
        if (isMarked) await draft?.refresh();
    } finally {
        if (marking === loadoutId) marking = '';
    }
});

editor?.addEventListener('click', async (event) => {
    const target = event.target;
    const tab = target instanceof Element ? target.closest('a[data-loadout-tab]') : null;
    if (!(tab instanceof HTMLAnchorElement)) return;
    if (event.button !== 0 || event.ctrlKey || event.metaKey || event.shiftKey) return;
    const { href } = tab;
    const writes = draft?.writes;
    if (writes?.any()) {
        event.preventDefault();
        event.stopPropagation();
        const isLast = await askLast({ what: 'tab', of: href }, async () => {
            await writes.settled();
            return true;
        });
        if (isLast && !hands?.busy()) tabOf(href)?.click();
        return;
    }
    draft?.guard();
    if (hasUnsavedChanges()) return;
    event.preventDefault();
    void draft?.replace(() =>
        krtFetch.swap({
            url: href,
            container: editor,
            fragmentValue: 'editor',
            history: true,
            errorMessage: pageText('loadError'),
        }),
    );
});

/**
 * Finds the tab of an address in the present rendering.
 *
 * @param {string} href the tab's address
 * @returns {HTMLAnchorElement | undefined} the tab
 */
function tabOf(href) {
    const tabs = editor?.querySelectorAll('a[data-loadout-tab]') || [];
    return /** @type {HTMLAnchorElement[]} */ (Array.from(tabs)).find((it) => it.href === href);
}

document.addEventListener('krt:swapped', (event) => {
    if (event.detail.container !== editor) return;
    const heading = document.querySelector('.page-title h1');
    const current = editor?.querySelector('[data-page-heading]');
    if (heading && current instanceof HTMLElement) {
        heading.textContent = current.dataset.pageHeading || '';
    }
});
