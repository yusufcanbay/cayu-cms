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
import '../../../shared/components/SecretCopy.js';
import '../../../shared/components/Accordion/CayuAccordion.js';
import { devicesDialog } from './DevicesDialog.js';
import './AreasDialog.js';
import './MailDialog.js';
import './DateCategoriesDialog.js';
import './SignInWaysSettings.js';
import './OidcSettings.js';
import { mailCell, reviewerCell } from './UserColumns.js';
import { ROLE } from '../../../shared/contracts.js';
import { changeRole, handOverOwner, inviteUser, loadUsers, openAreas, reinviteUser, removeUser, withdrawInvite } from '../control/UsersRequests.js';
import { formatDateTime } from '../../../shared/utils/dates.js';
import { CHOOSABLE_ROLES, areaNames, canHandOverTo, dateCategoriesOpened, dateCategoryNames, inviteDraftChanged, inviteUrl, linkCopied, loginKinds, ownerOfOthers, selectUsers, usersPageOpened } from '../entity/UsersSlice.js';

/**
 * People who may sign in: invite (link valid 7 days, once), new link for another device, their devices (remove a lost
 * one), role, remove. The state lives in the store (entity/UsersSlice.js), the requests in control/UsersRequests.js.
 */
class UsersPage extends BaseElement {
    constructor() {
        super();
        /** Ids of the people whose details are open: kept by person, not by place in the list — that changes when someone is removed. */
        this._opened = new Set();
    }

    extractState(state) {
        return { ...state.users, users: selectUsers(state.users) };
    }

    connectedCallback() {
        super.connectedCallback();
        store.dispatch(usersPageOpened());
        store.dispatch(loadUsers());
    }

    _opening(user, open) {
        if (open) {
            this._opened.add(user.id);
        } else {
            this._opened.delete(user.id);
        }
        this.triggerViewUpdate();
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

    /** The list shows what is saved: refused or cancelled at the passkey, it goes back to the role before. */
    async _changeRole(select, user) {
        const changed = await store.dispatch(changeRole({ user, role: select.value }));
        if (changed.error) {
            select.value = user.role;
        }
    }

    /** The role of a person: chosen in the list — the owner stays admin, shown as text. */
    _role(user) {
        if (user.owner) {
            return html`${get(`users.roles.${user.role}`)} <span class="pf-badge">${get('users.owner')}</span>`;
        }
        return html`
            <select class="pf-input pf-input--select pf-input--small" aria-label="${get('users.roleOf', { name: user.name })}"
                @change="${(event) => this._changeRole(event.target, user)}">
                ${CHOOSABLE_ROLES.map(role => html`<option value="${role}" .selected="${role === user.role}">${get(`users.roles.${role}`)}</option>`)}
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
        const names = areaNames(menu ?? [], user.areas);
        if (menu && !names.length) {
            return get('users.areaGone');
        }
        // menu not loaded or some areas left it: at least how many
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
        const label = this._dateLabel(user, categories);
        return html`<button type="button" class="pf-btn pf-btn--text pf-btn--small" @click="${() => store.dispatch(dateCategoriesOpened(user))}"
            aria-label="${label}, ${get('users.dateCategoriesOf', { name: user.name })}">${label}</button>`;
    }

    _dateLabel(user, categories) {
        if (!user.eventCategories.length) {
            return get('users.allDates');
        }
        const names = dateCategoryNames(categories ?? [], user.eventCategories);
        if (categories && !names.length) {
            return get('users.dateCategoryGone');
        }
        // categories not loaded or some deleted: at least how many
        if (names.length !== user.eventCategories.length) {
            return get('users.dateCategoryCount', { count: user.eventCategories.length });
        }
        return names.join(', ');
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

    /** One person: name, role and how they sign in in the header; what may be changed when opened. */
    _person(user, menu, categories, meIsOwner) {
        return html`
            <cayu-accordion ?open="${this._opened.has(user.id)}" @cayu-open="${() => this._opening(user, true)}"
                @cayu-close="${() => this._opening(user, false)}">
                <span data-accordion-header class="cayu-person__header">
                    <span class="cayu-person__name">${user.name}</span>
                    ${user.me ? html`<span class="pf-badge">${get('users.you')}</span>` : ''}
                    <span class="pf-badge">${get(`users.roles.${user.role}`)}</span>
                    ${user.owner ? html`<span class="pf-badge">${get('users.owner')}</span>` : ''}
                    ${this._loginBadges(user)}
                </span>
                <dl class="cayu-person__facts">
                    <dt>${get('users.role')}</dt><dd>${this._role(user)}</dd>
                    <dt>${get('users.areas')}</dt><dd>${this._areas(user, menu)}</dd>
                    <dt>${get('users.dateCategories')}</dt><dd>${this._dates(user, categories)}</dd>
                    <dt>${get('users.mail')}</dt><dd>${mailCell(user)}</dd>
                    <dt>${get('users.review')}</dt><dd>${reviewerCell(user)}</dd>
                    <dt>${get('users.passkeys')}</dt><dd>${this._logins(user)}</dd>
                </dl>
                <div class="cayu-row-actions cayu-person__actions">${this._actions(user, meIsOwner)}</div>
            </cayu-accordion>`;
    }

    /** How the person signs in, as text for the header (the header is a button: nothing in it to click). */
    _loginBadges(user) {
        const kinds = loginKinds(user);
        return html`
            ${kinds.pending ? html`<span class="pf-badge pf-badge--warning">${get('users.invitePending', { until: formatDateTime(user.inviteUntil) })}</span>` : ''}
            ${kinds.expired ? html`<span class="pf-badge pf-badge--error">${get('users.inviteExpired')}</span>` : ''}
            ${kinds.devices ? html`<span class="pf-badge">${get('users.passkeyCount', { count: user.passkeys })}</span>` : ''}
            ${kinds.password ? html`<span class="pf-badge">${get('users.passwordLogin')}</span>` : ''}
            ${kinds.oidc ? html`<span class="pf-badge">${get('users.oidcLogin')}</span>` : ''}`;
    }

    /** The devices of the person, a button to them (the rest of how they sign in is in the header). */
    _logins(user) {
        if (!loginKinds(user).devices) {
            return get('users.noDevices');
        }
        return html`<button type="button" class="pf-btn pf-btn--text pf-btn--small" @click="${() => this._devices(user)}"
            aria-label="${get('users.devicesLabel', { count: user.passkeys, name: user.name })}">${get('users.passkeyCount', { count: user.passkeys })}</button>`;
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
                        <cayu-secret-copy control-id="cayu-invite-url" .label="${get('users.link')}" .hint="${get('users.linkHint', { days: inviteDays() })}"
                            .value="${url}" .copyLabel="${get('users.copy')}" @copied="${() => store.dispatch(linkCopied())}"></cayu-secret-copy>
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

                <section class="pf-card pf-section" aria-labelledby="cayu-users-list">
                    <h2 class="pf-section__title" id="cayu-users-list">${get('users.people')}</h2>
                    ${loading ? html`<div class="pf-spinner" role="status" aria-label="${get('common.loading')}"></div>` : ''}
                    <div class="cayu-people">
                        ${users.map(user => this._person(user, menu, categories, meIsOwner))}
                    </div>
                </section>

                <!-- its own form, saved on its own (after confirming again) -->
                <cayu-sign-in-ways-settings></cayu-sign-in-ways-settings>
                <cayu-oidc-settings></cayu-oidc-settings>
            </div>
            ${areas ? html`<cayu-areas-dialog></cayu-areas-dialog>` : ''}
            ${mail ? html`<cayu-mail-dialog></cayu-mail-dialog>` : ''}
            ${dateCategories ? html`<cayu-date-categories-dialog></cayu-date-categories-dialog>` : ''}
        `;
    }
}

customElements.define('cayu-users-page', UsersPage);
