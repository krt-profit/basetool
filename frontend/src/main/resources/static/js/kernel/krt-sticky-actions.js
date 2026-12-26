/**
 * The sticky form action bars (REQ-UI-027) and the containers that stick one with other bars, whose
 * height the page reserves.
 */
const BARS = '.form-actions--sticky, [data-sticky-actions]';

/** The root property that holds the border-box height of the tallest rendered bar, rounded up. */
const HEIGHT_PROPERTY = '--krt-form-actions-height';

/**
 * Publishes the height of the tallest rendered sticky form action bar as
 * `--krt-form-actions-height` on the root element, so the root's scroll padding (REQ-UI-041) and
 * the live-sync pill keep clear of it. Follows bars that appear, resize, hide or are swapped in,
 * measuring at most once per animation frame.
 */
export function trackStickyActionsHeight() {
    const root = document.documentElement;
    /** @type {Set<HTMLElement>} */
    const observed = new Set();
    let pending = false;
    const sizes = new ResizeObserver(() => schedule());
    const publish = () => {
        pending = false;
        for (const bar of observed) {
            if (!bar.isConnected) {
                sizes.unobserve(bar);
                observed.delete(bar);
            }
        }
        let height = 0;
        for (const bar of document.querySelectorAll(BARS)) {
            if (!(bar instanceof HTMLElement)) continue;
            if (!observed.has(bar)) {
                observed.add(bar);
                sizes.observe(bar, { box: 'border-box' });
            }
            height = Math.max(height, Math.ceil(bar.getBoundingClientRect().height));
        }
        root.style.setProperty(HEIGHT_PROPERTY, `${height}px`);
    };
    const schedule = () => {
        if (pending) return;
        pending = true;
        requestAnimationFrame(publish);
    };
    publish();
    new MutationObserver(schedule).observe(document.body, { childList: true, subtree: true });
}
