import { createAsyncThunk } from '../../../libs/redux-toolkit.esm.js';
import { errorInfo } from '../../../shared/services/Action.js';
import { MENU } from '../../../shared/contracts.js';
import { loadIcons, loadMenu, loadPages, loadSite, saveMenu } from '../../pages/control/PageControl.js';
import { forSaving } from '../entity/MenuModel.js';

// own file: the slice needs these for its extraReducers (one file with the slice's actions would be a cycle, like audit)

/** Both menus and the icons to choose from; the website and the pages go into their own slices on the way. */
export const openMenus = createAsyncThunk('menu/open', async (_, { rejectWithValue }) => {
    try {
        const [main, footer, icons] = await Promise.all([loadMenu(MENU.MAIN), loadMenu(MENU.FOOTER), loadIcons(), loadSite(), loadPages()]);
        return { menus: { [MENU.MAIN]: main, [MENU.FOOTER]: footer }, icons };
    } catch (err) {
        return rejectWithValue(errorInfo(err, 'errors.load'));
    }
});

/** One menu saved as a whole. */
export const saveMenuOf = createAsyncThunk('menu/save', async (menu, { getState, rejectWithValue }) => {
    try {
        await saveMenu(menu, forSaving(menu, getState().menu.menus[menu]));
        return menu;
    } catch (err) {
        return rejectWithValue(errorInfo(err, 'errors.invalidInput'));
    }
});
