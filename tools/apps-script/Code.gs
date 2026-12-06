/**
 * KL Travel Pro giveaway code redemption -- the live, server-side half of GiveawayCode
 * redemption (the app's offline checksum check only proves a code is a genuine KL Travel
 * giveaway code, never that it's still unclaimed; this is what actually enforces one
 * redemption per code).
 *
 * Deploy this bound to the "Travel Pro Codes" spreadsheet:
 *   https://docs.google.com/spreadsheets/d/1iejk_E-CUHsom3jGcQPV0xE7c4OAEpYhfppokhZQ1DQ/edit
 *
 * Setup (one-time, in the Apps Script editor -- Extensions > Apps Script from the sheet):
 *   1. Paste this whole file in as Code.gs (replacing the default myFunction stub).
 *   2. Deploy > New deployment > type "Web app".
 *   3. "Execute as": Me.  "Who has access": Anyone.
 *   4. Deploy, authorize when prompted (it's your own script touching your own sheet).
 *   5. Copy the "Web app URL" it gives you (ends in /exec) into KL Travel's
 *      local.properties as GIVEAWAY_REDEEM_URL=<that url>.
 *
 * Re-deploying after editing this file: Deploy > Manage deployments > edit (pencil) > New
 * version > Deploy. A fresh "New deployment" instead of this gives you a *different* URL and
 * breaks every app build still pointing at the old one.
 *
 * Request:  GET  <web app url>?code=AAAA-BBBB-CCCC-DDDD
 * Response: JSON, always HTTP 200 so the app can read the body on every outcome:
 *   {"ok": true}                            -- was "Available", now marked "USED"
 *   {"ok": false, "reason": "already used"} -- was already "USED"
 *   {"ok": false, "reason": "not found"}    -- no row with that code
 */

var SHEET_NAME = 'Codes';
var CODE_COL = 1;      // column A
var STATUS_COL = 2;    // column B
var REDEEMED_DATE_COL = 4; // column D ("Redeemed Date")
var AVAILABLE = 'Available';
var USED = 'USED';

function doGet(e) {
  return handle(e);
}

function doPost(e) {
  return handle(e);
}

function handle(e) {
  var code = normalizeCode((e && e.parameter && e.parameter.code) || '');
  if (!code) {
    return jsonResponse({ ok: false, reason: 'not found' });
  }

  // LockService makes the read-check-write below atomic across concurrent requests, so two
  // people racing to redeem the same code can't both get "ok": true.
  var lock = LockService.getScriptLock();
  lock.waitLock(10000);
  try {
    var sheet = SpreadsheetApp.getActiveSpreadsheet().getSheetByName(SHEET_NAME);
    if (!sheet) {
      return jsonResponse({ ok: false, reason: 'not found' });
    }
    var lastRow = sheet.getLastRow();
    if (lastRow < 2) {
      return jsonResponse({ ok: false, reason: 'not found' });
    }
    var codes = sheet.getRange(2, CODE_COL, lastRow - 1, 1).getValues();
    for (var i = 0; i < codes.length; i++) {
      var rowCode = normalizeCode(codes[i][0]);
      if (rowCode === code) {
        var row = i + 2;
        var status = String(sheet.getRange(row, STATUS_COL).getValue() || '').trim();
        if (status === USED) {
          return jsonResponse({ ok: false, reason: 'already used' });
        }
        sheet.getRange(row, STATUS_COL).setValue(USED);
        sheet.getRange(row, REDEEMED_DATE_COL).setValue(new Date());
        return jsonResponse({ ok: true });
      }
    }
    return jsonResponse({ ok: false, reason: 'not found' });
  } finally {
    lock.releaseLock();
  }
}

function normalizeCode(raw) {
  return String(raw).trim().toUpperCase().replace(/[^0-9A-F]/g, '');
}

function jsonResponse(obj) {
  return ContentService.createTextOutput(JSON.stringify(obj))
    .setMimeType(ContentService.MimeType.JSON);
}
