import { ROLE } from './contracts.js';
import store from '../store/Store.js';
import { areaLoaded, signedIn, statusLoaded } from '../domains/auth/entity/SessionSlice.js';

/*
 * The signed-in person and the status of the server, kept in the store (domains/auth/entity/SessionSlice.js) — for
 * showing only what the role may do. The backend checks every request itself; this only hides what would be refused anyway.
 */
const session = () => store.getState().session;

export const setMe = (me) => store.dispatch(signedIn(me));
export const me = () => session().me;
export const isAdmin = () => session().me?.role === ROLE.ADMIN;
/** The one who set CaYu up (only they hand it over). */
export const isOwner = () => Boolean(session().me?.owner);
export const setArea = (area) => store.dispatch(areaLoaded(area));
/** Limited to areas (ticket #34): only the pages in them, no posts, no menus or things of the whole website. */
export const isLimited = () => !session().area.whole;
export const setStatus = (found) => store.dispatch(statusLoaded(found));
/** The name the admin shows (neutral on a demo, set on the server: CAYU_PRODUCT_NAME). */
export const productName = () => session().status.productName;
export const inviteDays = () => session().status.inviteDays;
/** Password + code offered — false while signing in works only with a passkey (the server refuses it then anyway). */
export const passwordOffered = () => session().status.passwordSignIn !== false;
/** The name of the login people may sign in with (OIDC, #33) — "" while none is set up. */
export const oidcName = () => session().status.oidc ?? '';
