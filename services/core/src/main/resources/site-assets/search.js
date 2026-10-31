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
    var entries = null;

    // case, accents and ß do not matter: "Ärztin" is found by "arztin" and "ärztin"
    function normalize(text) {
        return (text || '').toLowerCase().replace(/ß/g, 'ss').normalize('NFD').replace(/[\u0300-\u036f]/g, '');
    }

    function load() {
        if (entries) {
            return Promise.resolve(entries);
        }
        return fetch(form.getAttribute('data-index')).then(function (response) {
            return response.json();
        }).then(function (index) {
            entries = index.map(function (entry) {
                return { entry: entry, title: normalize(entry.title), description: normalize(entry.description), text: normalize(entry.text) };
            });
            return entries;
        });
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

    // the description, else some words of the text around the first match
    function snippet(item, word) {
        if (item.entry.description) {
            return item.entry.description;
        }
        var text = item.entry.text || '';
        var at = Math.max(0, item.text.indexOf(word) - 60);
        return (at > 0 ? '… ' : '') + text.substr(at, 180).trim() + (at + 180 < text.length ? ' …' : '');
    }

    function message(name, count, query) {
        return form.getAttribute('data-' + name).replace('%count%', count).replace('%query%', query);
    }

    function show(query) {
        var words = normalize(query).split(/\s+/).filter(Boolean);
        list.textContent = '';
        if (!words.length) {
            list.hidden = true;
            status.textContent = '';
            return;
        }
        load().then(function (items) {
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
