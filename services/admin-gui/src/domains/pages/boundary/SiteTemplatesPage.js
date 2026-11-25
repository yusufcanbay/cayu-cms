import { html } from '../../../libs/lit-html.js';
import BaseElement from '../../../BaseElement.js';
import { get } from '../../../App.js';
import { confirmDialog } from '../../../shared/components/ConfirmDialog.js';
import { icon } from '../../../shared/icons.js';
import { Router } from '../../../libs/vaadin-router.js';
import { formatDateTime } from '../../../shared/utils/dates.js';
import './WordPressImportDialog.js';
import './SiteVersion.js';
import store from '../../../store/Store.js';
import { siteTemplateDownloadUrl, siteTemplateName } from '../control/PageControl.js';
import { openSiteTemplates, removeTemplate, saveWebsiteAsTemplate, uploadTemplate, workOnTemplate } from '../control/SiteTemplateRequests.js';
import { currentTemplate, openTextKey } from '../entity/SiteTemplates.js';
import { draftChanged, importOpened } from '../entity/SiteTemplatesSlice.js';
import { errorBanner, pageHeader, spinner } from '../../../shared/components/PageParts.js';
import { infoText } from '../../../shared/utils/errorText.js';
import { siteTemplateTile } from './SiteTemplateTile.js';

/**
 * The collection of website templates: those that come with CaYu and the own ones — each to look at as a whole website
 * before it is chosen. The website as it is now can be kept as a template of its own (e.g. to show it to the next
 * customer); a website that belongs to one of them (saved as it or made from it) can bring it up to date instead.
 * Admins only. The templates and the form are in the store (siteTemplates); only the ZIP chosen (a file is no data for
 * the store) and whether the WordPress import is open stay here.
 */
class SiteTemplatesPage extends BaseElement {
    extractState(state) {
        const templates = state.siteTemplates;
        return { ...templates, empty: templates.available, current: currentTemplate(templates.templates, templates.current) };
    }

    connectedCallback() {
        super.connectedCallback();
        store.dispatch(openSiteTemplates());
    }

    /** {@code asNew}: one more template; otherwise the one the website belongs to is brought up to date. */
    async _save(event, asNew) {
        event.preventDefault();
        const { current } = this.state;
        if (current && !asNew && !await confirmDialog({
            title: get('siteTemplates.collection.updateTitle'),
            text: get('siteTemplates.collection.updateText', { name: current.name }),
            confirmLabel: get('siteTemplates.collection.update', { name: current.name }),
        })) {
            return;
        }
        store.dispatch(saveWebsiteAsTemplate({ asNew }));
    }

    /**
     * The website becomes the template, to work on it. The website as it is is kept first: in its own template, or as a
     * new one — the question says which.
     */
    async _open(template) {
        const { current, empty } = this.state;
        const name = siteTemplateName(template, get);
        const backupName = get('siteTemplates.collection.backupName', { date: formatDateTime(new Date().toISOString()) });
        const confirmed = await confirmDialog({
            title: get('siteTemplates.collection.openTitle', { name }),
            text: get(openTextKey(empty, current), { name, current: current?.name, backup: backupName }),
            confirmLabel: get('siteTemplates.collection.open'),
        });
        if (!confirmed) {
            return;
        }
        const opened = await store.dispatch(workOnTemplate({ key: template.key, backupName }));
        if (!opened.error) {
            Router.go('/admin/pages');
        }
    }

    async _upload(event) {
        event.preventDefault();
        const form = event.target;
        const uploaded = await store.dispatch(uploadTemplate(this._zip));
        if (!uploaded.error) {
            form.reset();
            this._chooseZip(null);
        }
    }

    _chooseZip(file) {
        this._zip = file;
        this.triggerViewUpdate();
    }

    _importing(importing) {
        this._importOpen = importing;
        if (importing) {
            store.dispatch(importOpened());
        }
        this.triggerViewUpdate();
    }

    /** Bring in from elsewhere: a template as ZIP (into the collection), a WordPress website (into this website). */
    _uploads() {
        const { uploading } = this.state;
        const upload = this._zip;
        return html`
            <section class="pf-card pf-section cayu-site-templates__save" aria-labelledby="cayu-stp-upload">
                <h2 class="pf-section__title" id="cayu-stp-upload">${get('siteTemplates.collection.uploadTitle')}</h2>
                <form class="cayu-site-templates__upload" @submit="${(event) => this._upload(event)}">
                    <div class="pf-field">
                        <label class="pf-field__label" for="cayu-stp-zip">${get('siteTemplates.collection.uploadFile')}</label>
                        <span class="pf-hint" id="cayu-stp-zip-hint">${get('siteTemplates.collection.uploadHint')}</span>
                        <input class="pf-input" id="cayu-stp-zip" type="file" accept=".zip,application/zip" required
                            aria-describedby="cayu-stp-zip-hint" @change="${(event) => this._chooseZip(event.target.files[0] ?? null)}">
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
                        <button type="button" class="pf-btn pf-btn--outlined" @click="${() => this._importing(true)}">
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
        if (confirmed) {
            store.dispatch(removeTemplate({ key: template.key, name }));
        }
    }

    _saveForm() {
        const { form, saving, empty, current } = this.state;
        return html`
            <form class="pf-card pf-section cayu-site-templates__save" aria-labelledby="cayu-stp-save" @submit="${(event) => this._save(event, false)}">
                <h2 class="pf-section__title" id="cayu-stp-save">${get('siteTemplates.collection.saveTitle')}</h2>
                <p class="pf-hint">${get(empty ? 'siteTemplates.collection.saveEmpty' : 'siteTemplates.collection.saveHint')}</p>
                ${current && !empty ? html`<p class="cayu-site-templates__current">${get('siteTemplates.collection.belongsTo', { name: current.name })}</p>` : ''}
                ${empty ? '' : html`
                    <div class="pf-field">
                        <label class="pf-field__label" for="cayu-stp-name">${get('siteTemplates.collection.name')}</label>
                        <span class="pf-hint" id="cayu-stp-name-hint">${get('siteTemplates.collection.nameHint')}</span>
                        <input class="pf-input" id="cayu-stp-name" type="text" required maxlength="80" autocomplete="off"
                            aria-describedby="cayu-stp-name-hint" .value="${form.name}" @input="${(event) => store.dispatch(draftChanged({ name: 'name', value: event.target.value }))}">
                    </div>
                    <div class="pf-field">
                        <label class="pf-field__label" for="cayu-stp-description">${get('siteTemplates.collection.description')}</label>
                        <textarea class="pf-input pf-input--textarea" id="cayu-stp-description" rows="4" maxlength="300"
                            .value="${form.description}" @input="${(event) => store.dispatch(draftChanged({ name: 'description', value: event.target.value }))}"></textarea>
                    </div>
                    <div class="pf-section__actions">
                        ${current ? html`
                            <button type="button" class="pf-btn pf-btn--outlined" ?disabled="${saving}"
                                @click="${(event) => this._save(event, true)}">${get('siteTemplates.collection.saveNew')}</button>
                            <button type="submit" class="pf-btn pf-btn--filled" ?disabled="${saving}">
                                ${get(saving ? 'siteTemplates.collection.saving' : 'siteTemplates.collection.update', { name: current.name })}</button>` : html`
                            <button type="submit" class="pf-btn pf-btn--filled" ?disabled="${saving}">
                                ${get(saving ? 'siteTemplates.collection.saving' : 'siteTemplates.collection.save')}</button>`}
                    </div>`}
            </form>`;
    }

    _tile(template) {
        return siteTemplateTile(template, (name) => html`
            <a class="pf-btn pf-btn--outlined" href="/admin/site-templates/${template.key}"
                aria-label="${get('siteTemplates.collection.viewNamed', { name })}">${get('siteTemplates.collection.view')}</a>
            <a class="pf-btn pf-btn--text" href="${siteTemplateDownloadUrl(template, get)}" download
                aria-label="${get('siteTemplates.collection.downloadNamed', { name })}">${get('siteTemplates.collection.download')}</a>
            <button type="button" class="pf-btn pf-btn--text" ?disabled="${this.state.saving}"
                aria-label="${get('siteTemplates.collection.openNamed', { name })}"
                @click="${() => this._open(template)}">${get('siteTemplates.collection.open')}</button>
            ${template.own ? html`
                <button type="button" class="pf-btn pf-btn--text" aria-label="${get('siteTemplates.collection.deleteNamed', { name })}"
                    @click="${() => this._delete(template)}">${get('siteTemplates.collection.delete')}</button>` : ''}`);
    }

    /** A WordPress website taken over (maybe as a template): the collection loaded again. */
    _imported() {
        this._importing(false);
        store.dispatch(openSiteTemplates());
    }

    view() {
        const { loading, templates, empty, message, error } = this.state;
        return html`
            <div class="pf-page">
                ${pageHeader(get('siteTemplates.collection.title'), get('siteTemplates.collection.subtitle'))}
                <div aria-live="polite">
                    <cayu-notice .message="${message ? get(message.key, message.values) : null}"></cayu-notice>
                </div>
                ${errorBanner(infoText(error))}
                ${loading ? spinner() : html`
                    ${empty ? '' : html`<cayu-site-version-start></cayu-site-version-start>`}
                    ${this._saveForm()}
                    <section class="pf-card pf-section" aria-labelledby="cayu-stp-list">
                        <h2 class="pf-section__title" id="cayu-stp-list">${get('siteTemplates.collection.listTitle')}</h2>
                        <ul class="cayu-site-templates__list" role="list">${templates.map(template => this._tile(template))}</ul>
                    </section>
                    ${this._uploads()}`}
                ${this._importOpen ? html`
                    <cayu-wordpress-import-dialog
                        @cancel="${() => this._importing(false)}"
                        @imported="${() => this._imported()}">
                    </cayu-wordpress-import-dialog>` : ''}
            </div>
        `;
    }
}

customElements.define('cayu-site-templates-page', SiteTemplatesPage);
