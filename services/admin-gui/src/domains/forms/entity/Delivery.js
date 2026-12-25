import { WEBHOOK_AUTH } from '../../../shared/contracts.js';

/** How the answers go: by mail, or as signed JSON to an endpoint. */
export const DELIVERY_KINDS = ['mail', 'webhook'];
const [MAIL, WEBHOOK] = DELIVERY_KINDS;

/** What goes to the server of a sign-in: the secret only when typed (empty keeps the saved one). */
export function authBody(auth) {
    if (!auth || auth.kind === WEBHOOK_AUTH.NONE) {
        return { kind: WEBHOOK_AUTH.NONE };
    }
    return { kind: auth.kind, headerName: auth.headerName || null, username: auth.username || null, secret: auth.secret || null };
}

/** The sign-in as saved — the secret field empty (it is never shown). */
export const savedAuth = (saved) => ({ ...saved?.auth, secret: '' });

/** The way a form or target delivers now: with an endpoint saved by webhook, else by mail. */
export const kindOf = (webhookUrl) => (webhookUrl ? WEBHOOK : MAIL);

/** The draft of where the answers of the form go, from what is saved. */
export const deliveryDraft = (saved) => ({ kind: kindOf(saved.webhookUrl), url: saved.webhookUrl ?? '', auth: savedAuth(saved) });

/** What is sent to save the delivery: the endpoint only for webhook. */
export function deliveryBody(draft) {
    return { webhookUrl: draft.kind === WEBHOOK ? draft.url.trim() : null, auth: authBody(draft.auth) };
}

/** Whether the endpoint or its sign-in differ from what is saved (by mail there is nothing to apply). */
export function deliveryChanged(draft, saved) {
    if (draft.kind !== WEBHOOK) {
        return false;
    }
    return draft.url.trim() !== (saved.webhookUrl ?? '') || JSON.stringify(authBody(draft.auth)) !== JSON.stringify(authBody(savedAuth(saved)));
}

/** The draft of a target (null: a new one, all empty). */
export const targetDraft = (target) => ({ name: target?.name ?? '', recipientEmail: target?.recipientEmail ?? '',
    webhookUrl: target?.webhookUrl ?? '', kind: kindOf(target?.webhookUrl), auth: savedAuth(target) });

/** What is sent to save a target: the endpoint and its sign-in only for webhook. */
export function targetBody(draft) {
    const webhook = draft.kind === WEBHOOK;
    return { name: draft.name.trim(), recipientEmail: draft.recipientEmail.trim(), webhookUrl: webhook ? draft.webhookUrl.trim() : null,
        auth: webhook ? authBody(draft.auth) : { kind: WEBHOOK_AUTH.NONE } };
}

/** Whether an endpoint or a target is typed that is not saved yet (deliveryState, targetsState: their slices). */
export function hasUnsavedDelivery(deliveryState, targetsState) {
    const { draft, saved } = deliveryState;
    const targets = Object.entries(targetsState.drafts);
    return Boolean(draft && deliveryChanged(draft, saved)) || targets.some(([key, typed]) => targetChanged(typed, targetsState.entities[key]));
}

/** Whether a target's draft differs from what is saved. */
export const targetChanged = (draft, target) => JSON.stringify(targetBody(draft)) !== JSON.stringify(targetBody(targetDraft(target)));
