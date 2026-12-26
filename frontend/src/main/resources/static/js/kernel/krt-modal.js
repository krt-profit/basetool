import { giveFocusBack } from '/js/kernel/focus-return.js';

/** Focus to restore on close, per dialog. */
/** @type {WeakMap<HTMLElement, Element | null>} */
const returnFocus = new WeakMap();

/**
 * The number of a dialog's last showing; a higher one lies above a lower one.
 *
 * @type {WeakMap<Element, number>}
 */
const shownAs = new WeakMap();

let showings = 0;

/**
 * Whether an Enter or Escape held down since a dialog opened or closed is still to be ignored. Its
 * repeats would answer the dialog, close the one under it or open it again.
 */
let ignoresHeldKey = false;

const FIELDS =
    'input:not([disabled]):not([type="hidden"]), select:not([disabled]), textarea:not([disabled])';

/** The buttons of a dialog's foot that do something, and among them those that delete or reverse. */
const ACTIONS = '.krt-modal-foot .btn:not(.btn-ghost)';
const DELETIONS = '.krt-modal-foot .btn-danger';

/** The overlays appended to a dialog's layer that outlive it: the toasts and the maintenance banner. */
const LAYERED = ':scope > .notification-toast, :scope > .krt-maintenance-banner';

/**
 * Moves the layered overlays into the topmost dialog, else into the body, because what lies under a
 * modal dialog is neither read out nor in reach.
 *
 * @param {HTMLElement} from the closed dialog, or the layer a new dialog covers
 */
function liftLayered(from) {
    const root = layerRoot();
    if (root !== from) from.querySelectorAll(LAYERED).forEach((overlay) => root.append(overlay));
}

/**
 * Resolves an overlay reference: the element itself or its id.
 *
 * @param {Element | string | null | undefined} ref the overlay or its id
 * @returns {HTMLElement | null} the overlay, or null when nothing matches
 */
function resolve(ref) {
    if (!ref) {
        return null;
    }
    const el = typeof ref === 'string' ? document.getElementById(ref) : ref;
    return el instanceof HTMLElement ? el : null;
}

/**
 * Whether an overlay is currently shown, however it was opened.
 *
 * @param {Element | string | null | undefined} ref the overlay or its id
 * @returns {boolean} true while the overlay is displayed
 */
function isOpen(ref) {
    const overlay = resolve(ref);
    return !!overlay && window.getComputedStyle(overlay).display !== 'none';
}

/**
 * Every overlay currently shown, in document order.
 *
 * @returns {HTMLElement[]} the open overlays
 */
function openOverlays() {
    const overlays = Array.from(document.querySelectorAll('.krt-modal-overlay')).filter(
        /**
         * @param {Element} o a candidate
         * @returns {o is HTMLElement} whether it is an HTML element
         */
        (o) => o instanceof HTMLElement,
    );
    return overlays.filter((o) => isOpen(o));
}

/**
 * The topmost open overlay: the last one opened as a modal dialog, else the last shown in
 * document order.
 *
 * @returns {HTMLElement | null} the topmost open overlay
 */
function topmost() {
    const open = openOverlays();
    const modal = open
        .filter((o) => o.matches(':modal'))
        .sort((a, b) => (shownAs.get(a) ?? 0) - (shownAs.get(b) ?? 0));
    const pool = modal.length ? modal : open;
    return pool.length ? pool[pool.length - 1] : null;
}

/**
 * Puts a dialog into the top layer, above every other one, together with the layered overlays.
 *
 * @param {HTMLDialogElement} dialog the overlay dialog
 */
function showOnTop(dialog) {
    const covered = layerRoot();
    try {
        dialog.showModal();
    } catch (_notModal) {
        return;
    }
    showings += 1;
    shownAs.set(dialog, showings);
    liftLayered(covered);
}

/**
 * Tells that a dialog is about to close, while it still holds the focus and lies in the top layer.
 *
 * @param {HTMLElement} dialog the dialog
 */
function announceClosing(dialog) {
    ignoresHeldKey = true;
    dialog.dispatchEvent(new CustomEvent('krt:modal-closing'));
}

/**
 * The cancel button of a dialog that only asks: it offers an action and has no field to fill in, or
 * the action deletes or reverses something and no required field is empty.
 *
 * @param {HTMLElement} overlay the dialog
 * @param {boolean} hasField whether it shows a field
 * @returns {Element | null} the cancel button, or null when the dialog is filled in or only closes
 */
function cancelOfQuestion(overlay, hasField) {
    const required = overlay.querySelectorAll('[required]:not([disabled])');
    const isUnfilled = Array.from(required).some(
        (field) => !(/** @type {HTMLInputElement} */ (field).value),
    );
    const asks = hasField
        ? !isUnfilled && overlay.querySelector(DELETIONS)
        : overlay.querySelector(ACTIONS);
    return asks ? overlay.querySelector('.krt-modal-foot .btn-ghost') : null;
}

/**
 * Describes a dialog by its text while it opens on a button of its foot, because a screen reader
 * does not read the text above that button out by itself.
 *
 * @param {HTMLElement} overlay the dialog
 * @param {boolean} isOnFoot whether the focus goes to a button of the foot
 */
function describeByText(overlay, isOnFoot) {
    const body = overlay.querySelector('.krt-modal-body');
    if (!body) return;
    body.id ||= `${overlay.id}-body`;
    if (isOnFoot) {
        overlay.setAttribute('aria-describedby', body.id);
    } else if (overlay.getAttribute('aria-describedby') === body.id) {
        overlay.removeAttribute('aria-describedby');
    }
}

/**
 * Moves focus into an overlay that just opened: an explicit target, else the `[autofocus]`
 * element, else the cancel button of a dialog that only asks, else the first visible field, else
 * the frame itself (made focusable for it).
 *
 * @param {HTMLElement} overlay the overlay
 * @param {Element | null | undefined} explicit the element the caller wants focused, if any
 */
function focusInside(overlay, explicit) {
    const auto = overlay.querySelector('[autofocus]');
    const fields = Array.from(overlay.querySelectorAll(FIELDS)).filter(
        (el) => el instanceof HTMLElement && el.getClientRects().length > 0,
    );
    const target =
        (explicit instanceof HTMLElement && explicit) ||
        (auto instanceof HTMLElement && auto) ||
        cancelOfQuestion(overlay, fields.length > 0) ||
        fields[0] ||
        overlay.querySelector('.krt-modal');
    if (target instanceof HTMLElement) {
        if (target.classList.contains('krt-modal') && !target.hasAttribute('tabindex')) {
            target.setAttribute('tabindex', '-1');
        }
        describeByText(overlay, !!target.closest('.krt-modal-foot'));
        target.focus({ preventScroll: true });
    }
}

/**
 * Opens an overlay: class state, top layer and focus.
 *
 * @param {Element | string | null | undefined} ref the overlay or its id
 * @param {{ focus?: Element | null }} [options] `focus` names the element to focus instead of
 *     the default (see `focusInside`)
 * @returns {HTMLElement | null} the overlay, or null when nothing matched
 */
function open(ref, options) {
    const overlay = resolve(ref);
    if (!overlay) {
        return null;
    }
    ignoresHeldKey = true;
    if (!returnFocus.has(overlay) || !isOpen(overlay)) {
        returnFocus.set(overlay, document.activeElement);
    }
    overlay.style.removeProperty('display');
    overlay.classList.remove('is-hidden');
    overlay.classList.add('is-open');
    if (overlay instanceof HTMLDialogElement && !overlay.open && overlay.isConnected) {
        showOnTop(overlay);
    }
    focusInside(overlay, options ? options.focus : null);
    return overlay;
}

/**
 * Closes an overlay and returns focus to where it was when the overlay opened.
 *
 * @param {Element | string | null | undefined} ref the overlay or its id
 * @returns {HTMLElement | null} the overlay, or null when nothing matched
 */
function close(ref) {
    const overlay = resolve(ref);
    if (!overlay) {
        return null;
    }
    announceClosing(overlay);
    overlay.style.removeProperty('display');
    overlay.classList.remove('is-open');
    overlay.classList.add('is-hidden');
    if (overlay instanceof HTMLDialogElement && overlay.open) {
        overlay.close();
    }
    liftLayered(overlay);
    const back = returnFocus.get(overlay);
    returnFocus.delete(overlay);
    if (!overlay.contains(back ?? null)) giveFocusBack(back);
    return overlay;
}

/**
 * Dismisses an overlay on Escape by clicking its enabled close control, so page close handlers
 * run; an overlay without one is closed directly.
 *
 * @param {HTMLElement} overlay the overlay to dismiss
 */
function dismiss(overlay) {
    const control = overlay.querySelector('.krt-modal-close, [data-modal-dismiss]');
    if (control instanceof HTMLElement && !control.hasAttribute('disabled')) {
        control.click();
    } else {
        close(overlay);
    }
}

/**
 * Where a transient overlay must be appended to be visible and interactive.
 *
 * @returns {HTMLElement} the topmost open modal dialog, else the body
 */
function layerRoot() {
    const top = topmost();
    return top && top.matches(':modal') ? top : document.body;
}

document.addEventListener(
    'keydown',
    (event) => {
        if (event.key !== 'Enter' && event.key !== 'Escape') return;
        ignoresHeldKey &&= event.repeat;
        if (!ignoresHeldKey) return;
        event.preventDefault();
        event.stopPropagation();
    },
    true,
);

document.addEventListener(
    'cancel',
    (event) => {
        const target = event.target;
        if (
            !(target instanceof HTMLDialogElement) ||
            !target.classList.contains('krt-modal-overlay')
        ) {
            return;
        }
        event.preventDefault();
        if (!target.hasAttribute('data-modal-static')) {
            dismiss(target);
        }
    },
    true,
);

document.addEventListener('keydown', (event) => {
    if (event.key !== 'Escape' || event.defaultPrevented) {
        return;
    }
    const top = topmost();
    if (!top || top.matches(':modal') || top.hasAttribute('data-modal-static')) {
        return;
    }
    event.preventDefault();
    dismiss(top);
});

let pressStartedInsideFrame = false;

document.addEventListener(
    'pointerdown',
    (event) => {
        const target = event.target instanceof Element ? event.target : null;
        pressStartedInsideFrame = !!target && !!target.closest('.krt-modal, .krt-confirm-dialog');
    },
    true,
);

document.addEventListener(
    'click',
    (event) => {
        const target = event.target instanceof Element ? event.target : null;
        const startedInside = pressStartedInsideFrame;
        pressStartedInsideFrame = false;
        if (startedInside && target && target.classList.contains('krt-modal-overlay')) {
            event.stopPropagation();
        }
    },
    true,
);

document.addEventListener('click', (event) => {
    const target = event.target instanceof Element ? event.target : null;
    const dismiss = target ? target.closest('[data-modal-dismiss]') : null;
    if (dismiss) {
        close(dismiss.closest('.krt-modal-overlay'));
    }
});

/**
 * Brings a dialog's modal state in line with whether it is displayed, so a hidden dialog never
 * stays in the top layer and leaves the page inert.
 *
 * @param {HTMLDialogElement} dialog the overlay dialog
 */
function sync(dialog) {
    const shown = isOpen(dialog);
    if (shown && !dialog.open && dialog.isConnected) {
        showOnTop(dialog);
    } else if (!shown && dialog.open) {
        announceClosing(dialog);
        dialog.close();
        liftLayered(dialog);
    }
}

new MutationObserver((records) => {
    records.forEach((record) => {
        const target = record.target;
        if (target instanceof HTMLDialogElement && target.classList.contains('krt-modal-overlay')) {
            sync(target);
        }
    });
}).observe(document.documentElement, {
    subtree: true,
    attributes: true,
    attributeFilter: ['style', 'class'],
});

export const krtModal = /** @type {KrtModalApi} */ ({ open, close, isOpen, topmost, layerRoot });

window.krtModal = krtModal;

document.querySelectorAll('dialog.krt-modal-overlay.is-open').forEach((d) => {
    open(d);
});
