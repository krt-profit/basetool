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
import { krtModal } from '/js/kernel/krt-modal.js';
import { krtPageSections } from '/js/kernel/krt-page-sections.js';
import { showFrontendErrorToast } from '/js/kernel/toast.js';
import { hasUnsavedChanges, resetUnsavedChanges } from '/js/kernel/unsaved-changes.js';
import { initValuesBar } from '/js/loadout/loadout-values-bar.js';
import { STALE_WRITE, createLoadoutDraft } from '/js/loadout/ship-loadout-draft.js';
import { initMoveDialog } from '/js/loadout/ship-loadout-move.js';
import { initNotes } from '/js/loadout/ship-loadout-notes.js';
import { initPartDialog } from '/js/loadout/ship-loadout-parts.js';
import { initSharing } from '/js/loadout/ship-loadout-share.js';
import { initValueReport } from '/js/loadout/ship-loadout-value-report.js';

/** @typedef {ApiDto<'LoadoutDto'>} Loadout */
/** @typedef {'create' | 'copy' | 'label'} LabelMode */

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

/** What the name dialog saves: the mode, the loadout and the counter of its name. */
const naming = { mode: /** @type {LabelMode} */ ('create'), loadoutId: '', labelVersion: 0 };

/** The loadout the delete dialog asks about. */
let deleting = '';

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
    receiver: { coalesceMs: 1500, refresh: () => void showStoredState() },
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
const draft = editor
    ? createLoadoutDraft({
          editor,
          pageUrl,
          sections,
          text: pageText,
          focusShown,
          unsavedNote: () => notes?.unsavedForm() || null,
      })
    : null;
if (editor && draft) {
    initPartDialog({ sections, text: pageText, draft });
    initMoveDialog({ sections, text: pageText, draft, showOutcome });
    initValueReport({ sections, text: pageText, draft });
    notes = initNotes({ editor, sections, text: pageText, draft });
}
initSharing({ sections, text: pageText, pageUrl, showOutcome });
initValuesBar();

/**
 * Shows the state another page saved and keeps what is not saved here.
 *
 * @returns {Promise<boolean>} whether the state could be read
 */
async function showStoredState() {
    return !!(await draft?.refresh({ broadcast: false }));
}

/**
 * Shows the outcome of a write. While something is not saved the loadout on view stays.
 *
 * @param {string} loadoutId the loadout to show otherwise
 */
async function showOutcome(loadoutId) {
    if (await draft?.follow(() => load(loadoutId))) focusShown();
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
 * the next save goes through. The dialog closes when the loadout can no longer be named.
 *
 * @param {any} body the problem body
 * @returns {Promise<boolean>} true once the refusal is handled and the counter is fresh
 */
async function keepTyped(body) {
    if (naming.mode !== 'label' || body?.code !== STALE_WRITE) return showRefusal(body);
    const { loadoutId } = naming;
    const refreshed = await showStoredState();
    if (!refreshed || naming.mode !== 'label' || naming.loadoutId !== loadoutId) return true;
    const stored = editor?.querySelector(
        `[data-trigger="loadout-label"][data-loadout-id="${CSS.escape(loadoutId)}"]`,
    );
    if (stored instanceof HTMLElement) {
        naming.labelVersion = Number(stored.dataset.labelVersion);
        showStored(stored.dataset);
    } else {
        krtModal.close(LABEL_MODAL);
        showFrontendErrorToast(pageText('conflict'));
    }
    return true;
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
    naming.mode = mode;
    naming.loadoutId = data.loadoutId || '';
    naming.labelVersion = Number(data.labelVersion || 0);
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
    krtModal.open(LABEL_MODAL, { focus: field('name') });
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
 * @returns {{method: string, url: string, payload: object, successMessage: string}} the
 *     request and its success text
 */
function namingWrite() {
    const name = field('name').value.trim();
    const erkulUrl = field('erkulUrl').value.trim() || null;
    const own = `${pageUrl}/${encodeURIComponent(naming.loadoutId)}`;
    switch (naming.mode) {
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
                payload: { name, erkulUrl, labelVersion: naming.labelVersion },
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

labelForm?.addEventListener('submit', async (event) => {
    event.preventDefault();
    const result = await sections.write({ ...namingWrite(), onConflict: keepTyped });
    draft?.guard();
    if (!result.ok) return;
    const saved = /** @type {Loadout} */ (result.body);
    krtModal.close(LABEL_MODAL);
    await showOutcome(saved.id || '');
});

deleteForm?.addEventListener('submit', async (event) => {
    event.preventDefault();
    const result = await sections.write({
        method: 'DELETE',
        url: `${pageUrl}/${encodeURIComponent(deleting)}`,
        successMessage: pageText('deleted'),
        onConflict: showRefusal,
    });
    if (!result.ok) {
        draft?.guard();
        return;
    }
    resetUnsavedChanges();
    krtModal.close(DELETE_MODAL);
    if (await draft?.replace(() => load(''))) focusShown();
});

krtEvents.on('click', 'loadout-create', (button) => openNaming('create', button.dataset));
krtEvents.on('click', 'loadout-copy', (button) => openNaming('copy', button.dataset));
krtEvents.on('click', 'loadout-label', (button) => openNaming('label', button.dataset));

krtEvents.on('click', 'loadout-delete', (button) => {
    if (!deleteForm) return;
    deleting = button.dataset.loadoutId || '';
    const name = deleteForm.querySelector('[data-delete-name]');
    if (name) name.textContent = button.dataset.name || '';
    const active = deleteForm.querySelector('[data-delete-active]');
    if (active instanceof HTMLElement) active.hidden = button.dataset.active !== 'true';
    const missions = deleteForm.querySelector('[data-delete-missions]');
    const names = deleteForm.querySelector('[data-delete-mission-names]');
    if (missions instanceof HTMLElement) missions.hidden = !button.dataset.missions;
    if (names) names.textContent = button.dataset.missions || '';
    krtModal.open(DELETE_MODAL);
});

krtEvents.on('click', 'loadout-activate', async (button) => {
    const loadoutId = button.dataset.loadoutId || '';
    const result = await sections.write({
        method: 'PUT',
        url: `${pageUrl}/active`,
        payload: { loadoutId, activeVersion: Number(button.dataset.activeVersion) },
        submitter: button,
        successMessage: pageText('activated'),
        onConflict: showRefusal,
    });
    if (result.ok) await showOutcome(loadoutId);
});

editor?.addEventListener('click', async (event) => {
    const target = event.target;
    const tab = target instanceof Element ? target.closest('a[data-loadout-tab]') : null;
    if (!(tab instanceof HTMLAnchorElement)) return;
    if (event.button !== 0 || event.ctrlKey || event.metaKey || event.shiftKey) return;
    const { href } = tab;
    if (draft?.underWay()) {
        event.preventDefault();
        event.stopPropagation();
        await draft.settled();
        tabOf(href)?.click();
        return;
    }
    draft?.guard();
    if (hasUnsavedChanges()) return;
    event.preventDefault();
    const shown = await draft?.replace(() =>
        krtFetch.swap({
            url: href,
            container: editor,
            fragmentValue: 'editor',
            history: true,
            errorMessage: pageText('loadError'),
        }),
    );
    if (shown) focusShown();
    else tabOf(href)?.focus();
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
