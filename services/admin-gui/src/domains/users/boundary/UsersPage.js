import { html } from '../../../libs/lit-html.js';
import BaseElement from '../../../BaseElement.js';
import { get } from '../../../App.js';
import { icon } from '../../../shared/icons.js';
import { inviteDays, isOwner } from '../../../shared/session.js';
import store from '../../../store/Store.js';
import { confirmDialog } from '../../../shared/components/ConfirmDialog.js';
import { errorBanner, pageHeader } from '../../../shared/components/PageParts.js';
import { infoText } from '../../../shared/utils/errorText.js';
import '../../../shared/components/Field/CayuInput.js';
import '../../../shared/components/Field/CayuSelect.js';
import { devicesDialog } from './DevicesDialog.js';
import './AreasDialog.js';
import './MailDialog.js';
import './DateCategoriesDialog.js';
import { mailCell, reviewerCell } from './UserColumns.js';
import { ROLE } from '../../../shared/contracts.js';
import { changeRole, handOverOwner, inviteUser, loadUsers, openAreas, reinviteUser, removeUser, withdrawInvite } from '../control/UsersRequests.js';
import { formatDateTime } from '../../../shared/utils/dates.js';
import { CHOOSABLE_ROLES, areaNames, canHandOverTo, dateCategoriesOpened, dateCategoryNames, inviteDraftChanged, inviteUrl, linkCopied, loginKinds, ownerOfOthers, selectUsers } from '../entity/UsersSlice.js';

/** Columns of the list: name, role, areas, dates, mail address, review, sign-in, actions. */
const COLUMNS = 8;

/**
 * People who may sign in: invite (link valid 7 days, once), new link for another device, their devices (remove a lost
 * one), role, remove. The state lives in the store (entity/UsersSlice.js), the requests in control/UsersRequests.js.
 */
class UsersPage extends BaseElement {
    extractState(state) {
        return { ...state.users, users: selectUsers(state.users) };
    }

    connectedCallback() {
        super.connectedCallback();
        store.dispatch(loadUsers());
    }

    _invite(event) {
        event.preventDefault();
        store.dispatch(inviteUser());
    }

    async _devices(user) {
        await devicesDialog(user);
        store.dispatch(loadUsers());
    }

    async _remove(user) {
        if (!await confirmDialog({ title: get('users.removeTitle'), text: get('users.removeText', { name: user.name }),
            confirmLabel: get('users.remove'), danger: true })) {
            return;
        }
        store.dispatch(removeUser(user));
    }

    async _withdraw(user) {
        if (!await confirmDialog({ title: get('users.withdrawTitle'), text: get('users.withdrawText', { name: user.name }),
            confirmLabel: get('users.withdraw') })) {
            return;
        }
        store.dispatch(withdrawInvite(user));
    }

    async _handOver(user) {
        if (!await confirmDialog({ title: get('users.handOverTitle'), text: get('users.handOverText', { name: user.name }),
            confirmLabel: get('users.handOver') })) {
            return;
        }
        store.dispatch(handOverOwner(user));
    }

    /** The role of a person: chosen in the list — the owner stays admin, shown as text. */
    _role(user) {
        if (user.owner) {
            return html`${get(`users.roles.${user.role}`)} <span class="pf-badge">${get('users.owner')}</span>`;
        }
        return html`
            <select class="pf-input pf-input--select pf-input--small" aria-label="${get('users.roleOf', { name: user.name })}"
                @change="${(event) => store.dispatch(changeRole({ user, role: event.target.value }))}">
                ${CHOOSABLE_ROLES.map(role => html`<option value="${role}" ?selected="${role === user.role}">${get(`users.roles.${role}`)}</option>`)}
            </select>`;
    }

    /** What a person may change (ticket #34): admins the whole website; the editorial team that or the named areas — a button to choose. */
    _areas(user, menu) {
        if (user.role !== ROLE.EDITOR) {
            return get('users.wholeSite');
        }
        const label = this._areaLabel(user, menu);
        return html`<button type="button" class="pf-btn pf-btn--text pf-btn--small" @click="${() => store.dispatch(openAreas(user))}"
            aria-label="${label}, ${get('users.areasOf', { name: user.name })}">${label}</button>`;
    }

    _areaLabel(user, menu) {
        if (!user.areas.length) {
            return get('users.wholeSite');
        }
        const names = areaNames(menu, user.areas);
        // menu not loaded or the areas left it: at least how many
        if (names.length !== user.areas.length) {
            return get('users.areaCount', { count: user.areas.length });
        }
        return names.join(', ');
    }

    /** Which dates a person may change (ticket #32): admins all; the editorial team all or the named categories — a button to choose. */
    _dates(user, categories) {
        if (user.role !== ROLE.EDITOR) {
            return get('users.allDates');
        }
        let label = get('users.allDates');
        if (user.eventCategories.length) {
            const names = dateCategoryNames(categories, user.eventCategories);
            label = names.length === user.eventCategories.length ? names.join(', ') : get('users.dateCategoryCount', { count: user.eventCategories.length });
        }
        return html`<button type="button" class="pf-btn pf-btn--text pf-btn--small" @click="${() => store.dispatch(dateCategoriesOpened(user))}"
            aria-label="${label}, ${get('users.dateCategoriesOf', { name: user.name })}">${label}</button>`;
    }

    /** New link, hand over the owner, remove — what may be done with this person from here. */
    _actions(user, meIsOwner) {
        if (ownerOfOthers(user)) {
            return '';
        }
        return html`
            <button type="button" class="pf-btn pf-btn--text pf-btn--small" @click="${() => store.dispatch(reinviteUser(user))}"
                aria-label="${get('users.newLinkFor', { name: user.name })}">${get('users.newLink')}</button>
            ${user.inviteUntil ? html`
                <button type="button" class="pf-btn pf-btn--text pf-btn--small" @click="${() => this._withdraw(user)}"
                    aria-label="${get('users.withdrawFor', { name: user.name })}">${get('users.withdraw')}</button>` : ''}
            ${canHandOverTo(meIsOwner, user) ? html`
                <button type="button" class="pf-btn pf-btn--text pf-btn--small" @click="${() => this._handOver(user)}"
                    aria-label="${get('users.handOverTo', { name: user.name })}">${get('users.handOver')}</button>` : ''}
            ${user.me || user.owner ? '' : html`
                <button type="button" class="pf-icon-btn pf-icon-btn--danger" @click="${() => this._remove(user)}"
                    aria-label="${get('users.removeLabel', { name: user.name })}">${icon('trash')}</button>`}`;
    }

    async _copy(url) {
        await navigator.clipboard?.writeText(url);
        store.dispatch(linkCopied());
    }

    /** How the person signs in: invitation still open, the devices (a button to them), password + code. */
    _logins(user) {
        const kinds = loginKinds(user);
        return html`
            ${kinds.pending ? html`<span class="pf-badge pf-badge--warning">${get('users.invitePending', { until: formatDateTime(user.inviteUntil) })}</span>` : ''}
            ${kinds.expired ? html`<span class="pf-badge pf-badge--error">${get('users.inviteExpired')}</span>` : ''}
            ${kinds.newLink ? html`<span class="pf-badge">${get('users.newLinkOpen', { until: formatDateTime(user.inviteUntil) })}</span>` : ''}
            ${kinds.devices ? html`<button type="button" class="pf-btn pf-btn--text pf-btn--small" @click="${() => this._devices(user)}"
                aria-label="${get('users.devicesLabel', { count: user.passkeys, name: user.name })}">${get('users.passkeyCount', { count: user.passkeys })}</button>` : ''}
            ${kinds.password ? html`<span class="pf-badge">${get('users.passwordLogin')}</span>` : ''}`;
    }

    view() {
        const { loading, users, draft, link, message, error, areas, menu, mail, categories, dateCategories } = this.state;
        let url = null;
        if (link) {
            url = inviteUrl(location.origin, link.token);
        }
        const roles = CHOOSABLE_ROLES.map(role => ({ value: role, label: get(`users.roles.${role}`) }));
        const meIsOwner = isOwner();
        return html`
            <div class="pf-page pf-page--narrow">
                ${pageHeader(get('users.title'), get('users.subtitle'))}
                <cayu-notice .message="${message ? get(message.key, message.values) : null}"></cayu-notice>
                ${errorBanner(infoText(error))}

                ${link ? html`
                    <section class="pf-card pf-section" aria-labelledby="cayu-invite-link">
                        <h2 class="pf-section__title" id="cayu-invite-link">${get('users.linkFor', { name: link.name })}</h2>
                        <p class="pf-hint">${get('users.linkHint', { days: inviteDays() })}</p>
                        <code class="pf-code cayu-invite__url">${url}</code>
                        <div class="pf-section__actions">
                            <button type="button" class="pf-btn pf-btn--outlined" @click="${() => this._copy(url)}">${icon('copy')} ${get('users.copy')}</button>
                        </div>
                    </section>` : ''}

                <section class="pf-card pf-section" aria-labelledby="cayu-users-invite">
                    <h2 class="pf-section__title" id="cayu-users-invite">${get('users.invite')}</h2>
                    <form class="cayu-users__form" @submit="${(event) => this._invite(event)}">
                        <cayu-input control-id="cayu-user-name" required maxlength="100" autocomplete="off" .label="${get('users.name')}"
                            .value="${draft.name}" @field-change="${(event) => store.dispatch(inviteDraftChanged({ name: event.detail.value }))}"></cayu-input>
                        <cayu-select control-id="cayu-user-role" .label="${get('users.role')}" .value="${draft.role}" .options="${roles}"
                            @field-change="${(event) => store.dispatch(inviteDraftChanged({ role: event.detail.value }))}"></cayu-select>
                        <button type="submit" class="pf-btn pf-btn--filled">${get('users.createInvite')}</button>
                    </form>
                    <p class="pf-hint">${get('users.rolesHint')}</p>
                </section>

                <section class="pf-card pf-table-card" aria-labelledby="cayu-users-list">
                    <div class="pf-table-wrap">
                        <table class="pf-table">
                            <caption class="pf-visually-hidden" id="cayu-users-list">${get('users.title')}</caption>
                            <thead>
                                <tr>
                                    <th scope="col">${get('users.name')}</th>
                                    <th scope="col">${get('users.role')}</th>
                                    <th scope="col">${get('users.areas')}</th>
                                    <th scope="col">${get('users.dateCategories')}</th>
                                    <th scope="col">${get('users.mail')}</th>
                                    <th scope="col">${get('users.review')}</th>
                                    <th scope="col">${get('users.passkeys')}</th>
                                    <th scope="col" class="cayu-table-actions-col"><span class="pf-visually-hidden">${get('pages.col.actions')}</span></th>
                                </tr>
                            </thead>
                            <tbody>
                                ${loading ? html`<tr><td class="pf-table-center" colspan="${COLUMNS}"><div class="pf-spinner" role="status" aria-label="${get('common.loading')}"></div></td></tr>` : ''}
                                ${users.map(user => html`
                                    <tr>
                                        <td>${user.name}${user.me ? html` <span class="pf-badge">${get('users.you')}</span>` : ''}</td>
                                        <td>${this._role(user)}</td>
                                        <td>${this._areas(user, menu)}</td>
                                        <td>${this._dates(user, categories)}</td>
                                        <td>${mailCell(user)}</td>
                                        <td>${reviewerCell(user)}</td>
                                        <td>${this._logins(user)}</td>
                                        <td>
                                            <div class="cayu-row-actions">${this._actions(user, meIsOwner)}</div>
                                        </td>
                                    </tr>`)}
                            </tbody>
                        </table>
                    </div>
                </section>
            </div>
            ${areas ? html`<cayu-areas-dialog></cayu-areas-dialog>` : ''}
            ${mail ? html`<cayu-mail-dialog></cayu-mail-dialog>` : ''}
            ${dateCategories ? html`<cayu-date-categories-dialog></cayu-date-categories-dialog>` : ''}
        `;
    }
}

customElements.define('cayu-users-page', UsersPage);
