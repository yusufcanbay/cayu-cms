import json from '@rollup/plugin-json';
import terser from '@rollup/plugin-terser';
import copy from 'rollup-plugin-copy';

// Served by core under /admin/ (static resources); the output is a build artifact, not in git
const SERVER_RES = '../core/src/main/resources/META-INF/resources/admin';
const DESIGN     = '../design-system';

export default {
    input: 'src/App.js',
    output: {
        file: `${SERVER_RES}/app.js`,
        format: 'es',
        inlineDynamicImports: true,
        sourcemap: true
    },
    watch: {
        include: ['src/**', 'index.html', `${DESIGN}/**`]
    },
    plugins: [
        // design-system/design-choices.json: the choices of the design, shared with core
        json(),
        terser(),
        copy({
            targets: [
                { src: 'index.html',               dest: SERVER_RES },
                { src: `${DESIGN}/css/tokens.css`, dest: `${SERVER_RES}/design-system/css` },
                { src: `${DESIGN}/css/components.css`, dest: `${SERVER_RES}/design-system/css` },
                { src: `${DESIGN}/css/color-swatches.css`, dest: `${SERVER_RES}/design-system/css` },
                { src: `${DESIGN}/fonts`,          dest: `${SERVER_RES}/design-system` },
                { src: 'src/css/style.css',        dest: `${SERVER_RES}/css` },
                { src: 'src/css/media.css',        dest: `${SERVER_RES}/css` },
                { src: 'src/favicon.svg',          dest: SERVER_RES },
                { src: 'src/css/editor-frame.css', dest: `${SERVER_RES}/css` },
                // axe-core (MPL-2.0) for the accessibility check of own CSS in the preview — loaded only on that page, into the preview frame
                { src: 'node_modules/axe-core/axe.min.js', dest: `${SERVER_RES}/axe` },
                { src: 'node_modules/axe-core/locales/de.json', dest: `${SERVER_RES}/axe` }
            ],
            hook: 'writeBundle'
        })
    ]
};
