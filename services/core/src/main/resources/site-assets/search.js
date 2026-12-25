/*
 * Search on the website — the only script of the public site, loaded on the search page only. The index
 * (index.json next to the page) is made when publishing; nothing is sent anywhere. Without JavaScript the page
 * shows the list of all pages.
 */
(function () {
    'use strict';
    var form = document.querySelector('[data-search]');
    if (!form) {
        return;
    }
    var input = form.querySelector('input[name="q"]');
    var status = document.querySelector('[data-search-status]');
    var list = document.querySelector('[data-search-results]');
    // the text shown with a hit: so many characters, starting so many before the word
    var SNIPPET_LENGTH = 180;
    var SNIPPET_BEFORE = 60;
    // the index as a promise, asked for once
    var loading = null;
    // counts the searches: while the index loads, a newer one may have started — only the newest is shown
    var latest = 0;

    // case, accents and ß do not matter: "Ärztin" is found by "arztin" and "ärztin"
    function normalize(text) {
        return (text || '').toLowerCase().replace(/ß/g, 'ss').normalize('NFD').replace(/[\u0300-\u036f]/g, '');
    }

    function load() {
        if (!loading) {
            loading = fetch(form.getAttribute('data-index')).then(function (response) {
                if (!response.ok) {
                    throw new Error('search index: ' + response.status);
                }
                return response.json();
            }).then(function (index) {
                return index.map(function (entry) {
                    return { entry: entry, title: normalize(entry.title), description: normalize(entry.description), text: normalize(entry.text) };
                });
            });
            // no network, website just being published: the next search asks again
            loading.catch(function () {
                loading = null;
            });
        }
        return loading;
    }

    // every word must occur; the title counts most
    function score(item, words) {
        var total = 0;
        for (var index = 0; index < words.length; index++) {
            var word = words[index];
            if (item.title.indexOf(word) >= 0) {
                total += 10;
            } else if (item.description.indexOf(word) >= 0) {
                total += 3;
            } else if (item.text.indexOf(word) >= 0) {
                total += 1;
            } else {
                return 0;
            }
        }
        return total;
    }

    // where a place of the normalized text is in the text itself — "ß" counts twice there, a separate accent not at all
    function placeIn(text, normalizedPlace) {
        var place = 0;
        for (var passed = 0; place < text.length; place++) {
            passed += normalize(text[place]).length;
            if (passed > normalizedPlace) {
                break;
            }
        }
        return place;
    }

    // the description, else some words of the text around the first match
    function snippet(item, word) {
        if (item.entry.description) {
            return item.entry.description;
        }
        var text = item.entry.text || '';
        var from = Math.max(0, placeIn(text, item.text.indexOf(word)) - SNIPPET_BEFORE);
        var to = from + SNIPPET_LENGTH;
        return (from > 0 ? '… ' : '') + text.slice(from, to).trim() + (to < text.length ? ' …' : '');
    }

    function message(name, count, query) {
        // a function as replacement: in a text "$&" would mean something of its own
        return form.getAttribute('data-' + name).replace('%count%', count).replace('%query%', function () {
            return query;
        });
    }

    function show(query) {
        var words = normalize(query).split(/\s+/).filter(Boolean);
        var search = ++latest;
        list.textContent = '';
        if (!words.length) {
            list.hidden = true;
            status.textContent = '';
            return;
        }
        load().then(function (items) {
            if (search !== latest) {
                return;
            }
            var hits = items.map(function (item) {
                return { item: item, score: score(item, words) };
            }).filter(function (hit) {
                return hit.score > 0;
            }).sort(function (first, second) {
                return second.score - first.score;
            });
            hits.forEach(function (hit) {
                var li = document.createElement('li');
                var link = document.createElement('a');
                link.href = hit.item.entry.url;
                link.textContent = hit.item.entry.title;
                var text = document.createElement('p');
                text.textContent = snippet(hit.item, words[0]);
                li.appendChild(link);
                li.appendChild(text);
                list.appendChild(li);
            });
            list.hidden = hits.length === 0;
            status.textContent = message(hits.length === 0 ? 'none' : hits.length === 1 ? 'one' : 'results', hits.length, query.trim());
        }).catch(function (error) {
            console.error(error);
            if (search === latest) {
                list.hidden = true;
                status.textContent = form.getAttribute('data-failed');
            }
        });
    }

    form.addEventListener('submit', function (event) {
        event.preventDefault();
        var query = input.value;
        history.replaceState(null, '', query.trim() ? '?q=' + encodeURIComponent(query.trim()) : location.pathname);
        show(query);
    });

    var initial = new URLSearchParams(location.search).get('q');
    if (initial) {
        input.value = initial;
        show(initial);
    }
}());
