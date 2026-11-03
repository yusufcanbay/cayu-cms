import { html } from '../../../libs/lit-html.js';
import { get } from '../../../App.js';
import { openDialog } from '../../../shared/components/Dialog.js';
import { confirmDialog } from '../../../shared/components/ConfirmDialog.js';
import { errorBanner } from '../../../shared/components/PageParts.js';
import { errorText } from '../../../shared/utils/errorText.js';
import { loadPasskeysOf, removePasskeyOf } from '../../auth/control/AuthControl.js';
import { deviceTable } from '../../auth/boundary/DeviceTable.js';

/**
 * The devices of a person, for admins: remove a lost one. Resolves true when something was removed.
 */
export function devicesDialog(user) {
    return openDialog(({ close, draw }) => {
        let devices = null;
        let error = null;
        let changed = false;
        const load = async () => {
            try {
                devices = await loadPasskeysOf(user.id);
            } catch (err) {
                error = errorText(err);
            }
            draw();
        };
        const removeDevice = async (device) => {
            if (!await confirmDialog({ title: get('account.removeTitle'), text: get('account.removeText'),
                confirmLabel: get('account.remove'), danger: true })) {
                return;
            }
            try {
                await removePasskeyOf(user.id, device.id);
                changed = true;
                error = null;
                await load();
            } catch (err) {
                error = errorText(err);
                draw();
            }
        };
        load();
        return {
            view: () => html`
                <div class="pf-dialog-scrim" @click="${(event) => { if (event.target === event.currentTarget) { close(changed); } }}">
                    <div class="pf-dialog cayu-devices-dialog" role="dialog" aria-modal="true" aria-labelledby="cayu-devices-title">
                        <h2 class="pf-dialog__title" id="cayu-devices-title">${get('users.devicesOf', { name: user.name })}</h2>
                        <p class="pf-dialog__text">${get('users.devicesHint')}</p>
                        ${errorBanner(error)}
                        ${devices === null ? html`<div class="pf-spinner" role="status" aria-label="${get('common.loading')}"></div>`
                            : devices.length === 0 ? html`<p class="pf-hint">${get('users.noDevices')}</p>`
                            : deviceTable(devices, 'cayu-devices-caption', get('users.devicesOf', { name: user.name }), removeDevice)}
                        <div class="pf-dialog__actions">
                            <button class="pf-btn pf-btn--filled" data-close @click="${() => close(changed)}">${get('common.close')}</button>
                        </div>
                    </div>
                </div>`,
            focus: '[data-close]',
        };
    }, { escapeResult: false });
}
