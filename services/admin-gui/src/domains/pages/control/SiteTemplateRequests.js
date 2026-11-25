import { createAsyncThunk } from '../../../libs/redux-toolkit.esm.js';
import { errorInfo } from '../../../shared/services/Action.js';
import { paletteFailures, palettes } from '../../../../../design-system/js/sitePalette.js';
import { loadDesign, saveDesign } from '../../settings/control/SettingsControl.js';
import { CUSTOM } from '../../design/entity/DesignDraft.js';
import { openPageList } from './PagesRequests.js';
import { applySiteTemplate, deleteSiteTemplate, importWordPress, launchSite, loadLaunch, loadSiteTemplates, loadTemplatePage, loadTemplatePages,
    openSiteTemplate, saveSiteTemplate, updateSiteTemplate, uploadSiteTemplate } from './PageControl.js';
import { trimmedBasics } from '../entity/SiteTemplates.js';

// own file next to PageControl: the slices need these for their extraReducers (one file would be a cycle, like audit)

/** The templates, whether the website is empty (available: one can be applied) and the key of the template it belongs to. */
export const openSiteTemplates = createAsyncThunk('siteTemplates/open', async (_, { rejectWithValue }) => {
    try {
        return await loadSiteTemplates();
    } catch (err) {
        return rejectWithValue(errorInfo(err, 'errors.load'));
    }
});

/** The chosen template applied with the basics typed in: the whole website is made from it. */
export const applyChosenTemplate = createAsyncThunk('siteTemplates/apply', async (_, { getState, dispatch, rejectWithValue }) => {
    const { chosen, basics } = getState().siteTemplates;
    try {
        const applied = await applySiteTemplate(chosen, trimmedBasics(basics));
        // not online yet: the launch box says what is missing
        dispatch(openLaunch());
        dispatch(openPageList());
        return applied;
    } catch (err) {
        return rejectWithValue(errorInfo(err, 'siteTemplates.invalid'));
    }
});

/** asNew: the website kept as one more template; otherwise the template it belongs to brought up to date. */
export const saveWebsiteAsTemplate = createAsyncThunk('siteTemplates/save', async ({ asNew }, { getState, dispatch, rejectWithValue }) => {
    const { form, current } = getState().siteTemplates;
    const template = { name: form.name.trim(), description: form.description.trim() };
    const update = current && !asNew;
    try {
        let saved;
        if (update) {
            saved = await updateSiteTemplate(current, template);
        } else {
            saved = await saveSiteTemplate(template);
        }
        dispatch(openSiteTemplates());
        const done = update ? 'siteTemplates.collection.updated' : 'siteTemplates.collection.saved';
        return { key: done, values: { name: saved.name } };
    } catch (err) {
        return rejectWithValue(errorInfo(err));
    }
});

/** The website becomes the template, to work on it; the website as it was is kept first under backupName. */
export const workOnTemplate = createAsyncThunk('siteTemplates/work', async ({ key, backupName }, { rejectWithValue }) => {
    try {
        return await openSiteTemplate(key, backupName);
    } catch (err) {
        return rejectWithValue(errorInfo(err));
    }
});

/** A template as ZIP into the collection. */
export const uploadTemplate = createAsyncThunk('siteTemplates/upload', async (file, { dispatch, rejectWithValue }) => {
    try {
        const uploaded = await uploadSiteTemplate(file);
        dispatch(openSiteTemplates());
        return { key: 'siteTemplates.collection.uploaded', values: { name: uploaded.name } };
    } catch (err) {
        return rejectWithValue(errorInfo(err));
    }
});

/** An own template deleted; name: for the message. */
export const removeTemplate = createAsyncThunk('siteTemplates/remove', async ({ key, name }, { dispatch, rejectWithValue }) => {
    try {
        await deleteSiteTemplate(key);
        dispatch(openSiteTemplates());
        return { key: 'siteTemplates.collection.deleted', values: { name } };
    } catch (err) {
        return rejectWithValue(errorInfo(err));
    }
});

/** The page of a template at path, as HTML for the frame of the preview. */
export const showTemplatePage = createAsyncThunk('templatePreview/page', async ({ key, path }, { rejectWithValue }) => {
    try {
        return await loadTemplatePage(key, path);
    } catch (err) {
        return rejectWithValue(errorInfo(err, 'siteTemplates.preview.notFound'));
    }
});

/** The preview of a template: the template, its pages, whether it can be taken (empty website); then its first page. */
export const openTemplatePreview = createAsyncThunk('templatePreview/open', async (key, { dispatch, rejectWithValue }) => {
    try {
        const [{ available, templates }, pages] = await Promise.all([loadSiteTemplates(), loadTemplatePages(key)]);
        const template = templates.find(found => found.key === key);
        if (!template) {
            return rejectWithValue(errorInfo(null, 'siteTemplates.preview.notFound'));
        }
        dispatch(showTemplatePage({ key, path: pages[0]?.path ?? '/' }));
        return { template, pages, available };
    } catch (err) {
        return rejectWithValue(errorInfo(err, 'siteTemplates.preview.notFound'));
    }
});

/** Whether a website from a template is not online yet, and its legal notice and privacy policy (done or to fill in). */
export const openLaunch = createAsyncThunk('siteLaunch/open', async () => loadLaunch());

/** Every complete page put online at once. */
export const launchWebsite = createAsyncThunk('siteLaunch/launch', async (_, { dispatch, rejectWithValue }) => {
    try {
        const launched = await launchSite();
        dispatch(openPageList());
        return launched;
    } catch (err) {
        return rejectWithValue(errorInfo(err));
    }
});

/** A WordPress export file: pages, posts and images taken over as drafts; the report says what was left out. */
export const runWordPressImport = createAsyncThunk('wordpressImport/run', async (file, { rejectWithValue }) => {
    try {
        return await importWordPress(file);
    } catch (err) {
        return rejectWithValue(errorInfo(err));
    }
});

/**
 * The colour of the old website as the own colour of the design — its shades computed and checked like a colour
 * chosen under "Design"; one too light or too dark for readable text is refused there too.
 */
export const takeOldColor = createAsyncThunk('wordpressImport/color', async (color, { rejectWithValue }) => {
    const computed = palettes(color);
    if (paletteFailures(computed).length) {
        return rejectWithValue(errorInfo(null, 'errors.design.lowContrast'));
    }
    try {
        const design = await loadDesign();
        await saveDesign({ ...design, color: CUSTOM, customColor: color, accentColor: null, customPalettes: computed });
        return null;
    } catch (err) {
        return rejectWithValue(errorInfo(err));
    }
});
