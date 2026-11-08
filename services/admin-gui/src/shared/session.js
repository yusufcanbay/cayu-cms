import { ROLE } from './contracts.js';

/*
 * The signed-in person (from /api/auth/me) — for showing only what the role may do.
 * The backend checks every request itself; this only hides what would be refused anyway.
 */
let current = null;
/* What the server says before sign-in (/api/auth/status): its name for the admin, days an invitation holds. */
let status = { productName: 'CaYu CMS', inviteDays: 7 };

export const setMe = (me) => { current = me; };
export const me = () => current;
export const isAdmin = () => current?.role === ROLE.ADMIN;
export const setStatus = (found) => { status = { ...status, ...found }; };
/** The name the admin shows (neutral on a demo, set on the server: CAYU_PRODUCT_NAME). */
export const productName = () => status.productName;
export const inviteDays = () => status.inviteDays;
