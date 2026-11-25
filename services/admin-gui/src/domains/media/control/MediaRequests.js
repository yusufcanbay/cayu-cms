import { createAsyncThunk } from '../../../libs/redux-toolkit.esm.js';
import { errorInfo } from '../../../shared/services/Action.js';
import { loadSite } from '../../settings/control/SettingsControl.js';
import { loadMedia, uploadFiles } from './MediaControl.js';

// own file next to MediaControl: the slice needs these for its extraReducers (one file would be a cycle, like audit)

/** All media, and the website (its languages: the alt texts are per language, the cards check the default one). */
export const loadLibrary = createAsyncThunk('media/load', async (_, { rejectWithValue }) => {
    try {
        const [media] = await Promise.all([loadMedia(), loadSite()]);
        return media;
    } catch (err) {
        return rejectWithValue(errorInfo(err, 'errors.load'));
    }
});

/** Files chosen or dropped: uploaded one after the other, then the library loaded again. */
export const uploadToLibrary = createAsyncThunk('media/upload', async (files, { dispatch }) => {
    const { uploaded, errors } = await uploadFiles(files);
    dispatch(loadLibrary());
    return { count: uploaded.length, errors, ids: uploaded.map(medium => medium.id) };
});
