import { html } from '../../../libs/lit-html.js';
import BaseElement from '../../../BaseElement.js';
import { get } from '../../../App.js';
import { icon } from '../../../shared/icons.js';
import { errorCode, get as apiGet, post, put, remove } from '../../../shared/services/Action.js';
import { confirmDialog } from '../../../shared/components/ConfirmDialog.js';

const ROLES = ['ADMIN', 'EDITOR'];

/**
 * People who may sign in: invite (link valid 7 days, once), new link for another device, role, remove.
 */
class UsersPage extends BaseElement {
    constructor() {
        super();
        this.state = { loading: true, users: [], link: null, message: null, error: null };
    }

    connectedCallback() {
        super.connectedCallback();
        this._load();
    }

    _set(changes) {
        Object.assign(this.state, changes);
        this.triggerViewUpdate();
    }

    async _load() {
        const users = (await apiGet('/api/admin/users')).data;
        this._set({ loading: false, users });
    }

    _linkFor(token, name) {
        return { name, url: `${location.origin}/admin/invite#${token}` };
    }

    async _invite(e) {
        e.preventDefault();
        const form = e.target;
        try {
            const { data } = await post('/api/admin/users', { name: form.elements.name.value.trim(), role: form.elements.role.value });
            form.reset();
            this._set({ link: this._linkFor(data.inviteToken, data.user.name), error: null, message: null });
            await this._load();
        } catch (err) {
            this._set({ error: this._error(err) });
        }
    }

    async _reinvite(user) {
        const { data } = await post(`/api/admin/users/${user.id}/invite`);
        this._set({ link: this._linkFor(data.inviteToken, user.name), error: null, message: null });
    }

    async _changeRole(user, role) {
        try {
            await put(`/api/admin/users/${user.id}`, { name: user.name, role });
            this._set({ message: get('users.roleChanged', { name: user.name }), error: null });
        } catch (err) {
            this._set({ error: this._error(err) });
        }
        await this._load();
    }

    async _remove(user) {
        if (!await confirmDialog({ title: get('users.removeTitle'), text: get('users.removeText', { name: user.name }),
            confirmLabel: get('users.remove'), danger: true })) {
            return;
        }
        try {
            await remove(`/api/admin/users/${user.id}`);
            this._set({ message: get('users.removed', { name: user.name }), error: null, link: null });
            await this._load();
        } catch (err) {
            this._set({ error: this._error(err) });
        }
    }

    async _copy() {
        await navigator.clipboard?.writeText(this.state.link.url);
        this._set({ message: get('users.copied') });
    }

    _error(err) {
        const code = errorCode(err);
        const text = code ? get(`errors.${code}`) : get('errors.generic');
        return text.startsWith('[') ? get('errors.generic') : text;
    }

    view() {
        const { loading, users, link, message, error } = this.state;
        return html`
            <div class="pf-page pf-page--narrow">
                <div class="pf-page__header">
                    <div class="pf-page__heading">
                        <h1 class="pf-page__title">${get('users.title')}</h1>
                        <p class="pf-page__subtitle">${get('users.subtitle')}</p>
                    </div>
                </div>
                <div aria-live="polite">${message ? html`<div class="pf-banner pf-banner--success">${message}</div>` : ''}</div>
                ${error ? html`<div class="pf-banner pf-banner--error" role="alert">${error}</div>` : ''}

                ${link ? html`
                    <section class="pf-card pf-section" aria-labelledby="cayu-invite-link">
                        <h2 class="pf-section__title" id="cayu-invite-link">${get('users.linkFor', { name: link.name })}</h2>
                        <p class="pf-section__subtitle">${get('users.linkHint')}</p>
                        <code class="pf-code cayu-invite__url">${link.url}</code>
                        <div class="pf-section__actions">
                            <button type="button" class="pf-btn pf-btn--outlined" @click="${() => this._copy()}">${icon('copy')} ${get('users.copy')}</button>
                        </div>
                    </section>` : ''}

                <section class="pf-card pf-section" aria-labelledby="cayu-users-invite">
                    <h2 class="pf-section__title" id="cayu-users-invite">${get('users.invite')}</h2>
                    <form class="cayu-users__form" @submit="${(e) => this._invite(e)}">
                        <div class="pf-field">
                            <label class="pf-field__label" for="cayu-user-name">${get('users.name')}</label>
                            <input class="pf-input" id="cayu-user-name" name="name" required maxlength="100" autocomplete="off">
                        </div>
                        <div class="pf-field">
                            <label class="pf-field__label" for="cayu-user-role">${get('users.role')}</label>
                            <select class="pf-input pf-input--select" id="cayu-user-role" name="role">
                                ${ROLES.map(role => html`<option value="${role}" ?selected="${role === 'EDITOR'}">${get(`users.roles.${role}`)}</option>`)}
                            </select>
                        </div>
                        <button type="submit" class="pf-btn pf-btn--filled">${get('users.createInvite')}</button>
                    </form>
                    <p class="pf-field__hint">${get('users.rolesHint')}</p>
                </section>

                <section class="pf-card pf-table-card" aria-labelledby="cayu-users-list">
                    <div class="pf-table-wrap">
                        <table class="pf-table">
                            <caption class="pf-visually-hidden" id="cayu-users-list">${get('users.title')}</caption>
                            <thead>
                                <tr>
                                    <th scope="col">${get('users.name')}</th>
                                    <th scope="col">${get('users.role')}</th>
                                    <th scope="col">${get('users.passkeys')}</th>
                                    <th scope="col" class="cayu-table-actions-col"><span class="pf-visually-hidden">${get('pages.col.actions')}</span></th>
                                </tr>
                            </thead>
                            <tbody>
                                ${loading ? html`<tr><td class="pf-table-center" colspan="4"><div class="pf-spinner" role="status" aria-label="${get('common.loading')}"></div></td></tr>` : ''}
                                ${users.map(user => html`
                                    <tr>
                                        <td>${user.name}${user.me ? html` <span class="pf-badge">${get('users.you')}</span>` : ''}</td>
                                        <td>
                                            <select class="pf-input pf-input--select pf-input--small" aria-label="${get('users.roleOf', { name: user.name })}"
                                                @change="${(e) => this._changeRole(user, e.target.value)}">
                                                ${ROLES.map(role => html`<option value="${role}" ?selected="${role === user.role}">${get(`users.roles.${role}`)}</option>`)}
                                            </select>
                                        </td>
                                        <td>${user.passkeys === 0
                                            ? html`<span class="pf-badge pf-badge--warning">${get('users.invitePending')}</span>`
                                            : get('users.passkeyCount', { count: user.passkeys })}</td>
                                        <td>
                                            <div class="cayu-row-actions">
                                                <button type="button" class="pf-btn pf-btn--text pf-btn--small" @click="${() => this._reinvite(user)}"
                                                    aria-label="${get('users.newLinkFor', { name: user.name })}">${get('users.newLink')}</button>
                                                ${user.me ? '' : html`
                                                    <button type="button" class="pf-icon-btn pf-icon-btn--danger" @click="${() => this._remove(user)}"
                                                        aria-label="${get('users.removeLabel', { name: user.name })}">${icon('trash')}</button>`}
                                            </div>
                                        </td>
                                    </tr>`)}
                            </tbody>
                        </table>
                    </div>
                </section>
            </div>
        `;
    }
}

customElements.define('cayu-users-page', UsersPage);
