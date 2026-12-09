import { html } from '../../libs/lit-html.js';
import { icon } from '../icons.js';

/** Size of the arrow beside the title of a fold. */
const ARROW_SIZE = 20;

/**
 * The arrow at the start of every fold (details/summary): points down while closed, up when open — so one sees at once that it opens.
 * Hidden from screen readers: the browser already says "collapsed" / "expanded".
 */
export const foldArrow = () => html`<span class="pf-fold__arrow" aria-hidden="true">${icon('chevron-down', ARROW_SIZE)}</span>`;
