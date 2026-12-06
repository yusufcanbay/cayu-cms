> English translation of [project_md/admin-gui-umbau.md](../../project_md/admin-gui-umbau.md). The German original is authoritative.

# Refactoring the admin-gui following the bridge-gui pattern

As of: 24.11.2026 · Initiated by: Atanas · Decision: Yusuf and Atanas · Start: after submitting the application

## Why

The admin-gui works, but is hard to develop further in the long run:

- **No shared state.** Each page keeps its own `this.state` and loads by itself. The website settings
  (`loadSite`) are loaded separately in 10 files. If one page changes something, the others don't know about it.
- **No entity layer.** There is only `boundary/` (view) and `control/` (calls). The logic, i.e. what applies,
  what is displayed and what is missing, sits in the views and is hard to test in isolation.
- **Very large files.** `EditorPage.js` has 1246 lines and 63 methods (page, menu, versions, media, logo,
  footer text …), `FrameEditor.js` has 1045 and `FormBuilderPage.js` 792 lines, `BlockPanel.js` 505.
- **Few components.** Input fields, select fields and form rows are rewritten in every page,
  instead of as their own element (like the `input` and `select` elements in the bridge-gui).

## What we adopt from the bridge-gui

| bridge-gui | in the admin-gui |
|---|---|
| `store/Store.js` with one slice per area | `src/store/Store.js`, slices in `domains/*/entity/` |
| `domains/*/entity/`: reducers + pure functions (e.g. `expiryBadge`) | new, with Vitest tests without DOM |
| `BaseElement`: `extractState(state)` → `view()`, subscribes to and unsubscribes from the store | `BaseElement` extended, `_set()` remains for the transition |
| `control/`: only server calls, result via `dispatch` into the store | `control/` already exists, switched to `dispatch` |
| `shared/components/`: Input, Select, Form, Modal, Tabs … as custom elements | `shared/components/Field/`: `cayu-input`, `cayu-select`, `cayu-checkbox` |

Stays the same: Vanilla JS, Rollup, lit-html, lit-translate, Vaadin Router, design system tokens, i18n, no
inline styles, accessibility (axe in the E2E tests).

Not adopted: anything the admin-gui doesn't need (Plotly, Flatpickr). In the bridge-gui, too, only
18 of 31 areas use the store. The store is for shared state, not for every input field.

## Decisions (24.11.2026)

1. **Redux Toolkit**, locally in `src/libs/` as in the bridge-gui, so both projects are built the same way.
2. **Praxisflow follows**, the task there has already been assigned (23.11.).
3. **Own branch `gui-umbau`** (as a worktree), merged into `main` after each finished step.
4. **At most 400 lines per file**, excluding `src/libs/` and `src/lang/`. A Vitest test checks this. Files that are
   currently larger are in an exception list with their current length. They may only get shorter and
   drop out of the list once they are split. In the end the list is empty.

## Safety net

- Tag `vor-gui-umbau` (`7b6d70b`, the demo state of 24.11.). Urgent bug fixes during the refactoring:
  `git switch -c hotfix vor-gui-umbau`, fix, deploy to the demo, then `git cherry-pick` into `main`.
- As long as the refactoring runs in its own branch, `main` stays stable, and small changes go there as before.

## Steps

Status: steps 1 + 2 done (0d44d31). Step 3 built: session, website settings, home page and page list
are in the store, `loadSite` exists only once (SettingsControl), the sidebar reads the red number from the
store instead of via the event `cayu-pages-changed`. The pages still load by themselves when opened (someone else may
have changed something); reading from the store comes with their area in step 5.

Each step ends with `npm test`, `npm run build`, the E2E tests (`cd e2e && npx playwright test`, coordinate with Yusuf
beforehand) and is then merged into `main`. This keeps conflicts small.

| # | Step | Content | Size |
|---|---|---|---|
| 0 | Preparation | branch/worktree `gui-umbau` | small |
| 1 | Skeleton | `store/Store.js`, `BaseElement` with `extractState` (the old `_set` keeps working), file size test with exception list, rules in `CLAUDE.md` | small |
| 2 | Sample area | `audit` or `users` fully converted: entity + slice, control with dispatch, boundary view only. **Atanas and Yusuf review it before continuing.** | small |
| 3 | Shared state | `session`, `site` (website settings, languages), `pages` into the store, the 10 separate `loadSite` calls go away | medium |
| 4 | Components | `cayu-input`, `cayu-select`, `cayu-checkbox` on `FieldElement` (label, hint, error, linked for screen readers); as examples the log filter and settings, the remaining pages with their area in step 5. No `cayu-field`: without Shadow DOM it cannot wrap foreign content | medium |
| 5 | Remaining areas | settings, design, menu, media, accessibility, forms (list), pages, one area per step | medium |
| 6 | Form builder | split `FormBuilderPage.js`: preview, form settings, step, field, visibility, column width | medium |
| 7 | Editor | split `EditorPage.js`: save/preview, menu next to the page, versions, media and link selection, website fields (name, logo, footer text). Split `FrameEditor.js`: menu, blocks and entries, fields, text toolbar, drag/drop, size/crop | large |

The editor comes last because it is the largest and has the most tests. By then the pattern is proven.

## Rules after the refactoring

- `boundary/`: only view and events. No `fetch`/`axios`, no business logic.
- `control/`: only calls to `/api/admin/*`, as `createAsyncThunk` (`pending`/`fulfilled`/`rejected` arise
  automatically, instead of custom `loadStarted`/`loaded`/`loadFailed`). A newer request aborts the older one
  (`abort()`), and the slice only accepts the response of the newest (`meta.requestId`). Pattern: `domains/audit/control/AuditRequests.js`.
- `entity/`: slice and pure functions, without DOM. Every function gets a Vitest test, reducers too.
- Actions are named after the event (`pagesLoaded`, `draftChanged`), not `setX`. One event may change several slices
  (`extraReducers`), instead of several consecutive calls from `control/`.
- Form drafts live in the store (event `draftChanged`), not in the element. The field components hold no
  draft of their own, they emit `field-change`. Child elements don't get objects to modify (`.form=…`), but
  read the store themselves or only get IDs. Only the view stays in the element (open dialog, focus).
- Lists whose entries are changed individually: by ID with `createEntityAdapter`. No RTK Query (a second path to the
  server besides axios).

These rules come from Praxisflow (`../Praxisflow/project_md/roadmap-frontend-store.md`), which deliberately does it
differently from the bridge-gui: there are many `set…` actions and loading counters per page there.
- A file has at most 400 lines (test).

## Risks

- **Conflicts with `main`**, especially in the editor. Therefore merge area by area and no larger editor changes on
  `main` during step 7.
- **Behavior changes unnoticed** (saving while typing, focus for keyboard users, preview). The E2E tests
  cover a lot. Where they are missing, we write the test before the refactoring.
- **Duplicate paths during the transition** (`_set` and store side by side). In the end `_set` goes away.
