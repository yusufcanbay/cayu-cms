import { configureStore } from '../libs/redux-toolkit.esm.js';
import audit from '../domains/audit/entity/AuditSlice.js';

/**
 * The shared state of the admin: one slice per domain (domains/<name>/entity/). Only what several elements need or
 * what should stay when the page changes lives here — an open dialog or a text being typed stays in its element.
 */
const store = configureStore({
    reducer: {
        audit,
    },
});

export default store;
