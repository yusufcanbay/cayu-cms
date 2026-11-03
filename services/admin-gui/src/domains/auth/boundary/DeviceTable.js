import { html } from '../../../libs/lit-html.js';
import { get } from '../../../App.js';
import { icon } from '../../../shared/icons.js';
import { formatDateTime } from '../../../shared/utils/dates.js';

export const deviceName = (device) => get(`account.kinds.${device.kind}`);

/**
 * The devices (passkeys) of a person as a table; onRemove(device) when a device may go (null = no remove button).
 */
export function deviceTable(devices, captionId, caption, onRemove) {
    return html`
        <div class="pf-table-wrap">
            <table class="pf-table">
                <caption class="pf-visually-hidden" id="${captionId}">${caption}</caption>
                <thead>
                    <tr>
                        <th scope="col">${get('account.device')}</th>
                        <th scope="col">${get('account.created')}</th>
                        <th scope="col">${get('account.lastUsed')}</th>
                        ${onRemove ? html`<th scope="col" class="cayu-table-actions-col"><span class="pf-visually-hidden">${get('pages.col.actions')}</span></th>` : ''}
                    </tr>
                </thead>
                <tbody>
                    ${devices.map(device => html`
                        <tr>
                            <td>${icon('key', 18)} ${deviceName(device)}</td>
                            <td>${formatDateTime(device.createdAt)}</td>
                            <td>${device.lastUsedAt ? formatDateTime(device.lastUsedAt) : get('account.never')}</td>
                            ${onRemove ? html`
                                <td>
                                    <div class="cayu-row-actions">
                                        <button type="button" class="pf-icon-btn pf-icon-btn--danger" @click="${() => onRemove(device)}"
                                            aria-label="${get('account.removeLabel', { device: deviceName(device), date: formatDateTime(device.createdAt) })}">${icon('trash')}</button>
                                    </div>
                                </td>` : ''}
                        </tr>`)}
                </tbody>
            </table>
        </div>`;
}
