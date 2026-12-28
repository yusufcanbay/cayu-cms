import { html } from '../../../libs/lit-html.js';
import BaseElement from '../../../BaseElement.js';
import { get } from '../../../App.js';
import { icon } from '../../../shared/icons.js';
import { errorBanner } from '../../../shared/components/PageParts.js';
import { formatDateTime } from '../../../shared/utils/dates.js';
import { infoText } from '../../../shared/utils/errorText.js';
import '../../../shared/components/Accordion/CayuAccordion.js';
import store from '../../../store/Store.js';
import { checkVersion, requestUpdate } from '../control/VersionRequests.js';
import { changeSections, changesFor } from '../entity/changeLog.js';
import { checkOutdated } from '../entity/versionCheck.js';

/**
 * <cayu-server-version>: which version of CaYu runs and what is new (scripts/docker.sh writes it each night and after each update, core reads
 * it: UpdateState). Fixes come at night by themselves; a version with new features waits for a person — "Jetzt aktualisieren" asks the server,
 * which starts the safe update within a few minutes (backup, way back). A failed update says so, and so does a server that could not look for new
 * versions lately. Nothing written by the server (channel main, a developer's computer): the card stays away. The state lives in the store (entity/VersionSlice.js).
 */
class ServerVersion extends BaseElement {
    extractState(state) {
        return state.version;
    }

    connectedCallback() {
        super.connectedCallback();
        store.dispatch(checkVersion());
    }

    _changes(version) {
        const sections = changeSections(changesFor(version, document.documentElement.lang));
        if (sections.length === 0) {
            return '';
        }
        return html`
            <cayu-accordion title="${get('settings.version.changes')}">
                ${sections.map(section => html`
                    <h3 class="cayu-server-version__heading">${section.title}</h3>
                    ${section.paragraphs.map(text => html`<p>${text}</p>`)}
                    <ul>${section.points.map(text => html`<li>${text}</li>`)}</ul>`)}
            </cayu-accordion>`;
    }

    _noOffer(version) {
        const time = version.checkedAt ? formatDateTime(version.checkedAt) : '';
        if (checkOutdated(version.checkedAt, Date.now())) {
            return html`<p class="pf-banner pf-banner--info" role="status">${get('settings.version.checkOutdated', { time })}</p>`;
        }
        return html`
            <p class="pf-banner pf-banner--success" role="status">${get('settings.version.current')}</p>
            ${time ? html`<p class="pf-hint">${get('settings.version.checkedAt', { time })}</p>` : ''}`;
    }

    _offer(version, asking) {
        if (!version.available) {
            return this._noOffer(version);
        }
        if (version.requested === version.available) {
            return html`
                <p class="pf-banner pf-banner--info" role="status">${get('settings.version.requested', { version: version.available })}</p>
                ${this._changes(version)}`;
        }
        if (!version.newFeatures) {
            return html`
                <p class="pf-banner pf-banner--info" role="status">${get('settings.version.fixTonight', { version: version.available })}</p>
                ${this._changes(version)}`;
        }
        return html`
            <p class="pf-banner pf-banner--info" role="status">${get('settings.version.available', { version: version.available })}</p>
            ${this._changes(version)}
            <p class="pf-hint">${get('settings.version.howItGoes')}</p>
            <div class="pf-section__actions">
                <button type="button" class="pf-btn pf-btn--filled" ?disabled="${asking}"
                        @click="${() => store.dispatch(requestUpdate(version.available))}">
                    ${icon('refresh')} ${get(asking ? 'settings.version.asking' : 'settings.version.updateNow')}</button>
            </div>`;
    }

    view() {
        const { loading, asking, version, error } = this.state;
        if (loading) {
            return html``;
        }
        if (!version) {
            return this._card(errorBanner(infoText(error)));
        }
        if (!version.known) {
            return html``;
        }
        const failed = version.failed
            ? html`<p class="pf-banner pf-banner--error" role="alert">${get('settings.version.failed', { version: version.failed })}</p>`
            : '';
        return this._card(html`
            <p class="pf-hint">${get('settings.version.running', { version: version.running })}</p>
            ${errorBanner(infoText(error))}
            ${failed}
            ${this._offer(version, asking)}`);
    }

    _card(content) {
        return html`
            <section class="pf-card pf-section" aria-labelledby="cayu-settings-version">
                <h2 class="pf-section__title" id="cayu-settings-version">${get('settings.version.title')}</h2>
                ${content}
            </section>`;
    }
}

customElements.define('cayu-server-version', ServerVersion);
