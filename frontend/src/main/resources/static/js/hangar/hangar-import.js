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

import { showFrontendErrorToast } from '/js/kernel/toast.js';
import { krtModal } from '/js/kernel/krt-modal.js';
import { krtFetch } from '/js/kernel/krt-fetch.js';
import { formatMessage } from '/js/hangar/ship-unit-change.js';

/**
 * Binds the ship-list import of the own hangar: the import dialog with the export settings, the
 * file upload, the result dialog and the member's choices for the names that may mean several
 * ships and for the possible loaners, which re-send the same file with the choices
 * (REQ-HANGAR-015, REQ-HANGAR-019). The probably former loaners it lists are deleted through the
 * page's ordinary delete confirmation.
 *
 * @param {() => void} onShipsChanged refreshes the ship list once the dialog closes after an
 *     import created or updated ships
 * @param {(shipId: string, onDeleted: () => void) => void} confirmDelete opens the page's delete
 *     confirmation for one ship and calls back once it is deleted
 */
export function initHangarImport(onShipsChanged, confirmDelete) {
    const importBtn = document.getElementById('fleetview-import-btn');
    const fileInput = /** @type {HTMLInputElement | null} */ (
        document.getElementById('fleetview-file')
    );
    const startModal = document.getElementById('import-start-modal');
    const chooseBtn = document.getElementById('import-choose-file');
    const resultModal = document.getElementById('import-result-modal');
    const applyBtn = /** @type {HTMLButtonElement | null} */ (
        document.getElementById('import-apply-choices')
    );
    const ambiguousList = document.getElementById('import-ambiguous-list');
    const possibleList = document.getElementById('import-possible-loaners-list');
    const formerList = document.getElementById('import-former-loaners-list');
    if (
        !importBtn ||
        !fileInput ||
        !startModal ||
        !chooseBtn ||
        !resultModal ||
        !applyBtn ||
        !ambiguousList ||
        !possibleList ||
        !formerList
    ) {
        return;
    }
    const button = importBtn;
    const input = fileInput;
    const start = startModal;
    const modal = resultModal;
    const apply = applyBtn;
    const choiceList = ambiguousList;
    const possibleLoanerList = possibleList;
    const formerLoanerList = formerList;

    /** @type {File | null} */
    let lastFile = null;
    let shipsChanged = false;

    /**
     * Looks up an element of the import result dialog; the dialog always renders them.
     *
     * @param {string} id the element id
     * @returns {HTMLElement} the element
     */
    function resultElement(id) {
        return /** @type {HTMLElement} */ (document.getElementById(id));
    }

    /**
     * Clones the first element of one of the dialog's tile templates.
     *
     * @param {string} id the template's id
     * @returns {HTMLElement} the new tile
     */
    function tileFrom(id) {
        const template = /** @type {HTMLTemplateElement} */ (document.getElementById(id));
        return /** @type {HTMLElement} */ (
            /** @type {DocumentFragment} */ (template.content.cloneNode(true)).firstElementChild
        );
    }

    /**
     * Writes a tile's title and sub line.
     *
     * @param {HTMLElement} tile the tile
     * @param {string} title the title
     * @param {string} sub the sub line
     */
    function nameTile(tile, title, sub) {
        /** @type {HTMLElement} */ (tile.querySelector('.import-tile__title')).textContent = title;
        /** @type {HTMLElement} */ (tile.querySelector('.import-tile__sub')).textContent = sub;
    }

    /**
     * Replaces the list's children with one paragraph per name.
     *
     * @param {HTMLElement} list the list container
     * @param {string[]} names the names to show
     */
    function fillParagraphs(list, names) {
        list.replaceChildren(
            ...names.map((n) => {
                const p = document.createElement('p');
                p.textContent = n == null ? '' : String(n);
                return p;
            }),
        );
    }

    /**
     * Builds one choice row: the upload name with its entry count and a select of its ships.
     *
     * @param {ApiDto<'AmbiguousShipDto'>} ship the ambiguous name
     * @param {number} index the row's position, for the control id
     * @returns {HTMLElement} the row
     */
    function choiceRow(ship, index) {
        const row = document.createElement('div');
        row.className = 'form-group import-choice';
        const id = `import-choice-${index}`;
        const label = document.createElement('label');
        label.htmlFor = id;
        label.textContent = String(ship.name ?? '');
        if ((ship.count ?? 0) > 1) {
            const count = document.createElement('span');
            count.className = 'import-choice__count';
            count.textContent = formatMessage(choiceList.dataset.count, [ship.count ?? 0]);
            label.append(' ', count);
        }
        const select = document.createElement('select');
        select.id = id;
        select.dataset.name = String(ship.name ?? '');
        select.append(new Option(choiceList.dataset.choiceNone || '', ''));
        (ship.options ?? []).forEach((option) => {
            select.append(new Option(String(option.name ?? ''), String(option.id ?? '')));
        });
        select.addEventListener('change', updateApply);
        row.append(label, select);
        return row;
    }

    /**
     * Builds one possible loaner tile: the type, the upload's types whose matrix row names it, and
     * the choice preset to skip it.
     *
     * @param {ApiDto<'PossibleLoanerDto'>} loaner the possible loaner
     * @param {number} index the tile's position, for the radio group's name
     * @returns {HTMLElement} the tile
     */
    function possibleLoanerTile(loaner, index) {
        const tile = tileFrom('import-possible-loaner-tile');
        const name = String(loaner.name ?? '');
        nameTile(
            tile,
            name,
            formatMessage(possibleLoanerList.dataset.grantedBy, [
                (loaner.grantedBy ?? []).join(', '),
            ]),
        );
        tile.dataset.shipTypeId = String(loaner.shipTypeId ?? '');
        /** @type {HTMLElement} */ (tile.querySelector('.krt-segmented')).setAttribute(
            'aria-label',
            name,
        );
        tile.querySelectorAll('input[type="radio"]').forEach((radio) => {
            const option = /** @type {HTMLInputElement} */ (radio);
            option.name = `import-possible-loaner-${index}`;
            option.addEventListener('change', updateApply);
        });
        return tile;
    }

    /**
     * Builds one tile of a probably former loaner: name, type, location and unit, with its delete
     * action.
     *
     * @param {ApiDto<'ShipDto'>} ship the member's ship
     * @returns {HTMLElement} the tile
     */
    function formerLoanerTile(ship) {
        const tile = tileFrom('import-former-loaner-tile');
        const type = String(ship.shipType?.name ?? '');
        const location = ship.location?.name ? String(ship.location.name) : '–';
        nameTile(
            tile,
            ship.name ? String(ship.name) : type,
            `${ship.name ? type : formerLoanerList.dataset.unnamed || ''} · ${location} · `,
        );
        const unit = document.createElement('span');
        unit.className = 'squadron-badge';
        const squadron = ship.owningSquadron;
        if (squadron) {
            unit.title = String(squadron.name ?? '');
            unit.textContent = String(squadron.shorthand ?? squadron.name ?? '');
        } else {
            unit.classList.add('squadron-badge-muted');
            unit.textContent = '—';
        }
        /** @type {HTMLElement} */ (tile.querySelector('.import-tile__sub')).append(unit);
        /** @type {HTMLElement} */ (tile.querySelector('.import-tile__delete')).addEventListener(
            'click',
            () => {
                confirmDelete(String(ship.id ?? ''), () => {
                    tile.remove();
                    resultElement('import-former-loaners-section').hidden =
                        formerLoanerList.childElementCount === 0;
                });
            },
        );
        return tile;
    }

    /**
     * Returns the choices the member made for the ambiguous names.
     *
     * @returns {ApiDto<'HangarImportChoiceDto'>[]} one choice per name with a selected ship
     */
    function selectedChoices() {
        return Array.from(choiceList.querySelectorAll('select'))
            .filter((select) => select.value !== '')
            .map((select) => ({ name: select.dataset.name || '', shipTypeId: select.value }));
    }

    /**
     * Returns the possible loaners the member chose to import as own ships.
     *
     * @returns {string[]} their ship type ids
     */
    function importAsOwned() {
        return Array.from(possibleLoanerList.querySelectorAll('.import-tile'))
            .filter((tile) => {
                const checked = /** @type {HTMLInputElement | null} */ (
                    tile.querySelector('input[type="radio"]:checked')
                );
                return checked !== null && checked.value === 'own';
            })
            .map((tile) => /** @type {HTMLElement} */ (tile).dataset.shipTypeId || '');
    }

    /** Enables the apply button once a name has a chosen ship or a possible loaner is set to import. */
    function updateApply() {
        apply.disabled = selectedChoices().length === 0 && importAsOwned().length === 0;
    }

    /**
     * Shows the loaner part of the result: the figure and section of the possible loaners, the
     * loaners the import added, and the probably former loaners.
     *
     * @param {ApiDto<'FleetviewImportResponseDto'>} data the import outcome
     */
    function showLoaners(data) {
        const possible = data.possibleLoaners ?? [];
        resultElement('import-res-possible-loaners').textContent = String(possible.length);
        resultElement('import-res-possible-loaners-row').hidden = possible.length === 0;
        possibleLoanerList.replaceChildren(...possible.map(possibleLoanerTile));
        resultElement('import-possible-loaners-section').hidden = possible.length === 0;

        const added = data.loanersAdded ?? [];
        const addedLine = resultElement('import-loaners-added');
        addedLine.textContent = formatMessage(addedLine.dataset.template, [added.join(', ')]);
        addedLine.hidden = added.length === 0;

        const former = data.formerLoaners ?? [];
        formerLoanerList.replaceChildren(...former.map(formerLoanerTile));
        resultElement('import-former-loaners-section').hidden = former.length === 0;
    }

    /**
     * Fills the import result dialog and opens it unless it is already open.
     *
     * @param {ApiDto<'FleetviewImportResponseDto'>} data the import outcome
     */
    function showResult(data) {
        if ((data.importedCount ?? 0) > 0 || (data.updatedCount ?? 0) > 0) {
            shipsChanged = true;
        }
        const ambiguous = data.ambiguousShips ?? [];
        resultElement('import-res-imported').textContent = String(data.importedCount ?? '');
        resultElement('import-res-updated').textContent = String(data.updatedCount ?? '');
        resultElement('import-res-skipped').textContent = String(data.skippedCount ?? '');
        resultElement('import-res-ambiguous').textContent = String(ambiguous.length);
        resultElement('import-res-duplicates').textContent = String(data.duplicateCount ?? '');

        showLoaners(data);

        choiceList.replaceChildren(...ambiguous.map(choiceRow));
        resultElement('import-ambiguous-section').hidden = ambiguous.length === 0;
        apply.hidden = ambiguous.length === 0 && (data.possibleLoaners ?? []).length === 0;
        updateApply();

        const skipped = data.skippedShips ?? [];
        fillParagraphs(resultElement('import-skip-list'), skipped);
        resultElement('import-skip-section').hidden = skipped.length === 0;

        const duplicates = data.duplicateShips ?? [];
        fillParagraphs(resultElement('import-dup-list'), duplicates);
        resultElement('import-dup-section').hidden = duplicates.length === 0;

        if (!krtModal.isOpen(modal)) {
            krtModal.open(modal);
        }
    }

    /** Closes the dialog and refreshes the ship list when an import of this dialog changed ships. */
    function closeResult() {
        krtModal.close(modal);
        lastFile = null;
        if (shipsChanged) {
            shipsChanged = false;
            onShipsChanged();
        }
    }

    /**
     * Shows the upload failure toast with an optional detail.
     *
     * @param {string} detail the failure detail, empty for none
     */
    function showFailure(detail) {
        showFrontendErrorToast(
            /** @type {string} */ (button.getAttribute('data-error-failed')) +
                (detail ? ` (${detail})` : ''),
        );
    }

    /**
     * Uploads a ship export (JSON or Hangar Extension CSV) with the member's choices and shows the
     * result dialog.
     *
     * @param {File} file the chosen file
     * @param {ApiDto<'HangarImportChoicesDto'> | null} choices the choices, null on a first import
     * @param {HTMLButtonElement | HTMLElement} submitter the control that started the upload
     * @returns {Promise<void>} settles when the upload is done
     */
    function upload(file, choices, submitter) {
        const formData = new FormData();
        formData.append('file', file);
        if (choices) {
            formData.append(
                'choices',
                new Blob([JSON.stringify(choices)], { type: 'application/json' }),
            );
        }
        submitter.setAttribute('aria-busy', 'true');
        return krtFetch
            .submitForm({
                url: '/hangar/import/ships',
                method: 'POST',
                formData,
                submitter,
                toast: false,
                onSuccess(data) {
                    lastFile = file;
                    showResult(data);
                },
                onError(status, body) {
                    showFailure(body && body.detail ? body.detail : String(status));
                    return true;
                },
                onNetworkError() {
                    showFailure('');
                    return true;
                },
            })
            .then(() => {
                submitter.removeAttribute('aria-busy');
            });
    }

    button.addEventListener('click', () => {
        krtModal.open(start);
    });
    chooseBtn.addEventListener('click', () => {
        input.click();
    });
    input.addEventListener('change', () => {
        const file = input.files && input.files[0];
        if (!file) return;
        krtModal.close(start);
        const maxBytes = Number(button.getAttribute('data-max-bytes'));
        if (maxBytes > 0 && file.size > maxBytes) {
            showFrontendErrorToast(
                /** @type {string} */ (button.getAttribute('data-error-toolarge')),
            );
            input.value = '';
            return;
        }
        upload(file, null, button).then(() => {
            input.value = '';
        });
    });
    apply.addEventListener('click', () => {
        const choices = selectedChoices();
        const owned = importAsOwned();
        if (!lastFile || (choices.length === 0 && owned.length === 0)) return;
        upload(lastFile, { choices, importAsOwned: owned }, apply);
    });
    [resultElement('import-result-close'), resultElement('import-result-close-x')].forEach(
        (btn) => {
            btn.addEventListener('click', closeResult);
        },
    );
    window.addEventListener('click', (e) => {
        if (e.target === modal) {
            closeResult();
        }
    });
}
