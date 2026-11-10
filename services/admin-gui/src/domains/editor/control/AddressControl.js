import { get, post, put, remove } from '../../../shared/services/Action.js';

/*
 * The addresses of the website: typed once, shown by every contact box that names one (or the main one, the first) — a
 * change applies at once wherever it is shown.
 */
export const loadAddresses = ()               => get('/api/admin/addresses').then(response => response.data);
export const createAddress = (address)        => post('/api/admin/addresses', address).then(response => response.data);
export const saveAddress   = (id, address)    => put(`/api/admin/addresses/${id}`, address).then(response => response.data);
export const deleteAddress = (id)             => remove(`/api/admin/addresses/${id}`);
