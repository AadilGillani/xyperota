// This is an estimate from catalogue observations, never a rollout announcement.
(async () => {
    'use strict';
    const code = document.currentScript.dataset.code;
    const out = document.getElementById('nb');
    const link = document.getElementById('rom-history');
    const day = 86400000;
    const today = Math.floor(Date.now() / day);
    const noEstimate = 'There is too little comparable stable release history to estimate the next update.';

    function observedDay(value) {
        if (typeof value !== 'string' ||
            !/^\d{4}-\d{2}-\d{2}(?:T(?:[01]\d|2[0-3]):[0-5]\d:[0-5]\d(?:\.\d+)?(?:Z|[+-]\d\d:\d\d))?$/.test(value)) return null;
        const date = value.slice(0, 10);
        const time = Date.parse(value);
        if (!Number.isFinite(time) || new Date(date).toISOString().slice(0, 10) !== date) return null;
        const result = Math.floor(time / day);
        return result <= today ? result : null;
    }

    function estimate(region, rows) {
        // Group by release, not post or package. Count the first UTC day it appeared.
        const builds = new Map();
        for (const row of rows) {
            const match = typeof row.version === 'string' &&
                /^(OS|V)(\d+)(?:\.\d+)+\.([A-Z][A-Z0-9]{5,9})$/.exec(row.version);
            const seen = observedDay(row.date);
            if (!match || seen === null) return null;
            const series = match[1] + match[2] + '.' + match[3];
            const previous = builds.get(row.version);
            if (!previous || seen < previous.seen) builds.set(row.version, {series, seen});
        }

        // A new series starts a new sample. Never revive an older series with more data.
        const seriesByDay = new Map();
        for (const {seen, series} of builds.values()) {
            if (!seriesByDay.has(seen)) seriesByDay.set(seen, series);
            else if (seriesByDay.get(seen) !== series) seriesByDay.set(seen, null);
        }
        const dates = Array.from(seriesByDay.keys()).sort((a, b) => b - a);
        const latest = seriesByDay.get(dates[0]);
        if (!latest) return null;
        const days = [];
        for (const date of dates) {
            if (seriesByDay.get(date) !== latest) break;
            days.push(date);
        }
        if (days.length < 3) return null;
        const gaps = days.slice(1).map((d, i) => days[i] - d).sort((a, b) => a - b);
        const middle = Math.floor(gaps.length / 2);
        const median = (gaps[middle] + gaps[Math.floor((gaps.length - 1) / 2)]) / 2;
        const due = days[0] + Math.round(median);
        const interval = ' Median gap of ' + median + (median === 1 ? ' day.' : ' days.');
        if (due < today) return region + ' timing is uncertain.' + interval;
        const label = new Date(due * day).toLocaleDateString('en-GB',
            {day: 'numeric', month: 'short', year: 'numeric', timeZone: 'UTC'});
        return region + ' estimate around ' + label + '.' + interval;
    }

    if (!code || !/^[a-z0-9_]+$/.test(code)) return;
    try {
        const response = await fetch('../../data/roms.json');
        if (!response.ok) throw Error();
        const data = await response.json();
        if (!Array.isArray(data.releases)) throw Error();
        const matches = data.releases.filter(r => r && r.codename === code);
        if (!matches.length) {
            link.href = '../../roms.html';
            link.textContent = 'Browse all updates';
            out.textContent = 'No releases for this phone in the current catalogue.';
            return;
        }
        link.href = '../../roms.html#' + encodeURIComponent(code);
        link.textContent = 'Update history';
        if (data.seed) {
            out.textContent = 'The sample catalogue cannot predict an update date.';
            return;
        }
        const regions = new Map();
        for (const row of matches) {
            if (typeof row.type !== 'string' || !/^stable(?: (?:recovery|fastboot))?$/i.test(row.type)) continue;
            if (typeof row.region !== 'string' || !/^[A-Za-z][A-Za-z -]{0,39}$/.test(row.region) ||
                /^(?:other|unknown)$/i.test(row.region.trim())) continue;
            const region = row.region.trim();
            if (!regions.has(region)) regions.set(region, []);
            regions.get(region).push(row);
        }
        const lines = Array.from(regions, ([region, rows]) => estimate(region, rows)).filter(Boolean);
        out.textContent = lines.join('\n') || noEstimate;
    } catch {
        out.textContent = 'The update history could not load. Try again later.';
    }
})();
