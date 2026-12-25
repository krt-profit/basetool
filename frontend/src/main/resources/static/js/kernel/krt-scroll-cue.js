/** The rows that scroll sideways and fade at a clipped edge: tab strips and the map's filter chips. */
const ROWS = '.tab-nav, .map-top__row--chips';

/**
 * Sets `is-clipped-start` and `is-clipped-end` on a row from its scroll position, so the stylesheet
 * fades exactly the edges behind which parts of it are hidden.
 *
 * @param {HTMLElement} row the row
 */
function markClippedEdges(row) {
    const max = row.scrollWidth - row.clientWidth;
    const left = Math.abs(row.scrollLeft);
    row.classList.toggle('is-clipped-start', max > 1 && left > 1);
    row.classList.toggle('is-clipped-end', max > 1 && left < max - 1);
}

/**
 * Keeps the clipped-edge marks of every such row current across scrolling, resizes and parts that
 * come and go, for the rows of the page and those a fragment swap brings in.
 */
export function initScrollCues() {
    /** @type {WeakSet<HTMLElement>} */
    const followed = new WeakSet();
    const sizes = new ResizeObserver((entries) => {
        for (const { target } of entries) {
            const row = target.closest(ROWS);
            if (row instanceof HTMLElement) markClippedEdges(row);
        }
    });
    const parts = new MutationObserver((changes) => {
        for (const { target, removedNodes, addedNodes } of changes) {
            for (const part of removedNodes) if (part instanceof Element) sizes.unobserve(part);
            for (const part of addedNodes) if (part instanceof Element) sizes.observe(part);
            if (target instanceof HTMLElement) markClippedEdges(target);
        }
    });

    /** @param {ParentNode} root the document, or a container whose content was just swapped */
    function follow(root) {
        for (const row of root.querySelectorAll(ROWS)) {
            if (!(row instanceof HTMLElement) || followed.has(row)) continue;
            followed.add(row);
            row.addEventListener('scroll', () => markClippedEdges(row), { passive: true });
            sizes.observe(row);
            parts.observe(row, { childList: true });
            for (const part of row.children) sizes.observe(part);
            markClippedEdges(row);
        }
    }

    follow(document);
    document.addEventListener('krt:swapped', (event) => {
        const container = event.detail.container;
        if (container) follow(container);
    });
}
