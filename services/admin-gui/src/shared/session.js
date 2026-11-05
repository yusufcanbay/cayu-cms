import { ROLE } from './contracts.js';

/*
 * The signed-in person (from /api/auth/me) — for showing only what the role may do.
 * The backend checks every request itself; this only hides what would be refused anyway.
 */
let current = null;

export const setMe = (me) => { current = me; };
export const me = () => current;
export const isAdmin = () => current?.role === ROLE.ADMIN;
