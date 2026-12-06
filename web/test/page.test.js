// KL Travel web trip page (version 2) test: `node web/test/page.test.js [screenshot dir]` (Playwright + Chromium).
// Google, Wikipedia, Wikimedia Commons and Open-Meteo are all simulated, so it runs offline and checks every state.
const { chromium } = require('playwright');
const path = require('path');
const fs = require('fs');
const assert = require('assert');
const PAGE = 'file://' + path.resolve(__dirname, '..', 'index.html');
const SID = '1AbCdEfGhIjKlMnOpQrStUvWxYz0123456789';
const out = process.argv[2] || __dirname;
const IMG = n => fs.readFileSync(path.join(__dirname, n + '.jpg'));

const d = (y, m, day) => ({ v: `Date(${y},${m - 1},${day})`, f: `${m}/${day}/${y}` });
const t = (h, min, f) => ({ v: `Date(1899,11,30,${h},${min},0)`, f });
const s = v => (v == null ? null : { v });
const now = new Date();
const iso = x => `${x.getFullYear()}-${String(x.getMonth() + 1).padStart(2, '0')}-${String(x.getDate()).padStart(2, '0')}`;
const today = { y: now.getFullYear(), m: now.getMonth() + 1, d: now.getDate() };
const tomorrow = new Date(now.getTime() + 864e5);
const EVENTS = {
  cols: ['Date', 'Start Time', 'End Time', 'Type', 'Title', 'Location', 'Address', 'Flight #', 'Confirmation #', 'Cost', 'Transport', 'Notes', 'Seat', 'Aircraft', 'Cabin'].map(label => ({ label })),
  rows: [
    { c: [d(today.y, today.m, today.d), t(8, 15, '8:15 AM'), t(10, 40, '10:40 AM'), s('Flight'), s('AA 1234 DFW > LAS'), s('Dallas/Fort Worth (DFW)'), s('DFW Airport'), s('AA1234'), s('ABC123'), { v: 166.9, f: '$166.90' }, s('Transit'), s('Window, bring snacks'), s('12A'), s('A321'), s('Main')] },
    { c: [d(today.y, today.m, today.d), s('7:30 PM'), null, s('Dinner'), s('Dinner at <img src=x onerror=alert(1)>Carbone'), s('Carbone'), s('3770 Las Vegas Blvd S, Las Vegas, NV 89109'), null, s('R-778'), { v: 250, f: '$250.00' }, s('Uber'), null, null, null, null] },
    { c: [{ v: null, f: iso(tomorrow) }, null, null, s('Activity'), s('Pool day'), null, null, null, null, null, null, null, null, null, null] },
    { c: [null, null, null, null, null, null, null, null, null, null, null, null, null, null, null] },
  ],
};
const LODGING = {
  cols: ['Lodging Name', 'Address', 'Check-In Date', 'Check-In Time', 'Check-Out Date', 'Check-Out Time', 'Confirmation #', 'Phone', 'Cost', 'Notes', 'Website'].map(label => ({ label })),
  rows: [{ c: [s('Aria Resort & Casino'), s('3730 Las Vegas Blvd S, Las Vegas, NV 89158'), d(today.y, today.m, today.d), s('3:00 PM'), d(tomorrow.getFullYear(), tomorrow.getMonth() + 1, tomorrow.getDate()), s('11:00 AM'), s('HX55'), s('702-590-7111'), { v: 612.5, f: '$612.50' }, s('King bed'), s('javascript:alert(1)')] }],
};
const NOHEAD = { cols: EVENTS.cols.map(() => ({ label: '' })), rows: [{ c: EVENTS.cols.map(c => s(c.label)) }].concat(EVENTS.rows.slice(0, 1)) };

const wikiPage = (title, img, i) => ({ pageid: i, index: i, title, fullurl: 'https://en.wikipedia.org/wiki/' + encodeURIComponent(title.replace(/ /g, '_')),
  thumbnail: { source: `https://thumb.wikimedia.org/wikipedia/commons/thumb/x/${img}.jpg/1280px-${img}.jpg`, width: 1280, height: 720 } });
function wiki(q) {
  const ql = q.toLowerCase();
  if (ql.startsWith('las vegas')) return [wikiPage('Las Vegas', 'city', 1)];
  if (ql.startsWith('aria resort')) return [wikiPage('Aria Resort and Casino', 'hotel', 1)];
  if (ql.startsWith('carbone')) return [wikiPage('Carbon', 'wrong', 1)];          // the wrong article: must be refused
  return [];
}
function commons(q) {
  if (!/american airlines a321/i.test(q)) return {};
  return { query: { pages: {
    '1': { index: 1, title: 'File:American Airlines A321 cabin interior.jpg', imageinfo: [{ thumburl: 'https://upload.wikimedia.org/x/wrong.jpg', width: 1280, height: 720, mime: 'image/jpeg', descriptionurl: 'https://commons.wikimedia.org/wiki/File:x' }] },
    '2': { index: 2, title: 'File:American Airlines Airbus A321-231 N123AA.jpg', imageinfo: [{ thumburl: 'https://thumb.wikimedia.org/x/plane.jpg', width: 1280, height: 720, mime: 'image/jpeg',
      descriptionurl: 'https://commons.wikimedia.org/wiki/File:AA_A321.jpg', extmetadata: { Artist: { value: '<a href="x">Jane Spotter</a>' }, LicenseShortName: { value: 'CC BY-SA 4.0' } } }] },
  } } };
}
function forecast() {
  const time = [], code = [], hi = [], lo = [];
  for (let i = 0; i < 16; i++) { const x = new Date(now.getTime() + i * 864e5); time.push(iso(x)); code.push(i === 0 ? 0 : 61); hi.push(80 + i); lo.push(60 + i); }
  return { daily: { time, weather_code: code, temperature_2m_max: hi, temperature_2m_min: lo } };
}

function routes(mode, seen) {
  return async p => {
    await p.route('https://fonts.googleapis.com/**', r => r.fulfill({ status: 200, contentType: 'text/css', body: '' }));
    await p.route(/^https:\/\/(upload|thumb)\.wikimedia\.org\//, r => { const u = r.request().url(); seen.push(u); r.fulfill({ status: 200, contentType: 'image/jpeg', body: IMG(/plane/.test(u) ? 'plane' : /hotel/.test(u) ? 'hotel' : /city/.test(u) ? 'city' : 'wrong') }); });
    await p.route('https://en.wikipedia.org/**', r => {
      const q = new URL(r.request().url()).searchParams.get('gsrsearch') || ''; seen.push('wiki:' + q);
      const pages = {}; wiki(q).forEach(pg => { pages[pg.pageid] = pg; });
      r.fulfill({ status: 200, contentType: 'application/json', headers: { 'access-control-allow-origin': '*' }, body: JSON.stringify({ query: { pages } }) });
    });
    await p.route('https://commons.wikimedia.org/**', r => {
      const q = new URL(r.request().url()).searchParams.get('gsrsearch') || ''; seen.push('commons:' + q);
      r.fulfill({ status: 200, contentType: 'application/json', headers: { 'access-control-allow-origin': '*' }, body: JSON.stringify(commons(q)) });
    });
    await p.route('https://geocoding-api.open-meteo.com/**', r => { seen.push('geo:' + new URL(r.request().url()).search); r.fulfill({ status: 200, contentType: 'application/json', headers: { 'access-control-allow-origin': '*' }, body: JSON.stringify({ results: [{ latitude: 36.17, longitude: -115.14 }] }) }); });
    await p.route('https://api.open-meteo.com/**', r => r.fulfill({ status: 200, contentType: 'application/json', headers: { 'access-control-allow-origin': '*' }, body: JSON.stringify(forecast()) }));
    await p.route('https://www.google.com/maps**', r => r.fulfill({ status: 200, contentType: 'text/html', body: '<html><body>map</body></html>' }));
    await p.route('https://docs.google.com/**', r => {
      const u = new URL(r.request().url());
      const cb = u.searchParams.get('tqx').match(/responseHandler:([^;]+)/)[1];
      const tab = u.searchParams.get('sheet');
      if (mode === 'private') return r.fulfill({ status: 200, contentType: 'text/html', body: '<!doctype html><html><body>Sign in - Google Accounts</body></html>' });
      let table;
      if (mode === 'nolodging') table = EVENTS;
      else if (mode === 'nohead') table = tab === 'Events' ? NOHEAD : LODGING;
      else table = tab === 'Events' ? EVENTS : tab === 'Lodging' ? LODGING : EVENTS;
      r.fulfill({ status: 200, contentType: 'text/javascript', body: `/*O_o*/\n${cb}(${JSON.stringify({ version: '0.6', status: 'ok', table })});` });
    });
  };
}

(async () => {
  const browser = await chromium.launch();
  const results = [];
  async function open(mode, query, opts = {}) {
    const ctx = await browser.newContext({ viewport: { width: opts.width || 390, height: 844 }, colorScheme: opts.dark ? 'dark' : 'light', locale: 'en-US', deviceScaleFactor: opts.shot ? 2 : 1 });
    const p = await ctx.newPage();
    const dialogs = [], errors = [], seen = [];
    p.on('dialog', dlg => { dialogs.push(dlg.message()); dlg.dismiss(); });
    p.on('pageerror', e => errors.push(String(e)));
    await routes(mode, seen)(p);
    await p.goto(PAGE + query);
    return { p, ctx, dialogs, errors, seen };
  }
  async function check(name, fn) { try { await fn(); results.push('PASS ' + name); } catch (e) { results.push('FAIL ' + name + ': ' + (e && e.message)); } }
  const q = `?s=${SID}&t=${encodeURIComponent('Vegas & Friends')}&f=Luis`;
  const noScroll = async (p, w) => { const sw = await p.evaluate(() => document.documentElement.scrollWidth); assert.ok(sw <= w, 'horizontal scroll ' + sw); };

  await check('plan looks like the app: rows in order, today, weather, city photo, chips; no costs', async () => {
    const { p, ctx, dialogs, errors, seen } = await open('ok', q, { shot: true });
    await p.waitForSelector('.day');
    assert.strictEqual(await p.textContent('#tripName'), 'Vegas & Friends');
    assert.strictEqual(await p.textContent('#barTitle'), 'Vegas & Friends');
    assert.strictEqual(await p.locator('.day').count(), 2);
    assert.match(await p.textContent('.day.today .dayhead h2'), /^Today · /);
    assert.match(await p.locator('.day').nth(1).locator('h2').textContent(), /^Tomorrow · /);
    const titles = await p.locator('.day.today .title').allTextContents();
    assert.deepStrictEqual(titles.map(x => x.slice(0, 12)), ['AA 1234 DFW ', 'Check in: Ar', 'Dinner at <i']);
    assert.deepStrictEqual(await p.locator('.day.today .ico').evaluateAll(ns => ns.map(n => n.dataset.icon)), ['flight', 'hotel', 'restaurant']);
    assert.strictEqual(await p.locator('.ms:not([data-icon]), .ms[data-icon=""]').count(), 0, 'icon without a picture');
    assert.strictEqual(await p.locator('.day.today .ico svg path').count() >= 3, true);
    assert.match(await p.locator('.day.today .row').first().locator('.subtitle').textContent(), /Dallas\/Fort Worth \(DFW\) · Transit/);
    await p.waitForFunction(() => /°/.test(document.querySelector('.day.today .wx').textContent));
    assert.strictEqual((await p.textContent('.day.today .wx')).trim(), '80° / 60°');
    assert.strictEqual(await p.getAttribute('.day.today .wx .ms', 'data-icon'), 'sunny');
    assert.ok(seen.some(x => x.startsWith('geo:') && /name=Las\+Vegas|name=Las%20Vegas/.test(x) && /countryCode=US/.test(x)), 'weather for Las Vegas, US');
    await p.waitForSelector('#hero.has-photo');
    assert.match(await p.textContent('#heroCredit'), /Las Vegas · Wikipedia/);
    const chips = await p.locator('.chip').allTextContents();
    for (const c of ['Day 1 of 2', '1 flight', '1 stay', 'Shared by Luis']) assert.ok(chips.some(x => x.includes(c)), 'chip ' + c + ' in ' + chips);
    const body = await p.innerText('main');
    for (const x of ['166', '250', '612']) assert.ok(!body.includes(x), 'cost shown: ' + x);
    assert.strictEqual(await p.locator('.title img, img[src="x"]').count(), 0, 'HTML from the sheet was not escaped');
    assert.deepStrictEqual(dialogs, []); assert.deepStrictEqual(errors, []);
    assert.match(await p.textContent('#updated'), /Updated just now/);
    await noScroll(p, 390);
    await p.screenshot({ path: path.join(out, 'web2_plan_light.png') });
    await p.evaluate(() => window.scrollTo(0, 0)); await p.waitForTimeout(200);
    await p.screenshot({ path: path.join(out, 'web2_top_light.png') });
    await ctx.close();
  });

  await check('tapping a flight opens its detail with the airline plane photo and a map', async () => {
    const { p, ctx, seen } = await open('ok', q, { shot: true });
    await p.waitForSelector('.day');
    const row = p.locator('.row', { hasText: 'AA 1234' });
    assert.strictEqual(await row.locator('.detail').isVisible(), false);
    await row.locator('> button').click();
    assert.strictEqual(await row.locator('.detail').isVisible(), true);
    const facts = await row.locator('.facts').textContent();
    for (const x of ['AA1234 · American Airlines', 'Seat12A', 'CabinMain', 'AircraftA321', 'ConfirmationABC123', 'Ends10:40 AM']) assert.ok(facts.includes(x), 'missing ' + x + ' in ' + facts);
    assert.match(await row.locator('.notes').textContent(), /bring snacks/);
    await row.locator('figure.photo.loaded').waitFor();
    assert.match(await row.locator('figcaption').textContent(), /American Airlines A321.*Jane Spotter · CC BY-SA 4\.0 · Wikimedia Commons/);
    assert.ok(seen.some(x => /plane\.jpg/.test(x)) && !seen.some(x => /x\/wrong\.jpg/.test(x)), 'cabin-interior photo should be skipped');
    assert.strictEqual(await row.locator('a[href*="flight%20status"]').count(), 1);
    await row.locator('[data-map]').click();
    const src = await row.locator('iframe.map').getAttribute('src');
    assert.ok(src.startsWith('https://www.google.com/maps?output=embed&q=DFW%20Airport'), src);
    await p.screenshot({ path: path.join(out, 'web2_detail_light.png') });
    await row.locator('[data-map]').click();
    assert.strictEqual(await row.locator('iframe.map').count(), 0);
    await ctx.close();
  });

  await check('a Wikipedia article that is not the place is not shown', async () => {
    const { p, ctx, seen } = await open('ok', q);
    await p.waitForSelector('.day');
    const row = p.locator('.row', { hasText: 'Dinner at' });
    await row.locator('> button').click();
    await p.waitForFunction(() => performance.getEntriesByType('resource').length >= 0);
    await p.waitForTimeout(400);
    assert.ok(seen.some(x => x.startsWith('wiki:Carbone')), 'looked up Carbone');
    assert.strictEqual(await row.locator('figure.photo.loaded').count(), 0, 'showed the "Carbon" article photo');
    assert.ok(!seen.some(x => /wrong\.jpg/.test(x)), 'downloaded the wrong photo');
    await ctx.close();
  });

  await check('stays tab: hotel photo, nights, call, safe links', async () => {
    const { p, ctx } = await open('ok', q, { shot: true });
    await p.waitForSelector('.day');
    await p.click('.tab[data-tab="stays"]');
    assert.strictEqual(await p.getAttribute('.tab[data-tab="stays"]', 'aria-selected'), 'true');
    const card = p.locator('.card');
    assert.strictEqual(await card.count(), 1);
    await card.locator('figure.photo.loaded').waitFor();
    assert.match(await card.locator('figcaption').textContent(), /Aria Resort and Casino/);
    assert.match(await card.locator('.when').textContent(), /3:00 PM → .* 11:00 AM · 1 night/);
    assert.strictEqual(await card.locator('a[href^="tel:7025907111"]').count(), 1);
    assert.strictEqual(await p.locator('a[href^="javascript"]').count(), 0, 'unsafe website link');
    assert.match(await card.locator('.notes').textContent(), /King bed/);
    assert.ok(!(await p.innerText('main')).includes('612'));
    await noScroll(p, 390);
    await p.screenshot({ path: path.join(out, 'web2_stays_light.png') });
    await ctx.close();
  });

  await check('transport tab: only flights and rides, with the plane photo', async () => {
    const { p, ctx } = await open('ok', q);
    await p.waitForSelector('.day');
    assert.strictEqual((await p.textContent('#nTransport')).trim(), '1');
    await p.click('.tab[data-tab="transport"]');
    const card = p.locator('.card');
    assert.strictEqual(await card.count(), 1);
    assert.match(await card.locator('h3').textContent(), /AA 1234 DFW > LAS/);
    await card.locator('figure.photo.loaded').waitFor();
    await ctx.close();
  });

  await check('dark mode uses the app dark colours, at small phone width', async () => {
    const { p, ctx } = await open('ok', q, { dark: true, width: 360, shot: true });
    await p.waitForSelector('.day');
    assert.strictEqual(await p.evaluate(() => getComputedStyle(document.body).backgroundColor), 'rgb(16, 20, 27)');
    assert.strictEqual(await p.evaluate(() => getComputedStyle(document.querySelector('.dayhead h2')).color), 'rgb(157, 189, 255)');
    await p.waitForSelector('#hero.has-photo');
    await noScroll(p, 360);
    await p.screenshot({ path: path.join(out, 'web2_plan_dark.png') });
    await p.evaluate(() => window.scrollTo(0, 0)); await p.waitForTimeout(200);
    await p.screenshot({ path: path.join(out, 'web2_top_dark.png') });
    await p.evaluate(() => window.scrollTo(0, 400));
    await p.locator('.row', { hasText: 'AA 1234' }).locator('> button').click();
    await p.locator('.row.open figure.photo.loaded').waitFor();
    await noScroll(p, 360);
    await p.screenshot({ path: path.join(out, 'web2_detail_dark.png') });
    await ctx.close();
  });

  await check('a sheet not shared by link says how to fix it', async () => {
    const { p, ctx } = await open('private', q);
    await p.waitForSelector('.state.warn', { timeout: 8000 });
    const tx = await p.textContent('.state.warn');
    assert.match(tx, /isn't shared yet/); assert.match(tx, /Anyone with the link/); assert.match(tx, /Ask Luis/);
    assert.strictEqual(await p.locator('#tabs').isHidden(), true);
    await ctx.close();
  });

  await check('no Lodging tab still shows the plan', async () => {
    const { p, ctx } = await open('nolodging', q);
    await p.waitForSelector('.day');
    assert.ok((await p.textContent('#content')).includes('Pool day'));
    await p.click('.tab[data-tab="stays"]');
    assert.match(await p.textContent('#content'), /No stays on this trip yet/);
    await ctx.close();
  });

  await check('header row Google did not detect', async () => {
    const { p, ctx } = await open('nohead', q);
    await p.waitForSelector('.day');
    assert.ok((await p.textContent('#content')).includes('AA 1234 DFW > LAS'));
    await ctx.close();
  });

  await check('no trip in the link', async () => {
    const { p, ctx } = await open('ok', '');
    assert.match(await p.textContent('#content'), /Open a trip link/);
    await ctx.close();
  });

  await check('bad sheet id is not requested', async () => {
    const { p, ctx } = await open('ok', '?s=../../evil');
    assert.match(await p.textContent('#content'), /Open a trip link/);
    await ctx.close();
  });

  await check('refresh keeps the last version, and open rows stay open', async () => {
    const { p, ctx } = await open('ok', q);
    await p.waitForSelector('.day');
    await p.locator('.row', { hasText: 'AA 1234' }).locator('> button').click();
    await p.unroute('https://docs.google.com/**'); await p.route('https://docs.google.com/**', r => r.abort());
    await p.click('#refresh');
    await p.waitForFunction(() => /Couldn't refresh/.test(document.getElementById('updated').textContent));
    assert.strictEqual(await p.locator('.day').count(), 2);
    assert.strictEqual(await p.locator('.row.open').count(), 1);
    await ctx.close();
  });

  await browser.close();
  console.log(results.join('\n'));
  if (results.some(r => r.startsWith('FAIL'))) process.exit(1);
})();
