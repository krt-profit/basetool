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

import { showFrontendErrorToast, showFrontendSuccessToast } from '/js/kernel/toast.js';
import { krtHtml } from '/js/kernel/krt-html.js';
import { mapName, showMapSymbols } from '/js/kernel/krt-map-symbols.js';
import { krtModal } from '/js/kernel/krt-modal.js';
import { krtPageSections } from '/js/kernel/krt-page-sections.js';
import {
    bindPager,
    pagerLabels,
    reloadedBeyondEnd,
    renderPager,
} from '/js/catalogue/catalogue-pager.js';
import {
    bindLinkRowActions,
    bindTypedFilter,
    byId as $,
    changeLink as sendLinkChange,
    createLinkPicker,
    filterValue,
    idOf,
    showCandidates,
    swapRow,
} from '/js/catalogue/catalogue-link-admin.js';
import {
    PAGE_URL,
    joinFacts,
    objectName,
    readJson,
    readList,
    storageChips,
    t,
    typeAndSystem,
} from '/js/catalogue/starmap-common.js';
import {
    askStoragePlaceEffect,
    bindLinkChoice,
    touchesStoragePlace,
} from '/js/catalogue/starmap-link-choice.js';
import { bindProposals, loadProposals, reloadProposals } from '/js/catalogue/starmap-proposals.js';
import { changeOf, selectCurrent, settingSelect } from '/js/catalogue/starmap-settings.js';
import { bindWaiting, loadWaiting, reloadWaiting } from '/js/catalogue/starmap-waiting.js';

/** @import { StoragePlaceEffect } from '/js/catalogue/starmap-link-choice.js' */
/** @typedef {ApiDto<'StarmapObjectAdminDto'>} StarmapObject */
/** @typedef {ApiDto<'StarmapPlaceLinkDto'>} StarmapPlace */
/** @typedef {'SET' | 'CLEAR' | 'RELEASE'} LinkAction */

/**
 * The objects the object list shows, by id, so a row can be re-rendered after a write.
 *
 * @type {Map<string, StarmapObject>}
 */
const shownObjects = new Map();

/**
 * The rows the link list shows, by id.
 *
 * @type {Map<string, StarmapPlace>}
 */
const shownPlaces = new Map();

/**
 * The objects the link picker offers, by id, so a confirmation can name the picked one.
 *
 * @type {Map<string, StarmapObject>}
 */
const shownCandidates = new Map();

let objectsPage = 0;
let placesPage = 0;

/**
 * One opening of the storage-place dialog, with the object it creates a place on, or the proposal on
 * it, as shown. Its identity tells two openings on one object apart.
 *
 * @typedef {{ target: StarmapObject | ApiDto<'StarmapStorageProposalDto'> }} StorageOpening
 */

/**
 * The latest opening of the storage-place dialog.
 *
 * @type {StorageOpening | null}
 */
let storageOpening = null;

/**
 * The page's section seam: writes go through it, and a peer admin's change or an APPLY, announced in
 * the admin room's `starmap` section, reloads every list on its current page.
 */
const sections = krtPageSections.create({
    topicClass: 'CATALOGUE_ADMIN',
    topic: 'catalogue-admin',
    sections: { starmap: { container: '#starmap-objects' } },
    receiver: {
        coalesceMs: 1500,
        refresh() {
            reloadUnconfirmed();
            loadObjects(objectsPage);
            loadPlaces(placesPage);
        },
    },
});

/**
 * Gives the names of a list the symbol that opens the map at the object.
 *
 * @param {Element | null} root the list or row
 */
function showSymbols(root) {
    showMapSymbols(root, { tab: 'overview', label: t('mapLink') });
}

/** Reloads the two lists a link decides on: the proposals and the places without an object. */
function reloadUnconfirmed() {
    reloadProposals();
    reloadWaiting();
}

/** The object picker of a link row. */
const picker = createLinkPicker({
    modalId: 'starmap-link-modal',
    subjectId: 'starmap-link-row',
    searchId: 'starmap-link-search',
    candidatesId: 'starmap-link-candidates',
    subject: (/** @type {StarmapPlace} */ p) => p.name || '',
    search: (/** @type {StarmapPlace} */ p) => p.name || '',
    loadCandidates,
    link: linkPicked,
});

/**
 * Renders the player storage the game registers for an object (REQ-P4K-083): a chip for the
 * registration and each noteworthy flag, and the object whose storage it uses.
 *
 * @param {StarmapObject} o the object
 * @returns {KrtHtml} the cell content, empty for an object without either
 */
function storageCell(o) {
    const inventory = o.storageInventory
        ? krtHtml`<span class="cell-sub">${t('storageInventory')}: ${objectName(o.storageInventory)}</span>`
        : '';
    return krtHtml`${storageChips(o.storage)}${inventory}`;
}

/**
 * A yes / no / unknown label.
 *
 * @param {boolean | null | undefined} value the flag
 * @returns {string} the label
 */
function yesNo(value) {
    if (value == null) return t('unknown');
    return value ? t('yes') : t('no');
}

/**
 * Renders what the P4K data says about an object: its type and star system, whether it has a
 * position, whether the game hides it in the starmap, and its player storage.
 *
 * @param {StarmapObject} o the object
 * @returns {KrtHtml} the cell content
 */
function gameDataCell(o) {
    return krtHtml`${typeAndSystem(o)}<span class="cell-sub">${t('position')}: ${yesNo(o.hasPosition)}</span><span class="cell-sub">${t(
        'hiddenInGame',
    )}: ${yesNo(o.hideInStarmap)}</span> ${storageCell(o)}`;
}

/**
 * Renders one object row.
 *
 * @param {StarmapObject} o the object
 * @returns {KrtHtml} the row markup
 */
function objectRow(o) {
    const visibility = o.visible
        ? krtHtml`<span class="chip chip--success">${t('visible')}</span>`
        : krtHtml`<span class="chip chip--muted">${t('hidden')}</span>`;
    const retired = o.retired
        ? krtHtml`<span class="cell-sub"><span class="chip chip--warning">${t('retired')}</span></span>`
        : '';
    const storagePlace = o.storagePlaceId
        ? krtHtml`<span class="cell-sub">${t('storagePlace')}: ${o.storagePlaceName || ''}</span>`
        : '';
    const create =
        o.visible && !o.storagePlaceId
            ? krtHtml`<button type="button" class="btn btn-ghost btn-xs" data-storage-create>${t(
                  'storageCreate',
              )}</button>`
            : '';
    const surface = o.hasSurface
        ? krtHtml` <span class="starmap-override"><span aria-hidden="true">${t('surfaceLabel')}:</span>${settingSelect(
              'surface',
              o,
          )}</span>`
        : '';
    return krtHtml`<tr data-testid="starmap-object-row" data-object-id="${idOf(o)}"><td><span class="cell-title">${mapName(
        objectName(o),
        idOf(o),
    )}</span><span class="cell-sub data-value--mono">${o.className || ''}</span>${storagePlace}${retired}</td><td data-testid="starmap-object-data">${gameDataCell(
        o,
    )}</td><td class="cell-status starmap-phone-label" data-label="${t(
        'visibility',
    )}">${visibility}</td><td class="cell-actions">${create} <span class="starmap-override starmap-phone-label" data-label="${t(
        'overrideLabel',
    )}">${settingSelect('visibility', o)}</span>${surface}</td></tr>`;
}

/**
 * Loads one page of the objects with the current filters.
 *
 * @param {number} page the zero-based page
 */
function loadObjects(page) {
    const params = new URLSearchParams({ page: String(page) });
    const query = filterValue('starmap-objects-query');
    const system = filterValue('starmap-objects-system');
    const type = filterValue('starmap-objects-type');
    if (query) params.set('query', query);
    if (system) params.set('starSystem', system);
    if (type) params.set('type', type);
    readList('starmap-objects', () =>
        readJson(`${PAGE_URL}/objects?${params}`, 'starmap-objects').then(
            (/** @type {ApiPage<'StarmapObjectAdminDto'> | null} */ result) => {
                if (!result) return;
                if (reloadedBeyondEnd(page, result, loadObjects)) return;
                objectsPage = page;
                const rows = result.content || [];
                shownObjects.clear();
                rows.forEach((o) => shownObjects.set(idOf(o), o));
                const body = $('starmap-objects');
                const empty = $('starmap-objects-empty');
                if (empty) empty.hidden = rows.length > 0;
                if (body) {
                    krtHtml.set(body, rows.map(objectRow));
                    selectCurrent(body);
                    showSymbols(body);
                }
                renderPager($('starmap-objects-pager'), result, pagerLabels(t));
            },
        ),
    );
}

/**
 * Shows an object as saved, in its row.
 *
 * @param {StarmapObject} o the object
 */
function showObject(o) {
    shownObjects.set(idOf(o), o);
    const row = document.querySelector(`tr[data-object-id="${CSS.escape(idOf(o))}"]`);
    if (!row) return;
    const fresh = swapRow(row, objectRow(o));
    if (!fresh) return;
    selectCurrent(fresh);
    showSymbols(fresh);
}

/**
 * Sends a changed setting of an object and swaps its row in place; a stale version reloads the list.
 *
 * @param {HTMLSelectElement} select the changed select
 */
function onSettingChange(select) {
    const row = select.closest('tr[data-object-id]');
    const o = row instanceof HTMLElement ? shownObjects.get(row.dataset.objectId || '') : null;
    const change = o ? changeOf(select, o) : null;
    if (!o || !change) return;
    sections
        .write({
            method: 'POST',
            url: `${PAGE_URL}/objects/${encodeURIComponent(idOf(o))}/${change.path}`,
            payload: change.payload,
            submitter: select,
            toast: false,
            errorMessage: t('error'),
            onConflict() {
                showFrontendErrorToast(t('conflict'));
                loadObjects(objectsPage);
                return true;
            },
        })
        .then((result) => {
            if (!result.ok) {
                select.value = select.dataset.current || '';
                return;
            }
            showFrontendSuccessToast(t(change.toast));
            showObject(/** @type {StarmapObject} */ (result.body));
        });
}

/**
 * Opens the storage-place dialog for an object. The curated name starts with the UEX name of the
 * city or space station a proposal stands for, else empty: the P4K name is game text
 * (REQ-P4K-033) and `location.name` reaches the exchange.
 *
 * @param {StarmapObject | ApiDto<'StarmapStorageProposalDto'>} o the object, or the proposal on it
 */
function openStorageDialog(o) {
    const form = $('starmap-storage-form');
    if (form instanceof HTMLFormElement) form.reset();
    storageOpening = { target: o };
    clearNameError();
    const objectLabel = $('starmap-storage-object');
    if (objectLabel) objectLabel.textContent = objectName(o);
    const objectKey = $('starmap-storage-object-key');
    if (objectKey) {
        objectKey.textContent = joinFacts(o.className, o.starSystem);
    }
    const name = $('starmap-storage-name');
    const uexPlace = 'uexPlaces' in o ? o.uexPlaces?.[0] : null;
    if (name instanceof HTMLInputElement) name.value = uexPlace?.name || '';
    krtModal.open('starmap-storage-modal', { focus: name });
}

/**
 * Whether the storage-place dialog is still open as it was when a write was sent from it.
 *
 * @param {StorageOpening} opening the opening that sent the write
 * @returns {boolean} false once the dialog is closed or was opened again
 */
function stillOpen(opening) {
    return storageOpening === opening && krtModal.isOpen('starmap-storage-modal');
}

/** Removes the message at the storage-place dialog's name field. */
function clearNameError() {
    const slot = $('starmap-storage-name-error');
    if (slot) slot.textContent = '';
    const name = $('starmap-storage-name');
    if (!name) return;
    name.removeAttribute('aria-invalid');
    name.classList.remove('input-error');
}

/** Tells at the storage-place dialog's name field that another place has the name. */
function showNameTaken() {
    const slot = $('starmap-storage-name-error');
    if (slot) slot.textContent = t('nameTaken');
    const name = $('starmap-storage-name');
    if (!name) return;
    name.setAttribute('aria-invalid', 'true');
    name.classList.add('input-error');
    name.focus();
}

/**
 * Creates the storage place the dialog describes and settles it in both lists. A name another
 * place has is told at its field and keeps the dialog; any other conflict closes it. An answer that
 * finds the dialog closed or opened again leaves it alone and is told in a toast.
 *
 * @param {SubmitEvent} e the submit
 */
function onStorageSubmit(e) {
    e.preventDefault();
    const opening = storageOpening;
    if (!opening) return;
    const { target } = opening;
    const objectId = idOf(target);
    const name = $('starmap-storage-name');
    const description = $('starmap-storage-description');
    const hidden = $('starmap-storage-hidden');
    const home = $('starmap-storage-home');
    sections
        .write({
            method: 'POST',
            url: `${PAGE_URL}/objects/${encodeURIComponent(objectId)}/storage-place`,
            payload: {
                name: name instanceof HTMLInputElement ? name.value.trim() : '',
                description: description instanceof HTMLTextAreaElement ? description.value : '',
                hidden: hidden instanceof HTMLInputElement && hidden.checked,
                homeLocation: home instanceof HTMLInputElement && home.checked,
                starmapObjectGuid: target.guid,
            },
            submitter: $('starmap-storage-submit'),
            toast: false,
            errorMessage: t('error'),
            onConflict(body) {
                const shown = stillOpen(opening);
                if (body?.code === 'DUPLICATE_ENTITY') {
                    if (shown) showNameTaken();
                    else showFrontendErrorToast(t('nameTaken'));
                    return true;
                }
                showFrontendErrorToast(t('conflict'));
                if (shown) krtModal.close('starmap-storage-modal');
                reloadProposals();
                loadObjects(objectsPage);
                return true;
            },
            onError(status) {
                if (status !== 400) return false;
                showFrontendErrorToast(t('storageRefused'));
                return true;
            },
        })
        .then((result) => {
            if (!result.ok) return;
            const created = /** @type {ApiDto<'LocationDto'>} */ (result.body);
            if (stillOpen(opening)) {
                krtModal.close('starmap-storage-modal');
                storageOpening = null;
            }
            showFrontendSuccessToast(t('toastStorage'));
            settleStoragePlace(objectId, created);
        });
}

/**
 * Shows a created storage place in place: its object's row, when the object list shows it, carries
 * the place, and the proposal list reloads, so the proposal on the object leaves it.
 *
 * @param {string} objectId the object
 * @param {ApiDto<'LocationDto'>} created the created place
 */
function settleStoragePlace(objectId, created) {
    const o = shownObjects.get(objectId);
    if (o) {
        showObject(
            Object.assign({}, o, { storagePlaceId: created.id, storagePlaceName: created.name }),
        );
    }
    reloadProposals();
}

/**
 * Handles the object list's clicks: the storage-place opener.
 *
 * @param {MouseEvent} e the click
 */
function onObjectsClick(e) {
    const target = e.target instanceof Element ? e.target : null;
    const btn = target ? target.closest('button[data-storage-create]') : null;
    const row = btn ? btn.closest('tr[data-object-id]') : null;
    if (!(row instanceof HTMLElement)) return;
    const o = shownObjects.get(row.dataset.objectId || '');
    if (o) openStorageDialog(o);
}

/**
 * Renders one link row with the actions its state allows; the link of a row with a storage place
 * cannot be cleared.
 *
 * @param {StarmapPlace} p the row
 * @returns {KrtHtml} the row markup
 */
function placeRow(p) {
    const linked = p.starmapObjectId
        ? krtHtml`<span class="data-value--mono">${p.starmapObjectClassName || p.starmapObjectGuid || ''}</span>`
        : krtHtml`<span class="text-muted">${t('unlinked')}</span>`;
    const manual = p.manual ? krtHtml` <span class="chip chip--info">${t('manual')}</span>` : '';
    const storagePlace = p.storagePlaceId
        ? krtHtml`<span class="cell-sub">${t('storagePlace')}: ${p.storagePlaceName || ''}</span>`
        : '';
    const clear =
        p.starmapObjectId && !p.storagePlaceId
            ? krtHtml` <button type="button" class="btn btn-quiet-danger btn-xs" data-link-action="CLEAR">${t(
                  'actionClear',
              )}</button>`
            : '';
    const release = p.manual
        ? krtHtml` <button type="button" class="btn btn-ghost btn-xs" data-link-action="RELEASE">${t(
              'actionRelease',
          )}</button>`
        : '';
    return krtHtml`<tr data-testid="starmap-place-row" data-place-id="${idOf(p)}"><td><span class="cell-title">${mapName(
        p.name || '',
        p.starmapObjectId,
    )}</span></td><td data-label="${t('system')}">${p.starSystem || ''}</td><td data-label="${t(
        'linkedObject',
    )}">${linked}${manual}${storagePlace}</td><td class="cell-actions"><button type="button" class="btn btn-ghost btn-xs" data-link-open>${t(
        'actionLink',
    )}</button>${clear}${release}</td></tr>`;
}

/** @returns {string} the UEX table the link list shows */
function currentKind() {
    return filterValue('starmap-links-kind') || 'CITY';
}

/**
 * Loads one page of the link rows with the current filters.
 *
 * @param {number} page the zero-based page
 */
function loadPlaces(page) {
    const params = new URLSearchParams({ page: String(page) });
    const query = filterValue('starmap-links-query');
    const unlinked = $('starmap-links-unlinked');
    if (query) params.set('query', query);
    if (unlinked instanceof HTMLInputElement && unlinked.checked)
        params.set('unlinkedOnly', 'true');
    readList('starmap-links', () =>
        readJson(
            `${PAGE_URL}/places/${encodeURIComponent(currentKind())}?${params}`,
            'starmap-places',
        ).then((/** @type {ApiPage<'StarmapPlaceLinkDto'> | null} */ result) => {
            if (!result) return;
            if (reloadedBeyondEnd(page, result, loadPlaces)) return;
            placesPage = page;
            const rows = result.content || [];
            shownPlaces.clear();
            rows.forEach((p) => shownPlaces.set(idOf(p), p));
            const body = $('starmap-links');
            const empty = $('starmap-links-empty');
            if (empty) empty.hidden = rows.length > 0;
            if (body) krtHtml.set(body, rows.map(placeRow));
            showSymbols(body);
            renderPager($('starmap-links-pager'), result, pagerLabels(t));
        }),
    );
}

/**
 * Links a row to the picked object; a link that touches a storage place asks the admin first what
 * the place does (REQ-P4K-036, REQ-P4K-117).
 *
 * @param {StarmapPlace} p the row as shown
 * @param {string | null} objectId the picked object
 * @param {Element} submitter the control that picked it
 * @returns {Promise<boolean>} whether the change was saved
 */
function linkPicked(p, objectId, submitter) {
    const to = shownCandidates.get(objectId || '');
    if (!to) return Promise.resolve(false);
    if (!touchesStoragePlace(p, to)) return changeLink(p, 'SET', to, submitter);
    return askStoragePlaceEffect(p, to).then(
        (effect) => effect !== null && changeLink(p, 'SET', to, submitter, effect),
    );
}

/**
 * Sends a link change as a compare-and-set on the link the row shows and swaps the row in place
 * with the lists the link decides on; a link that changed meanwhile closes the picker and reloads the list.
 * A link that touches a storage place shows on its object and on other rows too, so every list reloads.
 *
 * @param {StarmapPlace} p the row as shown
 * @param {LinkAction} action the change
 * @param {StarmapObject | null} object the object to link for SET, as shown
 * @param {Element | null} submitter the control that sent it
 * @param {StoragePlaceEffect} [effect] what the admin confirmed about the storage places the link
 *     touches
 * @returns {Promise<boolean>} whether the change was saved
 */
function changeLink(p, action, object, submitter, effect) {
    return sendLinkChange({
        sections,
        url: `${PAGE_URL}/places/${encodeURIComponent(p.kind || currentKind())}/${encodeURIComponent(idOf(p))}/link`,
        payload: {
            action,
            starmapObjectId: object ? idOf(object) : null,
            starmapObjectGuid: object ? object.guid : null,
            expectedStarmapObjectId: p.starmapObjectId || null,
            expectedManual: p.manual === true,
            ...effect?.payload,
        },
        action,
        submitter,
        t,
        labels: effect ? effect.labels : { conflict: 'linkConflict' },
        reload() {
            picker.dismiss();
            loadPlaces(placesPage);
        },
        show(/** @type {StarmapPlace} */ updated) {
            reloadUnconfirmed();
            if (effect) {
                loadObjects(objectsPage);
                loadPlaces(placesPage);
                return;
            }
            shownPlaces.set(idOf(updated), updated);
            const row = document.querySelector(`tr[data-place-id="${CSS.escape(idOf(updated))}"]`);
            if (row) showSymbols(swapRow(row, placeRow(updated)));
        },
    });
}

/**
 * Renders an object the link dialog offers, with what tells it from others of its name.
 *
 * @param {StarmapObject} o the object
 * @returns {KrtHtml} the list entry
 */
function candidateRow(o) {
    return krtHtml`<li data-testid="starmap-link-candidate"><span><span class="cell-title">${objectName(
        o,
    )}</span> <span class="cell-sub data-value--mono">${joinFacts(
        o.className,
        o.type,
        o.starSystem,
    )}</span></span><button type="button" class="btn btn-ghost btn-xs" data-candidate-id="${
        o.id
    }">${t('pick')}</button></li>`;
}

/** Loads the first page of the objects matching the picker's search as link candidates. */
function loadCandidates() {
    const query = filterValue('starmap-link-search');
    const params = new URLSearchParams({ page: '0' });
    if (query) params.set('query', query);
    readJson(`${PAGE_URL}/objects?${params}`, 'starmap-candidates').then(
        (/** @type {ApiPage<'StarmapObjectAdminDto'> | null} */ result) => {
            if (!result) return;
            const candidates = result.content || [];
            shownCandidates.clear();
            candidates.forEach((o) => shownCandidates.set(idOf(o), o));
            showCandidates(
                'starmap-link-candidates',
                'starmap-link-empty',
                candidates.map(candidateRow),
            );
        },
    );
}

/**
 * Keeps a filter form from submitting; its fields reload the list in place.
 *
 * @param {string} id the form id
 */
function holdSubmit(id) {
    const form = $(id);
    if (form) form.addEventListener('submit', (e) => e.preventDefault());
}

/** Wires the filters, pagers, row actions and dialogs, then loads every list. */
function initStarmap() {
    holdSubmit('starmap-objects-filter');
    holdSubmit('starmap-links-filter');
    ['starmap-objects-query', 'starmap-objects-system', 'starmap-objects-type'].forEach((id) =>
        bindTypedFilter(id, () => loadObjects(0)),
    );
    bindTypedFilter('starmap-links-query', () => loadPlaces(0));
    const kind = $('starmap-links-kind');
    if (kind) kind.addEventListener('change', () => loadPlaces(0));
    const unlinked = $('starmap-links-unlinked');
    if (unlinked) unlinked.addEventListener('change', () => loadPlaces(0));
    bindPager($('starmap-objects-pager'), loadObjects);
    bindPager($('starmap-links-pager'), loadPlaces);

    const objects = $('starmap-objects');
    if (objects) {
        objects.addEventListener('click', onObjectsClick);
        objects.addEventListener('change', (e) => {
            if (e.target instanceof HTMLSelectElement) onSettingChange(e.target);
        });
    }
    bindLinkRowActions({
        rowsId: 'starmap-links',
        rowSelector: 'tr[data-place-id]',
        find: (row) => shownPlaces.get(row.dataset.placeId || ''),
        open: picker.open,
        change: (p, action, btn) => changeLink(p, action, null, btn),
    });
    const storageForm = $('starmap-storage-form');
    if (storageForm) storageForm.addEventListener('submit', onStorageSubmit);
    const storageName = $('starmap-storage-name');
    if (storageName) storageName.addEventListener('input', clearNameError);
    bindLinkChoice();
    bindProposals({ sections, createPlace: openStorageDialog });
    bindWaiting();

    loadProposals(0);
    loadWaiting(0);
    loadObjects(0);
    loadPlaces(0);
}

if (document.readyState === 'loading') {
    document.addEventListener('DOMContentLoaded', initStarmap);
} else {
    initStarmap();
}
