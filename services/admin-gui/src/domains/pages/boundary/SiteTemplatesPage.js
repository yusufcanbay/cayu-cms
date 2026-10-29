import { html } from '../../../libs/lit-html.js';
import BaseElement from '../../../BaseElement.js';
import { get } from '../../../App.js';
import { errorCode } from '../../../shared/services/Action.js';
import { confirmDialog } from '../../../shared/components/ConfirmDialog.js';
import { icon } from '../../../shared/icons.js';
import { Router } from '../../../libs/vaadin-router.js';
import { formatDateTime } from '../../../shared/utils/dates.js';
import './WordPressImportDialog.js';
import { deleteSiteTemplate, loadSiteTemplates, openSiteTemplate, saveSiteTemplate, siteTemplateDownloadUrl, uploadSiteTemplate, siteTemplateName, siteTemplateText, updateSiteTemplate } from '../control/PageControl.js';

/**
 * The collection of website templates: those that come with CaYu and the own ones — each to look at as a whole website
 * before it is chosen. The website as it is now can be kept as a template of its own (e.g. to show it to the next
 * customer); a website that belongs to one of them (saved as it or made from it) can bring it up to date instead.
 * Admins only.
 */
class SiteTemplatesPage extends BaseElement {
    constructor() {
        super();
        this.state = { loading: true, templates: [], empty: true, current: null, form: { name: '', description: '' }, saving: false,
            upload: null, uploading: false, importing: false,
            message: null, error: null };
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
        try {
            const { available, templates, current } = await loadSiteTemplates();
            const own = templates.find(template => template.key === current) ?? null;
            // the template the website belongs to: its name and description to start from
            const form = own && !this.state.form.name ? { name: own.name, description: own.description ?? '' } : this.state.form;
            this._set({ loading: false, templates, empty: available, current: own, form });
        } catch {
            this._set({ loading: false, error: get('errors.load') });
        }
    }

    /** {@code asNew}: one more template; otherwise the one the website belongs to is brought up to date. */
    async _save(e, asNew) {
        e.preventDefault();
        const { form, current } = this.state;
        const update = current && !asNew;
        if (update && !await confirmDialog({
            title: get('siteTemplates.collection.updateTitle'),
            text: get('siteTemplates.collection.updateText', { name: current.name }),
            confirmLabel: get('siteTemplates.collection.update', { name: current.name }),
        })) {
            return;
        }
        const template = { name: form.name.trim(), description: form.description.trim() };
        this._set({ saving: true, message: null, error: null });
        try {
            const saved = update ? await updateSiteTemplate(current.key, template) : await saveSiteTemplate(template);
            const done = update ? 'siteTemplates.collection.updated' : 'siteTemplates.collection.saved';
            this._set({ saving: false, message: get(done, { name: saved.name }) });
            await this._load();
        } catch (err) {
            const code = errorCode(err);
            this._set({ saving: false, error: get(code ? `errors.${code}` : 'errors.generic') });
        }
    }

    /**
     * The website becomes the template, to work on it. The website as it is is kept first: in its own template, or as a
     * new one — the question says which.
     */
    async _open(template) {
        const { current, empty } = this.state;
        const name = siteTemplateName(template, get);
        const backupName = get('siteTemplates.collection.backupName', { date: formatDateTime(new Date().toISOString()) });
        const kept = empty ? 'siteTemplates.collection.openEmpty'
            : current ? 'siteTemplates.collection.openKeepsCurrent' : 'siteTemplates.collection.openKeepsNew';
        const confirmed = await confirmDialog({
            title: get('siteTemplates.collection.openTitle', { name }),
            text: get(kept, { name, current: current?.name, backup: backupName }),
            confirmLabel: get('siteTemplates.collection.open'),
        });
        if (!confirmed) {
            return;
        }
        this._set({ saving: true, message: null, error: null });
        try {
            await openSiteTemplate(template.key, backupName);
            Router.go('/admin/pages');
        } catch (err) {
            const code = errorCode(err);
            this._set({ saving: false, error: get(code ? `errors.${code}` : 'errors.generic') });
        }
    }

    async _upload(e) {
        e.preventDefault();
        const { upload } = this.state;
        this._set({ uploading: true, message: null, error: null });
        try {
            const uploaded = await uploadSiteTemplate(upload);
            e.target.reset();
            this._set({ uploading: false, upload: null, message: get('siteTemplates.collection.uploaded', { name: uploaded.name }) });
            await this._load();
        } catch (err) {
            const code = errorCode(err);
            this._set({ uploading: false, error: get(code ? `errors.${code}` : 'errors.generic') });
        }
    }

    /** Bring in from elsewhere: a template as ZIP (into the collection), a WordPress website (into this website). */
    _uploads() {
        const { upload, uploading } = this.state;
        return html`
            <section class="pf-card pf-section cayu-site-templates__save" aria-labelledby="cayu-stp-upload">
                <h2 class="pf-section__title" id="cayu-stp-upload">${get('siteTemplates.collection.uploadTitle')}</h2>
                <form class="cayu-site-templates__upload" @submit="${(e) => this._upload(e)}">
                    <div class="pf-field">
                        <label class="pf-field__label" for="cayu-stp-zip">${get('siteTemplates.collection.uploadFile')}</label>
                        <span class="pf-field__hint" id="cayu-stp-zip-hint">${get('siteTemplates.collection.uploadHint')}</span>
                        <input class="pf-input" id="cayu-stp-zip" type="file" accept=".zip,application/zip" required
                            aria-describedby="cayu-stp-zip-hint" @change="${(e) => this._set({ upload: e.target.files[0] ?? null })}">
                    </div>
                    <div class="pf-section__actions">
                        <button type="submit" class="pf-btn pf-btn--filled" ?disabled="${uploading || !upload}">
                            ${icon('upload')} ${get(uploading ? 'siteTemplates.collection.uploading' : 'siteTemplates.collection.upload')}</button>
                    </div>
                </form>
                <div class="cayu-site-templates__wordpress">
                    <h3 class="cayu-site-templates__name">${get('import.title')}</h3>
                    <p class="cayu-site-templates__text">${get('siteTemplates.collection.wordpressHint')}</p>
                    <div class="pf-section__actions">
                        <button type="button" class="pf-btn pf-btn--outlined" @click="${() => this._set({ importing: true, message: null })}">
                            ${icon('upload')} ${get('import.button')}</button>
                    </div>
                </div>
            </section>`;
    }

    async _delete(template) {
        const name = siteTemplateName(template, get);
        const confirmed = await confirmDialog({
            title: get('siteTemplates.collection.deleteTitle'),
            text: get('siteTemplates.collection.deleteText', { name }),
            confirmLabel: get('siteTemplates.collection.delete'),
            danger: true,
        });
        if (!confirmed) {
            return;
        }
        try {
            await deleteSiteTemplate(template.key);
            this._set({ message: get('siteTemplates.collection.deleted', { name }), error: null });
            await this._load();
        } catch {
            this._set({ error: get('errors.generic') });
        }
    }

    _saveForm() {
        const { form, saving, empty, current } = this.state;
        return html`
            <form class="pf-card pf-section cayu-site-templates__save" aria-labelledby="cayu-stp-save" @submit="${(e) => this._save(e, false)}">
                <h2 class="pf-section__title" id="cayu-stp-save">${get('siteTemplates.collection.saveTitle')}</h2>
                <p class="pf-section__subtitle">${get(empty ? 'siteTemplates.collection.saveEmpty' : 'siteTemplates.collection.saveHint')}</p>
                ${current && !empty ? html`<p class="cayu-site-templates__current">${get('siteTemplates.collection.belongsTo', { name: current.name })}</p>` : ''}
                ${empty ? '' : html`
                    <div class="pf-field">
                        <label class="pf-field__label" for="cayu-stp-name">${get('siteTemplates.collection.name')}</label>
                        <span class="pf-field__hint" id="cayu-stp-name-hint">${get('siteTemplates.collection.nameHint')}</span>
                        <input class="pf-input" id="cayu-stp-name" type="text" required maxlength="80" autocomplete="off"
                            aria-describedby="cayu-stp-name-hint" .value="${form.name}" @input="${(e) => { form.name = e.target.value; }}">
                    </div>
                    <div class="pf-field">
                        <label class="pf-field__label" for="cayu-stp-description">${get('siteTemplates.collection.description')}</label>
                        <textarea class="pf-input pf-input--textarea" id="cayu-stp-description" rows="4" maxlength="300"
                            .value="${form.description}" @input="${(e) => { form.description = e.target.value; }}"></textarea>
                    </div>
                    <div class="pf-section__actions">
                        ${current ? html`
                            <button type="button" class="pf-btn pf-btn--outlined" ?disabled="${saving}"
                                @click="${(e) => this._save(e, true)}">${get('siteTemplates.collection.saveNew')}</button>
                            <button type="submit" class="pf-btn pf-btn--filled" ?disabled="${saving}">
                                ${get(saving ? 'siteTemplates.collection.saving' : 'siteTemplates.collection.update', { name: current.name })}</button>` : html`
                            <button type="submit" class="pf-btn pf-btn--filled" ?disabled="${saving}">
                                ${get(saving ? 'siteTemplates.collection.saving' : 'siteTemplates.collection.save')}</button>`}
                    </div>`}
            </form>`;
    }

    _tile(template) {
        const name = siteTemplateName(template, get);
        return html`
            <li class="cayu-site-templates__item">
                ${template.photo
                    ? html`<img class="cayu-site-templates__photo" src="/api/admin/site-templates/${template.key}/photo" alt="" loading="lazy">`
                    : html`<div class="cayu-site-templates__photo cayu-site-templates__photo--none" aria-hidden="true">${icon('template', 40)}</div>`}
                <h3 class="cayu-site-templates__name">${name}</h3>
                ${template.own ? html`<span class="cayu-site-templates__own">${get('siteTemplates.collection.own')}</span>` : ''}
                <p class="cayu-site-templates__text">${siteTemplateText(template, get)}</p>
                <div class="cayu-site-templates__actions">
                    <a class="pf-btn pf-btn--outlined" href="/admin/site-templates/${template.key}"
                        aria-label="${get('siteTemplates.collection.viewNamed', { name })}">${get('siteTemplates.collection.view')}</a>
                    <a class="pf-btn pf-btn--text" href="${siteTemplateDownloadUrl(template, get)}" download
                        aria-label="${get('siteTemplates.collection.downloadNamed', { name })}">${get('siteTemplates.collection.download')}</a>
                    <button type="button" class="pf-btn pf-btn--text" ?disabled="${this.state.saving}"
                        aria-label="${get('siteTemplates.collection.openNamed', { name })}"
                        @click="${() => this._open(template)}">${get('siteTemplates.collection.open')}</button>
                    ${template.own ? html`
                        <button type="button" class="pf-btn pf-btn--text" aria-label="${get('siteTemplates.collection.deleteNamed', { name })}"
                            @click="${() => this._delete(template)}">${get('siteTemplates.collection.delete')}</button>` : ''}
                </div>
            </li>`;
    }

    view() {
        const { loading, templates, message, error, importing } = this.state;
        return html`
            <div class="pf-page">
                <div class="pf-page__header">
                    <div class="pf-page__heading">
                        <h1 class="pf-page__title">${get('siteTemplates.collection.title')}</h1>
                        <p class="pf-page__subtitle">${get('siteTemplates.collection.subtitle')}</p>
                    </div>
                </div>
                <div aria-live="polite">
                    <cayu-notice .message="${message}"></cayu-notice>
                </div>
                ${error ? html`<div class="pf-banner pf-banner--error" role="alert">${error}</div>` : ''}
                ${loading ? html`<div class="pf-loading"><div class="pf-spinner" role="status" aria-label="${get('common.loading')}"></div></div>` : html`
                    ${this._saveForm()}
                    <section class="pf-card pf-section" aria-labelledby="cayu-stp-list">
                        <h2 class="pf-section__title" id="cayu-stp-list">${get('siteTemplates.collection.listTitle')}</h2>
                        <ul class="cayu-site-templates__list" role="list">${templates.map(template => this._tile(template))}</ul>
                    </section>
                    ${this._uploads()}`}
                ${importing ? html`
                    <cayu-wordpress-import-dialog
                        @cancel="${() => this._set({ importing: false })}"
                        @imported="${() => { this._set({ importing: false }); this._load(); }}">
                    </cayu-wordpress-import-dialog>` : ''}
            </div>
        `;
    }
}

customElements.define('cayu-site-templates-page', SiteTemplatesPage);
