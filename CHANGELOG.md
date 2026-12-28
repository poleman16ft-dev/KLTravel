# KL Travel changelog

Every change gets a new number. App: major.minor.patch (new feature = minor, fix = patch). Template: major.minor (new or renamed columns/tabs = major, small additions = minor). Files are named with the version, e.g. KLTravel_v1.9.0.apk and KLTravel_Template_v2.4.xlsx.

## App 5.18.0 - 2026-12-27
**Transportation shows how long each trip takes.**
- Every flight, train, bus, boat and drive shows its time ("Flight time 15h 45m", "Trip time 2h 30m") on its card and its detail screen.
- Flight times count both airports' time zones, so DFW 11:40 PM to Taipei 5:25 AM shows 15h 45m in the air, not 5h 45m. Time zones for all 4,009 airports are now in the built-in airport table (mwgg/Airports, MIT licence).
- Connecting flights get a card in Transportation and on each flight's detail screen. It lists each flight's time, each layover, and the total trip time (for example DFW → TPE → MNL: 15h 45m + 3h 5m layover + 2h 10m = 21h). A hotel stay in between starts a new trip.
- If an arrival time is missing, that leg shows "?" and the card says what to add (End Time, or "arrives 5:25 AM" in Notes).
- Tests: TripTimesTest, JourneyCardTest.

## App 5.17.3 - 2026-12-27
- Each time the app opens it looks on GitHub for a newer version. Not for Google Play installs.
- New setting: download and install automatically (the default), just check and tell me, or off.
- New matching KL crown logo.

## App 5.17.2 - 2026-12-27
- New look for the crown logo and app icon: the letters, blue color, glow and crown now match across all the KL apps. Same logo on the setup welcome step.

## App 5.17.1 - 2026-12-13
**Fixes found by testing a real Geoapify key, and the free Geoapify option on iPhone too.**
- Drive times with a Geoapify key no longer use its "approximated" traffic, which made a 2 hour drive show 3 h 23 m. They are now free-flow times with no traffic.
- Airport names and codes are looked up as airports, so a route to "DFW airport" or "TPE airport" no longer lands in Missouri or Tajikistan.
- Airport codes now come from a built-in table of the 4,009 airports with scheduled flights (OurAirports, public domain), so "DFW", "LAS airport" or "Taoyuan Airport (TPE)" go to the exact airport. Live testing showed Geoapify sent "LAS airport" to Las Trancas Airport, California, and a bare "TPE" to Tajikistan.
- Geoapify has no lounge list, so the lounge card now says so and points to the Google Maps button.
- iPhone: catches up with 5.17.0 and these fixes. A free Geoapify key in Settings > Maps key does travel times, place search (Planner) and Wikipedia photos; lounges open in Google Maps; sign-up steps are in Setup and Settings.
- Tests: GeoapifyTest, AirportsTest (Android); GeoapifyTests (iPhone).

## App 5.17.0 - 2026-12-13
**Free maps option: Geoapify, no card needed (Android).**
- Paste a free Geoapify key into the Maps key box and place search, routes, maps and lounge search use Geoapify instead of Google. A Google key (starts with AIza) still works as before.
- Photos with a Geoapify key come from Wikipedia, so only well-known places have one. Driving times use Geoapify's estimated traffic, not live traffic; transit times are approximate.
- New "Search lounges in Google Maps" button (free, no key).
- Sign-up steps are in first-run setup, Settings and the README.
- Tests: GeoapifyTest.

## App 5.16.0 - 2026-12-11
**New app icon and logo: King Louie's "Travel" logo with the crown (Android and iPhone).**
- The launcher icon is now the full wide logo: glossy blue "Travel" with the jeweled gold crown on the T, on light grey. On Android it sits inside the adaptive-icon safe zone, so round, squircle and square shapes show the whole logo; the iPhone app icon is the same picture. A 512 x 512 Play Store icon and the full-size logo come with this build (not uploaded to Play).
- The same logo now sits at the top of the setup welcome step in both apps (Android didn't show a logo there before).
- Tests: LauncherIconTest checks the new 432 x 432 foreground keeps the crown and letters inside every icon shape and that the in-app logo is the wide one; SetupIntroTest checks the welcome step shows the logo. iPhone: AppTests checks the logo and the version.

## App 5.15.0 - 2026-12-05
**New app icon: TRAVEL with the crown.**
- The launcher icon is now glossy blue "TRAVEL" letters with the gold crown (from King Louie's GOALS logo) hanging off the top-left corner of the T, on white. It stays inside Android's safe zone, so round, squircle and square icon shapes all show the whole word. A 512 x 512 Play Store icon and a full-size logo come with this build (not uploaded to Play).
- Tests: LauncherIconTest checks the icon is the adaptive icon on white and the new foreground is 432 x 432 with its artwork inside the safe zone.

## App 5.14.1 - 2026-11-30
**Hotel check-in comes after the flight that gets you there.**
- Caesar Park Taipei showed "Check in 3:00 PM" above EVA BR278, which lands in Taipei at 9:20 PM. With no check-in time on the sheet, check-in is still 3:00 PM unless a flight lands that day later than that; then it's an hour after landing, rounded up to the quarter hour (10:30 PM here). Timeline, Transport and Lodging all use the same time; Lodging says "(after your flight lands)". A check-in time typed on the sheet always wins.
- Tests: LayoverTest's Philippines sheet checks Caesar Park checks in at 10:30 PM after BR278, The Strings keeps 3:00 PM, and days without a late landing stay at 3:00 PM.

## App 5.14.0 - 2026-11-30
**Pictures on Timeline, Transport and Activities.**
- Any row that has a picture on its detail screen now shows it on the row too: the place photo for activities and restaurants, the hotel photo for check-in and check-out, and the plane, ferry, train or your own photo for transport. Lodging's cards already had theirs. Rows only show a picture that loaded (no "no photo found" text in the lists), and it uses the same saved copies as the detail screen. A finished row shows its picture when you open it.
- Tests: RowPhotoTest (3 tests): which picture each kind of row uses, rows showing a picture only when there is one, and a finished row showing it once opened.

## App 5.13.3 - 2026-11-29
**People count moves to the Group button; a short connection is no longer called an overnight stopover.**
- The number of people the trip is shared with now shows on the **Group** (people) button instead of the Share button.
- The 2h 30m Taipei connection (BR49 → BR184) said "Stopover in TPE ... Overnight stopover with a hotel stay in between." because the Tokyo hotel's check-in later that day was on the same date. A hotel now only counts when its check-in falls inside the layover or the layover runs through the night after its check-in day, so the Taipei card is a normal connection again and the Caesar Park night in March is still a stopover.
- Tests: GroupAllTripsTest checks the number sits on Group and not on Share. LayoverTest's Philippines sheet now includes The Strings Tokyo check-in (3:00 PM Feb 23) and checks it isn't treated as a stay during the Taipei connection.

## App 5.13.2 - 2026-11-26
**A receipt's total is the bill plus the tip -- never the tip.**
- A Luchini Speakeasy check ($50.94, $15.00 tip, $65.94 written in) would have come in as $15.00: read in columns, the tip landed right after the second "TOTAL:". Now a later total can't be smaller than the bill, and when three amounts add up (bill + tip = total) the total is used wherever the phone put them. A tip written on the gratuity line with no total written is added to the bill. If the handwriting can't be read, the printed bill is used.
- Tests: CheckNumberNotTotalTest gains 3 tests (the Speakeasy check read in columns, with and without the handwriting; the tip added line by line; cash and change never mistaken for a tip).

## App 5.13.1 - 2026-11-26
**Receipt scans take the total, not the check number.**
- A Luchini Italian check (MGM Grand) came in as $3,861,329.00 -- its check number. Phones often read a receipt in two columns (all the labels, then all the values), so the line after "TOTAL:" was the check number. When a receipt has prices with cents, the total now must have cents too, so check, table, room and phone numbers are never taken. The last total still wins, so a handwritten total with the tip ($254.58) beats the printed one ($214.58). Tip-guide lines ("20%-39.60") are never the total.
- A restaurant check (a table number plus a tip or gratuity line) is now filed as **Food**, even when it's at a hotel (it was guessed as Lodging).
- Tests: CheckNumberNotTotalTest (5 tests): the check read in columns and line by line, without the handwriting, a yen receipt with no cents, and a hotel bill staying Lodging.

## App 5.13.0 - 2026-11-26
**Dark mode option.**
- **Appearance at the top of More:** Dark mode -- Match phone / Light / Dark. "Match phone" (the default) works as before; Light or Dark keeps the app that way whatever the phone is set to. The status bar and navigation bar icons follow the choice too. Saved on the phone.
- Tests: DarkModeOptionTest (3 tests): the default and saving, the section at the top of More switching the colors, and Light winning when the phone is dark.

## App 5.12.0 - 2026-11-26
**DM Sans everywhere, "Didn't do it", and finished events fold away.**
- **One font for everyone: DM Sans.** King Louie wanted his phone's font (Samsung's own, which apps aren't allowed to include), so he picked DM Sans from samples of his timeline. Every screen now uses it on every phone. It's free (SIL Open Font License, in assets/DM_SANS_LICENSE.txt). Characters it doesn't have (Japanese, ₱, arrows) still show in the phone's own font.
- **"Didn't do it"** at the bottom of every event's details. It's saved as "Skipped" in a new **Status** column on the trip sheet's Events tab, so the whole group sees it; "Undo" puts it back. A skipped event shows struck through with "Didn't do" on the Timeline, Transport and Activities. The Status heading is added to older trip sheets automatically.
- **Finished events fold into their own closed row** as soon as they end (at their end time; with no end time, an hour after they start; with no time, at the end of the day). The closed row shows ✓ "Finished" (or ✗ "Didn't do"), the time and the title; tap it to open it, "Fold" closes it again. On the Timeline, Transport and Activities. Whole past days still fold as before.
- **Lodging:** a stay you've checked out of folds into one closed row ("Checked out Nov 28"); tap to open, "Fold" to close.
- Tests: FinishedAndSkipTest (8 tests): when an event counts as over, folding and opening a finished event, upcoming events not folded, "Didn't do" on folded and open rows, the details screen's Didn't do it and Undo, Status read from the sheet and shared, the Status cell written after adding its heading, and DM Sans on every text style.

## App 5.11.2 - 2026-11-22
**Booking emails fill in their total, and foreign costs look right in the sheet.**
- **Cost from the email's total** (King Louie: "Didn't pick up cost when auto making the activity"): when an email search makes a booking with no cost (an email no reader knows, the AI reader, or the subject-only fallback), KL Planner now takes the email's total -- "Total: ¥32,560", "(¥32,560 total)", "合計 ¥32,560", "Grand total PHP 3,400" -- with its currency. If there's no labelled total it uses the only price in the email; with several prices and no total it leaves Cost blank rather than guess. A cost a reader already found is never replaced.
- **Foreign costs in the sheet show their own currency:** the template's Cost column is formatted in dollars, so ¥32,560 showed as "$32,560.00". Adding or editing a row with a currency other than USD now formats that Cost cell in it ("¥36,146").
- **Cebu Pacific bookings** now fill in the amount actually charged, in pesos (PHP 19,430.64), on the booking's first flight, marked paid on the email's date. Before, Cost was left blank because it wasn't in dollars.
- **Paid dates show as dates** when a row is edited (the new Paid column on older tabs had no date format, so it showed "46348").
- King Louie's Ginza Steak dinner row: Cost set to ¥36,146 (¥32,560 + ¥300 seating + 10% service), and the rickshaw's and dinner's costs formatted in yen (done by Claude in the sheet).
- Tests: CostFromEmailTest (5 tests): finding the total in many forms (and not guessing between several prices), a restaurant email with no reader getting ¥32,560 JPY, a cost already read is kept, the labelled reader unchanged, and the yen format sent to the sheet.

## App 5.11.1 - 2026-11-22
**Fix: the rickshaw's yen showed as "$25,000.00".**
- **Cause:** editing the Tokyo rickshaw saved "JPY" into column P of the Events tab, but that older tab had no "Currency" heading yet (only adding a new row added the headings), so KL Travel didn't know column P was the currency and treated 25000 as dollars.
- **Editing a row now adds the "Currency" and "Paid" headings first**, the same way adding a row does.
- **KL Travel also reads a currency code from that column on an older tab** with no heading yet (Events column P, Lodging column M), only when it really is a currency code.
- King Louie's Philippines 2027 sheet already has its Currency/Paid headings now (added by Claude), so the rickshaw shows "¥25,000 (≈ $…)" after the next sync even before updating.
- Activities shows prices the same way as the timeline (it uses the same row); the Feb 23 activities have no cost in the sheet, which is why none showed there.
- Tests: CurrencyHeadingFixTest (3 tests: editing adds the headings first, a tab that has them isn't rewritten, JPY read from the unlabelled column) and ActivitiesPriceTest (a Tour on the Activities list shows ¥25,000 (≈ $165.00)).

## App 5.11.0 - 2026-11-22
**Costs in any currency, shown converted to yours.**
- **Currency next to Cost** on the Activity, Travel and Lodging forms (USD, JPY, PHP, TWD, EUR and more). A cost with no currency is in your "Show costs in" currency.
- **"Already paid"** under Cost, with the day it was paid. Not paid yet (pay at the event) = converted at **today's rate**. Already paid = converted at **that day's rate**, saved for good so it never changes and works offline.
- **Travel settings > Costs > Show costs in** (USD by default). A cost in another currency shows both, like "¥25,000 (≈ $166.25)", on the timeline card, the item's details (with "Not paid yet · converted at today's rate" or "Paid 2026-11-19 · converted at that day's rate") and the Lodging card.
- **Trip sheet:** new "Currency" and "Paid" columns after the last column of the Events and Lodging tabs, added to older trip sheets automatically the next time KL Planner writes to them. A currency typed into the Cost cell itself ("25000 JPY", "¥25,000") is also understood.
- **Expenses budget** now adds planned costs up in US dollars (converted), instead of adding yen as dollars. A cost whose rate isn't known yet (offline, first time) is left out until it is.
- **Emails:** the labelled-booking reader and the Claude reader now fill in the currency, and "Paid" when the email says it's already paid ("Pay on-site" stays not paid). The Asakusa tour comes in as ¥20,000, not paid.
- Shared trips (trip files) keep each cost's currency and paid day.
- **Expenses in your currency too** (King Louie: "Expenses too"): with "Show costs in" set to something other than USD, every Expenses amount shows both, like "$166.00 (≈ ₱9,628.00)" (expenses are still kept in US dollars).
- Privacy policy: the currency row now covers converting trip costs.
- Tests: CurrencyCostTest (8 tests): codes, symbols and formatting; planner rows writing and reading Currency/Paid; an older Events tab getting the two columns; KL Travel reading them (or a currency in the Cost cell) and sharing them; today's rate vs the paid day's rate and the USD budget; another "Show costs in" currency; saved past rates; the form's currency picker and Already paid. ExpensesInShowCurrencyTest: Expenses amounts in the chosen currency. LabeledBookingTest checks the currency and not-paid.

## App 5.10.0 - 2026-11-19
**Booking emails written as "Label: value" lines are read properly.**
- **New reader for labelled booking emails** from any sender: tours, cars, classes and other small booking sites that send lines like "Reservation ID: 5939341", "Date: February 24, 2027", "Start time: 09:00". Japanese full-width colons ("Date：") work too, and so do values on the line below their label.
- **King Louie's Asakusa tour (urkt.in)**, which had come in as just its subject, now reads as: Feb 24, 2027, 9:00 AM to 10:00 AM (from "[60 minutes]"), Tour, "Enjoy the history and culture of Asakusa! Very popular downtown tour plan!", confirmation 5939341, cost 20000, notes "2 people · Total 20,000 JPY · Payment: Pay on-site".
- **Careful with look-alikes:** it only reads an email that has both a booking ID and a date in labelled lines. "Total: 2" is read as people, not a price (a price needs money in it). The customer's own Address next to Name/Phone/Email is not used as the tour's place. Cancellations are still skipped, and senders with their own reader (OpenTable, Expedia...) are unchanged.
- Tests: LabeledBookingTest (4 tests): the Asakusa email, plain colons with a meeting point and "(2 hours)", ordinary emails and cancellations left alone, and known senders unchanged.

## App 5.9.0 - 2026-11-19
**Email search keeps going when the phone's connection blips.**
- **Tries again by itself:** when the internet drops for a moment, or a server is slow, during an email search, folder list or Outlook sign-in, KL Travel waits 2 seconds and tries again, then 5 seconds and once more. One blip no longer ends the search. This covers the "Unable to resolve host login.microsoftonline.com" and Gmail's "Lost folder connection to server" errors.
- **Nothing is sent twice:** a read is always retried. Something that sends data (like the Outlook sign-in refresh) is only retried when it never reached the server.
- **Plain messages when it still fails**, instead of "Network problem: ...":
  - no internet: "Couldn't reach login.microsoftonline.com -- your phone had no working internet just then (tried 3 times). Check Wi-Fi or mobile data, turn off any VPN, ad blocker or Private DNS that might block it, then try again."
  - too slow: "... took too long to answer (tried 3 times). Try again on a stronger connection, or add a keyword (like the confirmation number) so fewer emails are read."
  - dropped: "The connection to imap.gmail.com dropped (tried 3 times). Check your internet and try again."
- A wrong password, a missing folder and other real answers are not retried.
- Tests: NetRetryTest (5 tests): no internet is tried 3 times and explained, a POST is retried only if it never reached the server, a refused connection, a blip that clears up, and Gmail's dropped folder connection (a wrong password isn't retried).

## App 5.8.0 - 2026-11-17
**Group: battery with an icon, how old it is, and kept up to date.**
- **Battery icon** next to each person's battery on the Group screen. It fills like the status bar's and turns into a red alert icon at 5% or below.
- **Shows how old it is:** "36% · 3 h ago", so an old number is easy to spot.
- **Kept up to date while the app is open:** when KL Travel opens, your battery goes to every trip you're on the group map of. While it's open, it goes again after it moves 5 points or more, never more than every 10 minutes. Only the battery and its time are written, not your location. Google Maps sharers get fresh battery now too (before, it only went out with a spot or a ping).
- New "Battery at" column on the trip sheet's Group tab (added to older Group tabs automatically). Older rows without it use their Updated time.
- Privacy policy: the Group row says the battery level is updated while the app is open.
- Tests: GroupBatteryFreshTest (5 tests): when the battery is sent (on open, then 10 minutes and 5 points), nothing sent when not on the map or not signed in, the "· 3 h ago" text and the new column (older tabs still read), sending a spot stamps the battery time, and the card's icon and text.

## App 5.7.0 - 2026-11-17
**KL Travel Pro has its own section in More.**
- **More > KL Travel Pro** (new section at the bottom of More): Go Pro ($5), Restore purchase and the giveaway code box, moved out of Travel settings.
- The Pro screen also says what Pro gives you (no ads anywhere, one $5 payment, everything else the same) and what happens on a new phone: a Play purchase comes back with the same Play account (by itself, or with Restore purchase), and a giveaway code works only once.
- Travel settings no longer has the Pro card; its line in More now reads "Trips, maps, alerts and flights".
- Tests: ProSectionTest (4 tests): the KL Travel Pro section and entry in More, opening the Pro screen from it, Pro gone from Travel settings, and the screen when Pro is active.

## App 5.6.0 - 2026-11-12
**Your own KL Master Config: setup loads from (and saves to) a private sheet in your Google Drive.**
- **Sign in with Google is now the first thing in setup.** KL Travel looks in your Google Drive for your own "KL Master Config" spreadsheet. If you don't have one, it makes one for you, private to you (it is never shared).
- **The sheet has the KL standard tabs:** Projects, Keys, Accounts, and a "KL Travel" tab with Setting/Value rows (google_account, project_name, project_id, package_name, sha1, api_key, web_address, notes, plus flight_provider, flight_key and version).
- **What the app already knows goes into the sheet's blank cells:** your Google email, the app's package name, version and signing SHA-1, the web page address, and your Google Maps and flight keys. Keys go only in the KL Travel tab, never in Projects, Keys or Accounts. On Projects, the KL Travel row is added or filled in, and Version moves up when you install a newer app.
- **What the sheet has fills the app's blank settings:** the Google Maps key, flight key and flight provider. Anything you typed in the app is never replaced. A key in the sheet that doesn't look right is never used.
- **Setup asks only for what's still missing.** A step whose value is already saved shows "Already set. Nothing to do here," with a Change it button.
- **Travel settings > Your saved setup:** "Check my setup sheet" (this one does use the sheet's values even where the phone has one) and "Open my KL Master Config".
- **Plain-language messages** when the sheet isn't shared with the signed-in account (wrong account?), when the Google Sheets or Drive API isn't turned on, when Google didn't give permission, when sign-in has expired, or when there's no internet. KL Travel keeps working either way.
- **After the first check, the sheet isn't needed again.** On start the app only checks when it's signed in and knows something new (a new key or a new version).
- Privacy policy: new "KL Master Config" row.
- Tests: MasterConfigTest (11 tests): making the sheet when it's missing, using the one that exists (no duplicate), never overwriting sheet values, Version moving forward, the first-tab fallback (and not reading another app's tab), every error message, the merge rules, the start-up check not repeating, the app keeping working when Google fails, setup starting with Sign in with Google and skipping a step that's already filled, and the settings check button.

## App 5.5.3 - 2026-11-12
**Set up with Claude: explained for beginners, and Claude asks for screenshots.**
- **Claude starts by explaining, in plain words,** before any steps:
  - What's being set up and why: the Google Maps key (like a password that lets the app show maps, routes, hotel photos and lounges), the optional flight key, and the trip sheet.
  - What Google Cloud is.
  - What to have ready: your personal Gmail, a card (it explains why first), your phone with KL Travel, and about 15 to 20 minutes.
  - That it stays free.
  - During each step, it says in one line why before how.
- **Screenshots instead of guessing:** whenever Claude can't see your screen or isn't sure what you're looking at, it asks for a screenshot and tells you how to take one (Power + Volume down on Android, Windows + Shift + S on a PC, Cmd + Shift + 4 on a Mac) and attach it. It also asks when something looks different from what it described or you're stuck. It never repeats a key, card number or password it sees in one.
- **Claude's helpers come first:** Claude asks (with tap choices) whether you're on a computer or phone and which Claude plan you have.
  - **Computer:** it walks you through installing the free Claude desktop app.
  - **Paid plan (Pro, Max, Team or Enterprise):** it also walks you through adding Claude in Chrome (Add to Chrome, sign in, pin, allow), then does the Google steps for you.
  - **Free plan:** it explains that Claude in Chrome needs a paid plan, so it guides you step by step instead. Upgrading is optional.
  - **Phone:** it says a computer is easiest, and lets you continue on the phone or switch.
- Tests: 1 new.

## App 5.5.2 - 2026-11-11
**Setup works for someone who has never used Google Cloud or Claude.**
- **Google Cloud steps rewritten from zero** (setup wizard, Travel settings > How to get a key, and the step-by-step guide):
  1. Sign in with your personal Gmail. The first visit asks for your country and the Terms of Service (tap Agree and continue).
  2. Create the project. **No organization needed:** leave it on "No organization", since personal accounts don't have one. Then check KL Travel is picked at the top.
  3. Billing from scratch: Link a billing account > Create billing account > Individual.
  4. Turn on the three APIs, then create the key and restrict it.
  - A new **Stuck?** step covers "You don't have permission" or "organization policy" (you're in a work or school account) and billing showing no project.
- **Why Google needs a card if it's free,** wherever setup asks for one: a tap-to-open answer in the wizard and in Settings, plus a line in the guide, the billing step and the Planner's billing card.
  - Google only runs Maps on projects with a billing account, even inside the free amount.
  - The card proves a real person owns the key and says who pays if use ever goes over the free amount.
  - The free monthly amounts are far more than a trip app uses, and Keep Google free's daily caps and a $1 budget alert make sure it stays free.
  - A small temporary card hold may show and drops off.
  - A free trial never charges by itself when it ends.
- **Set up with Claude, when Claude isn't ready yet:** when you come back from Claude, KL Travel asks "Did Claude open with your setup?". **I got an error** shows how to get Claude ready:
  - **Get the Claude app** (opens Google Play), or **Use Claude in the browser**.
  - Sign in or sign up (Continue with Google is quickest; the free plan is enough).
  - **Try again**, or paste the setup steps, which are already copied.
  - If nothing on the phone can open Claude, the help shows right away. If you come back with Claude's setup link already copied, it's used straight away.
- **Answers for Google's "Welcome" questions,** which show the first time a Maps API opens (Submit stays gray until each is answered): industry Student or hobbyist; services Get directions & trip planning and Add place details on a map; approach Full code; platforms Android and Web; framework Compose. Any answers work, and Skip for now does too. They're in the Enable three APIs step, the guide and the Claude prompt.
- **"Use the app" bar:** the steps now say to tap **Not now**. That bar sends you to the Google Cloud app, which can't do setup.
- **Step 1 is no longer a dead end on a phone:** setup links (Open Google Cloud, Create project, Open billing, the API buttons) always open in your web browser. Before, a phone with the Google Cloud app opened that app, which can't accept the terms, create a project or set up billing.
- The Claude prompt now explains the card before asking for it. Its daily caps now match Keep Google free (100 place searches, 150 routes, 200 map loads a day). Before, it said "about 300 a day", which for place searches would have gone over Google's free 5,000 a month.
- Tests: 9 new.

## App 5.5.1 - 2026-11-11
Fix: **"Add a Google Places API key in Planner settings first"** when you already gave KL Travel your Google Maps key.
- The Planner (Add to trip > **Find address from name**, and Create & fix trips filling in hotel addresses) now uses your **KL Travel Google Maps key** from Travel settings. That key already covers Places API (New), so you only enter one Google key, the same way the flight key already worked.
- Planner settings > Lookups now shows "✓ Place lookups use your KL Travel Google Maps key" instead of an empty box. **Use a different key** is still there if you want a separate one, and a key typed there wins.
- With no Google key anywhere, the message now says where to add it: your Google Maps key in Travel settings.
- Tests: 4 new, including Find address from name for "portillo's dfw" working with only the KL Travel key.

## App 5.5.0 - 2026-11-11
**Confirmation screenshots on anything that can have one.**
- **Add screenshot** on every event's details (flights, dinners, tours, rides, anything) and on every Lodging card. Add booking confirmations, boarding passes, tickets or QR codes from your gallery, several at once, up to 10 per item. Android's photo picker is used, so no photo permission is needed.
- **See them anytime, even offline:** thumbnails right on the item. Tap one for full screen. Pinch or double-tap to zoom, swipe between screenshots, and the screen goes to full brightness so a QR code or barcode scans at the gate. You can delete any of them.
- **Timeline marker:** rows with a confirmation screenshot show a small ticket icon.
- **They stay attached:** they follow the confirmation number, so they stay put if you edit the row in your sheet. A hotel's check-in, check-out and Lodging card share the same screenshots.
- **Private:** on this phone only. Never written to your sheet, never in a trip share, the web link or a backup file. Deleting a trip deletes its screenshots.
- Privacy policy: a new line under "What the app stores on your phone".
- Tests: 6 new.
  - Keys survive edits and are shared by check-in and check-out.
  - Pictures are saved upright and scaled, kept per trip, with the 10-per-item limit.
  - Non-pictures are skipped, and delete only touches its own files.
  - Screenshots are removed with the trip.
  - Add, view and delete work on screen, with the timeline marker.
  - They're never in shares, the web page or backups.

## App 5.4.1 - 2026-11-11
**The web link now looks like the app, with pictures.** (The app itself is unchanged apart from the privacy policy.)
- **Same look as KL Travel:** the app's colours in light and dark, its icons, and timeline rows with time, icon, title and place, under "Today · Wed, Nov 11" / "Tomorrow · ..." day headings. Tap a row to open its details: photo, flight, cabin, seat, aircraft, address, getting there, confirmation, notes, and Directions, Show map, Flight status, Google Maps buttons.
- **Pictures, no keys needed:**
  - A big photo of the destination city at the top.
  - Hotel and place photos from Wikipedia, only when the article is clearly about that place. A wrong match like "Carbon" for "Carbone" is skipped.
  - The airline's actual plane type from Wikimedia Commons, picked the same way as the app's Transport photos, with the photographer credited.
- **Tabs like the app:** Plan, Stays (photo cards with nights, Call and Website) and Transport (flights and rides with plane photos).
- **Weather on each day** for the next 16 days, for the city you're staying in, from the same free service the app uses (°F in the US).
- **Trip summary chips:** "Starts in 12 days" or "Day 2 of 4", number of flights and stays, and who shared it. A Share button sends the page on, and Refresh is next to it.
- **Maps** load only when you tap Show map.
- Icons are built into the page, so they never break if a font doesn't load.
- Checked live on poleman16ft-dev.github.io in Chrome. Wikipedia and Commons now serve photos from thumb.wikimedia.org, so the page allows that address too (it would have blocked every photo otherwise).
- Privacy policy: the "Web link" row now says the visitor's browser looks up pictures (Wikipedia, Wikimedia Commons) and weather (Open-Meteo) by place name.
- Tests: the page's browser tests, now 12 checks:
  - photos load, and the wrong Wikipedia match and the cabin-interior plane shot are skipped
  - weather, the tabs, the map button, dark mode at small phone width
  - no costs, sheet text can't inject code, a private sheet, no Lodging tab, offline refresh.

## App 5.4.0 - 2026-11-10
**Share a trip with people who don't have KL Travel: a web link.**
- **Timeline > Share > Share a web link (no app needed).** It sends a link like `https://poleman16ft-dev.github.io/KLTravel/?s=...&t=Vegas&f=Luis`. It opens in any phone or computer browser and shows the trip day by day, today highlighted, with times, addresses, confirmations, seats and notes, plus Directions, Map and Flight status links, and where you're staying.
- **Always up to date.** The page reads your trip sheet each time it opens and every 5 minutes, so your changes show without sending a new link.
- **Costs are never shown** on the page. No keys, accounts, expenses, packing list, documents or Group locations either.
- Like app-to-app sharing, it needs your sheet shared "Anyone with the link: Viewer". The share screen checks first and offers the one-tap fix. If the sheet isn't shared, the link can't be sent (except when the check can't run offline). If someone opens a link to a sheet that isn't shared, the page tells them how to ask you to fix it.
- **Sharing with someone who has KL Travel** now also includes the web link in the message, for anyone in the chat who doesn't have the app.
- The page itself is `web/index.html` in the project. Upload it once to GitHub (see the steps that came with this version).
- Privacy policy: new "Web link" row.

Also fixed (More > Group): **Save link** stayed gray when sharing location through Google Maps.
- **Paste the whole message.** Texting the link to yourself (needed for "Until you turn this off") adds words like "See my real-time location on Maps:". The app used to refuse anything but the bare link. Now it finds the link in whatever you paste and shows "Found the link: ...". Trailing dots or brackets are ignored, and http is fixed to https.
- **The gray button says why:**
  - "No Google Maps link found. It starts with https://maps.app.goo.gl/" when nothing pasted is a Maps link.
  - "To save it, connect your Google account first (Planner settings ...)" when Google isn't connected.
- Tests: 11 new.
  - Group: the exact link that wouldn't save, pasted alone and inside a text message, plus the reasons shown.
  - Web link: building it, the share screen (shared, private, offline), the web link in app shares, and the page itself in a real browser. That covers a normal trip, a sheet that isn't shared, no Lodging tab, sheet text that tries to inject code, offline refresh, dark mode and phone width.

## App 5.3.2 - 2026-11-10
- **Set up with Claude: questions you tap, not text you might miss.** Claude now asks each setup question with buttons (flight updates Yes / No, currency, lounge cards where you can pick several, make a trip sheet or use yours), one at a time, before it starts. Only the trip name is typed.
- When Claude needs you to do something only you can (sign in, accept terms, enter your card), it gives you a **Done** button to tap so it carries on. Without a browser, each step ends with **Done** / **It didn't work**.
- If Claude has no buttons, each question is on its own bold line with numbered answers you can reply to with one number.
- Tests: the setup prompt asks with tappable choices, never in one paragraph.

## App 5.3.1 - 2026-11-10
Fixes for the 3 Google Play Console recommendations.
- **Edge-to-edge on Android 15 and newer.** The app draws behind the status bar, navigation bar and camera cutout, and now keeps everything clear of them:
  - Fixed: the **More** menu, **Group** and the four **Planner** pages (Add to trip, Email import, Create & fix trips, Planner settings) had their first line under the status bar.
  - Landscape: content stays clear of a side camera cutout and a side 3-button navigation bar.
  - Typing in Planner pages: the page now moves up above the keyboard instead of the keyboard covering the field.
  - Setup screens clear the cutout and keyboard too. Status and navigation bar icons follow light and dark mode. In dark mode the app's background is now dark from the first frame.
- **No deprecated edge-to-edge calls.** The old `statusBarColor` theme setting is gone. Libraries updated: Compose 2025.10, AndroidX Activity 1.10.1 and Core 1.16.0, Google ads 24.6.0, Google consent 4.0.0. KL Travel's own code makes none of the deprecated calls. Any left are inside Google's libraries (ads, consent, ML Kit receipt scanning, and AndroidX on Android 14 and older only), which KL Travel can't change.
- **R8 optimization.** Release builds already used the optimizing rules; the two keep rules that kept whole libraries (email and encryption) are replaced with narrow ones, so R8 can optimize them too. Checked with the real R8 on a test mailbox and encrypted data (`tools/r8-keep-check`).
- Unchanged: permissions (still no background location), real AdMob IDs.
- Tests: 8 new (each main screen clear of the status bar and a cutout, top bars not doubled, setup screen, no deprecated APIs in code or themes, edge-to-edge switched on before drawing, optimized R8 with no blanket keeps).

## App 5.3.0 - 2026-11-10
**Set up with Claude now has Claude do the setup for you**, not just explain it.
- Claude does every step itself when it can use your browser (Claude in Chrome on a computer works best): it makes the Google Cloud project, turns on Routes API, Maps JavaScript API and Places API (New), makes and restricts your Maps key and sets daily limits so it stays free, gets an AeroDataBox flight key, and copies and shares your trip sheet.
- It only stops for what only you can do: signing in, accepting terms, typing your card for Google billing, a CAPTCHA, or making a new account. It asks everything it needs (flight updates, currency, lounge cards, trip name) in one message at the start.
- Without a browser, it guides you one short step at a time instead.
- **One setup link fills in the whole app.** Claude ends with a `kltravel://setup` link. Tap it on your phone, or copy Claude's reply and tap **Paste setup from Claude** (Welcome step and Travel settings > About). You see what will be set (keys hidden except the last 4) and tap **Use it**: Maps key, flight key, default currency, lounge access and your trip are all set and setup is finished. Anything that looks wrong is left out and listed.
- **Copy the prompt to use on a computer**, for running it where Claude can use your browser.
- The prompt now uses the right Google API names (it named an old one before).
- The lounge choices Claude offers come from the app's own list, so every code it puts in the link is one KL Travel understands.
- Tests: 6 new (reading the link from Claude's whole reply, bad values left out, the prompt's steps and lounge codes, the app opening the link, Paste then Use it sets everything, pasting other text changes nothing).

## App 5.2.1 - 2026-11-10
Public launch cleanup (before Production).
- **Clear sheet removed from the app.** It was a testing tool. It now exists only in debug builds; the code isn't in the Play bundle or the release APK at all.
- **Developer-only bits hidden** in release builds:
  - the Diagnostics log in Planner settings (its text also no longer mentions "the chat")
  - "Share these emails" in Email import, which bundled the full text of the emails just read for whoever is fixing the app
  - the "Ad status" line under KL Travel Pro
- **Developer options for support**: tap the version line at the bottom of Planner settings 7 times to show those until the app is closed, so a log can still be shared. Clear sheet is not part of this.
- **Privacy policy link**: Settings > About > Privacy policy has **Read it online (same as Google Play)**. It opens the exact address on the Play listing: https://docs.google.com/document/d/1EozB3tt7Guf0vmt-UWbGubyLjYcoQooX7PCqRBbjSIw/view
- Checked and fine: real AdMob IDs (no Google test ad IDs anywhere in the release code), no background location, one-tap Gmail stays removed, test labels only on screens' test tags (invisible).
- The hand-out APK is now built with exactly the same code-shrinking rules as the Play bundle. Before, it missed them, which is how test-only code could stay in it. It's also a little smaller (about 11.9 MB, was 12.4 MB).
- Tests: 4 new, including that the release builds' code has no Clear sheet and no test ad IDs.

## App 5.2.0 - 2026-11-08
- **Share with all my trips**: a new switch in More > Group under "How you share". It puts you on the group map of every trip in KL Travel at once, including new ones, instead of one trip at a time.
  - Your spot, ping answers and the 5% battery alert go to every trip's group. Each group hears about 5% once until you charge.
  - Turning it off takes you off the other trips' maps. A trip whose own switch is on keeps you.
- **Number on the Share button**: shows how many people the open trip is shared with. That's everyone Google Drive lists with access to the trip sheet by email, plus everyone in the trip's Group, not counting you. People who only got the trip file and never joined Group can't be seen, so they aren't counted.
- **Everyone shared with shows in Group**: people with access to the trip sheet appear in the Group list even before they turn on "Show me", marked "Shared with · not on the group map yet".
- **5% alert settings** (Group > How you share): **Tell my group when my battery hits 5%** can be turned off. When it's on, choose when it can go out again: **Again after charging past 10%** (default) or **At most once a day** (once per calendar day, even if you charge in between). Applies with the app open or closed, on every trip.
- Fix: switches and choices in "How you share" now update on screen right away when tapped.
- **Google Maps link steps fixed** (Group > How you share): with "Until you turn this off", Google Maps doesn't offer Copy, so the steps now say to pick Messages, text the link to yourself, and copy it from that text.
- **Fix: the Group and Share buttons were on top of each other** at the top of the Timeline (since 5.0.0), which looked like one odd "share" icon and only one of them could be tapped. They're now side by side.
- Tests: 13 new.

## App 5.1.1 - 2026-11-07
- **No background location**: Google Play blocked 5.1.0 for the undeclared ACCESS_BACKGROUND_LOCATION permission. It's removed, and the manifest now strips it even if a library tries to merge it in.
- Removed: the "Send my spot at 5% battery, even when KL Travel is closed" switch, its disclosure screen and the "Allow all the time" request.
- **The 5% alert still works with the app closed.** When the background check sees the battery at 5% or below, it sends the last spot the app saved while it was open, with that spot's time, to the Group tab. It sends once, until the phone charges past 10%. Everyone else gets "*name*'s phone is almost dead · Last seen 4:12 PM" with Route.
  - While the app is open, people on a group map have their spot remembered on their phone, Google Maps sharers too, so there's always a recent spot to send.
- Kept: battery read from the system battery broadcast; everything in Group from 5.0.0 (pings, Google Maps sharing, Route); live ads.
- Privacy policy and Group screen text now say location is only taken while the app is open.
- Tests: 7 (replacing 5.1.0's), including that the merged manifest has no background-location permission and that the 5% alert uses the last saved spot with its time.

## App 5.1.0 - 2026-11-07
- **"Phone almost dead" works with the app closed**: in More > Group, a new opt-in switch, **Send my spot at 5% battery, even when KL Travel is closed**.
  - The background check (about every 15 minutes) reads the battery. At 5% or below it sends your location to the trip sheet's Group tab once, until you charge past 10%. Everyone else gets "*name*'s phone is almost dead" with Route to that spot.
  - Turning the switch on first shows Google Play's required disclosure ("KL Travel collects location data to enable sending your location to your trip group when your phone's battery reaches 5%, even when the app is closed or not in use..."), then Android's **Allow all the time** prompt.
  - Without "Allow all the time" (or with the switch off), it sends the last spot the app saw while open, so the alert still goes out with a location.
  - Location is taken in the background only for this, once per low battery, never for ads.
- Battery is now read from the system's battery broadcast (what the status bar shows), so `adb shell dumpsys battery set level 5` works for testing.
- New permission: ACCESS_BACKGROUND_LOCATION. Google Play needs a location permissions declaration and a demo video before it will publish this version (see the Play document). Privacy policy updated.
- Tests: 7 new.

## App 5.0.0 - 2026-11-07
**Group: see where everyone on the trip is, and route to them.**
- **Its own screen**: More > On the trip > **Group** (or the people icon at the top of the Timeline) shows everyone in the open trip's group in one place: a map with a pin for each person (with your Maps key), then a card for each person with when their spot was sent, their battery, and:
  - **Route**: directions to them.
  - **Ping**: asks their app for its current spot.
  - **See in Google Maps**: for people who share with Google Maps.
- **How each person shares** (you choose under "How you share"):
  - **Google Maps location sharing** (the default): paste your Google Maps sharing link (profile picture > Location sharing > New share > Copy). Your group sees you live in Google Maps.
  - **Through the trip sheet**, for people not using Google Maps sharing: while KL Travel is open, your spot is saved in the trip sheet's new **Group** tab (only your latest one), and your app answers pings.
  - Turn on **Show me on this trip's group map** to join. Turning it off removes your spot.
- **Pings**: opening Group pings everyone who shares through the trip sheet (at most every 2 minutes). Their app answers within about 30 seconds if it's open. If it's closed, they get a "Luis wants your location" notification (background check, about every 15 min) that opens Group, where their app answers.
- **5% battery**: when your phone hits 5% with the app open, your spot is sent to the group once (again only after charging past 10%). Everyone else gets a "Sabrina's phone is almost dead" notification that opens Group, with Route to her last spot.
- **Who's in the group**: everyone with edit access to the trip sheet. **Add someone** (by Google email) gives them access, and Google emails them. Needs your Google account connected (Planner settings). If you can't write to a shared trip's sheet, it tells you who to ask.
- Location is only ever taken while the app is open; KL Travel doesn't ask for background location. Privacy policy updated (Group and trip sharing added).
- Tests: 8 new (Group tab format, looking at the map pings trip-sheet members and their open app answers, turning off removes your spot, Google Maps is the default and needs the link, no-edit-access message, 5% battery send once until charged, background ping and dead-phone notifications open Group, the Group screen with Route / Ping / See in Google Maps).

## App 4.1.2 - 2026-11-07
- **Fix: "Couldn't make the shared trip."** Tapping **Share** on the share screen (Timeline > Share > Share with someone who has KL Travel) closed the screen before the trip file was made, which cancelled making it, so sharing failed every time (since 4.0.0). Now it makes and sends the file first, then closes. If something really goes wrong, the message says what.
- Tests: 1 new. It taps Share and checks the share sheet opens with the trip file, the file holds the trip, and the screen closes with no error.

## App 4.1.1 - 2026-11-06
- **Real ads are on**: AdMob approved the account, so the app uses KL Travel's own AdMob app ID and "KL Travel Banner" unit again instead of Google's test ads (3.7.2-4.1.0). The "Test ads" label is gone from Travel settings > Ad status. Pro still removes ads.
- Tests: the ad test now checks the real IDs are used everywhere, including the manifest, and that no Google test ID is left.

## App 4.1.0 - 2026-11-06
- **Choose how often shared trips are checked**: Travel settings > **Shared trips** sets how often the app checks a trip someone shared with you for their changes: **every 3 min** (default), **15 min**, **30 min**, **every hour**, **every 6 hours**, **every 12 hours** or **once a day**. It takes effect right away.
  - It applies while the app is open and to the background checks with their "was updated" notification. Android runs background work about every 15 minutes at most, so the 3-minute choice checks every 15 minutes in the background.
  - Opening the app or pulling down on the Timeline always checks right away, whatever the setting.
- The shared-trip banner says how often it checks ("Shared by Luis · checks every 6 hours").
- Tests: 7 new.

## App 4.0.0 - 2026-11-06
Shared trips now update reliably and near-live.
- **Checked before you share**: Timeline > Share > **Share with someone who has KL Travel** now opens a share screen that first checks your trip's sheet can be read by link, because that's how the other person's copy keeps updating. When you're signed in to Google it asks Drive; otherwise it reads the sheet the way their app does.
  - If it isn't shared by link, you get a warning, a one-tap **Make it viewable by link** (signed in; gives the sheet "Anyone with the link: Viewer", like new trips get), and the steps to do it in Google Sheets.
  - You can still share, but the button says **Share anyway (won't update)** and the message tells them the copy won't update.
- **The share screen lists what goes and what doesn't.** They get every event, flight and stay with all details and notes, your sheet link, how you're getting to each place (so their routes, leave-by and "Check out & leave" times start from the same choice), and your name. Not shared: your API keys, Google and email accounts, expenses and receipts, packing list and documents, alerts and settings, live flight status.
- **Banner on a trip someone shared with you**: "Shared by Luis · updates automatically" and "Last updated from Luis: today 4:31 PM". If their sheet can't be read it turns red: "Not getting updates – ask Luis to share the sheet by link", with **Try again**. No more silent failures or repeated pop-ups.
- **Faster updates**:
  - Shared trips re-sync every time the app opens or comes back to the front.
  - While it's open, they're checked every 3 minutes, so changes made in the sender's app (which write to their sheet) show up within minutes.
  - **Pull down on the Timeline** to refresh the trip and every shared trip.
  - The background check (about every 15 minutes) still runs and now covers every shared trip. When one changes you get a notification ("Luis changed the trip"), or a message if the app is open.
- Tests: 8 new (sharing checks, unreadable-sheet warning and one-tap fix, steps when not signed in, banner, status from syncs, resume re-sync and polling, notification only on change, name and travel modes travel with the trip).

## App 3.9.2 - 2026-11-06
- **Fix: times typed as text showed "All day"** (King Louie's Meiji Jingu at 3:30 PM). On a phone, Google sends the sheet's page in a simpler form the app couldn't read its tab ids from, so every sync used Google's backup download, which blanks text cells in a column of real times (and skips blank rows). The app now asks for the full page and can also read the simpler one, so syncs use the normal download again: every cell exactly as the sheet shows it. Tab-id reading also works for sheets with 10 or more tabs.
- Tests: 2 new.

## App 3.9.1 - 2026-11-06
- **Check-out before an early flight**: when a flight leaves on check-out day before the hotel's check-out time, the check-out now shows before the flight, as **Check out & leave**, at the time you need to leave the hotel: departure minus at least 2 hours at the airport (more if your airport setting is higher) minus the travel time from the hotel to the airport by the way you're going (what you picked on the flight's screen, else the Transport column, else your default way). The travel time is looked up with your Maps key and saved; without one it uses about 1 hour and says it's an estimate. The note gives the full math and the hotel's real check-out time. Changing how you get to the airport on the flight's screen updates it. Your sheet isn't changed.
- The flight's own leave-by and alerts still start from that hotel after the check-out moves ahead of it. The timeline, the widget and the alerts all show the same time.
- Check-outs you typed as their own Events row (like "Breakfast + check-out") are left as you wrote them.
- **Edit fix**: Edit could say "Couldn't find this entry in ... sheet" when the start time in the app didn't match the sheet's (for example a time typed in after the last sync, or a time stored as text that came through blank and showed "All day"). Edit now falls back to the date and title when exactly one row has them. Line breaks in titles (like "Meiji Jingu / 明治神宮") no longer stop it matching.
- Tests: 9 new.

## App 3.9.0 - 2026-11-04
- **Share your trip with someone who has KL Travel**: Timeline > Share > **Share with someone who has KL Travel** sends the trip as a small file (Trip name.kltrip) by text, email, WhatsApp or anything else. They tap it and choose KL Travel (or Trips > **Open a shared trip**), then **Add trip**. They get every detail: every event, flight (seat, aircraft, cabin, confirmation), dinner, show and stay, with times, addresses, phone numbers, costs and notes. It works even if they skipped setup. The message also has the day-by-day plan as text, for anyone without the app.
- **Your changes reach them too**: the shared trip keeps your sheet's link, so their app picks up every change you make (it reads your sheet the same way yours does; no keys or setup needed on their side). Shared trips update when they open the app and in the background about every 15 minutes, and they get a "Your trip was updated" notification (tapping it opens the trip). If they already have that trip, sharing again updates it instead of making a second copy.
- Never in the file: your API keys, email or Google accounts, expenses, packing list or settings.
- Tests: 7 new (every detail survives the share, other files are refused with a clear message, only real changes count as an update, someone with no setup gets the whole trip, a trip you already have is updated not copied, the Add pop-up).

## App 3.8.0 - 2026-11-02
- **First-run pop-up**: the first time the app opens, right after the logo, a pop-up says setup is optional but what skipping it limits (your trip needs a sheet; maps, routes, alerts, photos and lounges need a Maps key; live flight status needs a flight key; Email import and Add to trip need your Google and email accounts). Choose **Show me step by step**, **Start setup** or **Skip setup for now**. It's shown once.
- **Step-by-step setup guide with screenshots**: 10 pages, each with a screenshot of the screen and numbered steps, covering the whole setup: welcome, Google Maps key (making it and pasting it), flight updates, lounges, alerts, the trip sheet, connecting Google and your email, and importing bookings. Open it from the pop-up, the Welcome step ("See the whole setup step by step"), or Travel settings > About. The last page has **Start setup**.
- The screenshots are made from the app's own screens (test/.../shots/SetupGuideShots.kt + tools/setup_guide_assets.py), so they can be remade whenever a screen changes.
- Tests: 4 new (pop-up shows after the logo and opens the guide, skipping ends setup, it waits for the logo, every guide page has its screenshot and the guide ends in Start setup).

## App 3.7.2 - 2026-10-26
- Ads switched back to Google test ads until the AdMob account is approved; real IDs kept behind one switch (`USE_TEST_ADS` in app/build.gradle.kts). Test app ID ca-app-pub-3940256099942544~3347511713, test adaptive banner unit ca-app-pub-3940256099942544/9214589741. The ad-consent form is unchanged, and the Ad status line in Travel settings starts with "Test ads" while the switch is on.
- Tests: 1 new (the build uses the test app ID and banner unit while the switch is on; the real IDs are still there).

## App 3.7.1 - 2026-10-25
- Times are recognized however you type them, in the Add / Edit forms (including rows from Email import) and in the sheet: am/pm with or without a space and with or without the colon ("815am", "815 am", "8:15am", "8.15 pm", "1230pm", "8pm", "8 a.m."), and 24-hour (military) time ("0815", "815", "1715", "17:15"). They're saved as "8:15 AM". Impossible times like "1315pm" or "8:75" are still flagged.
- Tests: 4 new (every format, rejects, the form, the sheet sync).

## App 3.7.0 - 2026-10-25
- **A cleaner More tab**, in three groups, each entry with one line saying what's inside:
  - **On the trip**: Tools, Packing list, Expenses.
  - **Plan & import**: Email import (was "Email inbox"), Add to trip, Create & fix trips.
  - **Settings**: Travel settings (was "Settings") and Planner settings.
- The two settings screens are now titled **Travel settings** and **Planner settings**, and every hint in the app that sends you to one ("add a key in ...", "(Planner settings, step 2)") names which one.
- Tests: 1 new (the three groups, and each entry opening its screen).

## App 3.6.5 - 2026-10-25
- **Search for one trip now uses everything in the folder you pick**: every email in it is read (no "looks like a booking" check), nothing is left out for being outside the trip's dates, and an email no reader knows is still listed, from its subject and the first date in it, typed Other and marked to check. The "Read every email" checkbox is gone because that's now always the case.
- Email import reads **Rover** pet-sitting bookings ("Your stay is booked"): pets, sitter, dates and what you paid. Rover chats and booking requests are skipped.
- Scans also treat Rover, SevenRooms, StubHub, Ticketmaster and Chase Travel senders as travel mail.
- Tests: 2 new (Rover, unknown email kept as a row) and the trip-search flow updated.

## App 3.6.4 - 2026-10-25
- Email import reads **airport / event parking** reservations (written from the DFW Airport Parking by Ausby booking and its Stripe receipt): a **Park car** row when you drop the car off and a **Pick up car** row when you collect it, with the lot, street address, confirmation number, total, lot phone and shuttle note. The booking email and its payment receipt become one pair of rows, not two.
- Tests: 1 new, built from the real emails' text.

## App 3.6.3 - 2026-10-25
- Email import ignores deleted mail: anything in **Deleted Items** / **Trash** (and folders inside it) is skipped by Scan email and Search entire account, for Outlook and IMAP/Gmail accounts, and those folders no longer appear in the trip-search folder list.
- Tests: 2 new (Outlook and IMAP).

## App 3.6.2 - 2026-10-25
Email import now reads the confirmations from the Vegas Thanksgiving 2026 folder that 3.6.1 missed or got wrong (written and tested against those real emails):
- **Frontier**: every flight in the booking with its own date and times, so the return flight is no longer given the outbound date. Flight number (F9...), route, airports, confirmation code and passengers; the booking total goes on the first flight.
- **Chase Travel** hotel itineraries: the hotel name (instead of the email subject), check-in/out dates and times, street address, room, guests, stay confirmation and price.
- **StubHub** orders and **Ticketmaster** ticket transfers: the show, date, time, venue, seats, order number and price. The several emails about one show (order, "tickets ready", the transfer) become **one** row. Ticketmaster account emails (password changes) are skipped.
- **SevenRooms** dinners now also get the restaurant's address, the prepaid total and phone number.
- Tests: 6 new, built from the real emails' text.

## App 3.6.1 - 2026-10-25
- Email import reads **SevenRooms** restaurant reservations (Wicked Spoon, Luchini and many other hotel and Las Vegas restaurants): the venue and date come from the subject, and the time, party size and confirmation number from the text when they're there. Each one becomes a Meal (Breakfast/Lunch/Dinner by the time), with a note to check the time if none was found.
- **Share these emails**: after a scan or a trip search, Email import has a button that puts the text of the emails just read into one file, each with what the app made of it, and opens Android's share menu. It's for sending the emails behind a missed or wrong booking to whoever is fixing the app, so a reader can be added for that sender. Nothing is sent until you pick where.
- Tests: 4 new (SevenRooms reservation, no-time and cancellation cases, the email file) plus the share button in the trip-search flow.

## App 3.6.0 - 2026-10-25
- **Clear sheet** (for testing), in Planner settings under Fix sheet: after a confirmation, empties the active trip's Events and Lodging rows in its Google Sheet (the headers and column formats stay), resets the list of already-imported emails so Email import offers every email again, clears the Inbox results and re-syncs the trip. Handy for starting a trip fresh after each update to see what import gets right. Google Sheets' File > Version history can bring the rows back.
- Tests: 2 new (clearing only rows below the header, and the confirm-then-clear flow).

## App 3.5.2 - 2026-10-25
- Fix: syncing a trip could show **"Synced 0 events, 0 lodging ... bad date \"46352\""**. Rows the Planner adds store dates as real dates, but a sheet whose date columns have no date format (like a new blank sheet) shows them as a day number (46352 = Nov 26, 2026), and sync skipped every such row. Sync now reads day numbers (and times stored as a fraction of a day) as dates and times.
- The Planner now gives the dates it adds a yyyy-mm-dd date format, so the sheet itself shows dates. **Fix sheet** also finds dates showing as a number (or stored as that number in text) and turns them back into dates, and says how many in its report.
- Email import: a forwarded airline confirmation (from you, or moved by a rule) is now recognized by the airline's address quoted inside it (e.g. flyfrontier.com), so its flights are found.
- Email import: the results now list each email that wasn't read automatically ("Not read: subject -- sender"), and the debug log has one line per email saying what happened to it, so a missed booking can be traced to its email.
- Trip search: the account list shows the signed-in address (e.g. "Outlook (luis_o_98@hotmail.com)"), and the debug log notes which account's folders were loaded.
- Tests: 6 new (day-number dates and times in sync, Planner dates, forwarded airline email, date format on new rows, Fix sheet date repair).

## App 3.5.1 - 2026-10-25
- Fix: **Load folders** on an Outlook/Hotmail account left some folders out. It now also reads Microsoft's full folder list (every folder at every depth in one go) and includes hidden folders, and merges that with the folder tree, so sub-folders show up even when their parent folder doesn't report them. Nested folders read "Inbox/Trips/Lisbon".
- Folder picker: with more than 12 folders there's a **Find a folder** box to narrow the list, plus the folder count and a **Reload folders** button.
- The debug log (Settings) now lists the folder names found, to check against Outlook if one still seems missing.
- Tests: 1 new (folders only the full list finds, root folder left out, still works when either list fails); the folder-tree test now also checks hidden folders are asked for.

## App 3.5.0 - 2026-10-24
- **Email import: Search for one trip.** On the Email inbox screen, pick a trip, one of your email accounts and one of its folders (tap **Load folders**; Outlook sub-folders show as "Travel/Lisbon 2027"), optionally a keyword (a city, hotel, airline or confirmation number), and tap **Search for <trip>**. Only that folder is read, with no date limit; only bookings dated inside the trip are listed (stays count if any night overlaps), and what you add goes into that trip's sheet even if another trip covers the same dates. "Read every email in the folder" (on by default) also reads forwarded or oddly titled emails that don't look like bookings. Your choices are remembered for each trip.
- If a mail server refuses keyword searches, the app checks the keyword on the phone instead.
- Tests: 9 new (folder list and folder search for IMAP and Outlook, keyword, trip dates, remembering the search, and the full search-to-sheet flow).

## App 3.4.2 - 2026-10-24
- Native debug symbols: release builds now ask for full native debug symbols (`debugSymbolLevel = "FULL"`, NDK 27.0.12077973). The app's only native libraries (ML Kit receipt OCR, androidx graphics) come from Google already stripped, so there is nothing to put inside the bundle; `bundleRelease` now also writes `native-debug-symbols.zip` (the libraries' exported symbol tables) to upload in Play Console, which clears the "you've not uploaded debug symbols" warning.
- Signing: the hand-out APK (`assembleSmall`) is now signed with the 2026 upload key, like the Play bundle, instead of the debug key. Both builds refuse to run without that key. **Before installing this APK over an older sideloaded one: make a Backup in Settings, uninstall the old app, install, then restore**, because Android won't update an app across signing keys.
- After the key change, Google sign-in and an auto-created Places key need the new SHA-1 registered (see README > Google sign-in).
- Still on Play Billing 8.0.0, targetSdk 36, compileSdk 36. No other app changes.

## App 3.4.1 - 2026-10-24
- Signed with the new Play upload key (SHA-1 05:96:2B...7F:2F). Google has switched the upload key, so builds signed with the old key are rejected; use this one instead of 3.4.0.
- Store screenshots test: the sample trip now shows as synced and online, so the timeline screenshot has no "Offline" badge.
- No app changes otherwise.

## App 3.4.0 - 2026-10-24
- **Add to calendar**: every event has an **Add to calendar** button (opens your calendar app with it filled in). The Timeline's share button now also offers **Export to calendar (.ics)** for the whole trip; times stay in the trip's local time, entries without a time become all-day.
- **Passport and visa expiry alerts**: set an expiry date on any document in Tools > Documents. A passport is flagged when it runs out within 6 months of today or within 6 months after the trip ends (many countries refuse entry); any document is flagged when it expires before the trip ends. Urgent ones show under the Timeline title, and a notification is sent once per warning.
- **Packing list**: More > Packing list, one per trip, with "Add common items", progress and "Remove done". Kept on the phone and included in Backup.
- **Budget vs. actual**: Expenses now compares planned costs from the sheet with what you spent, per category (Food, Transport, Lodging, Activity...), plus spending by day.
- **Split costs**: type who's sharing the trip (Expenses > Split costs), choose "Paid by" when adding an expense or receipt, and see who owes whom and the fewest payments to settle up. Included in Backup.
- **Accessibility**: tap targets now announce what they do to screen readers (open details, open in Maps, view receipt, show/hide a past day); the time column grows with larger text instead of cutting off.
- Built against Android 16 (compileSdk 36; it already targeted 36).
- Privacy policy (in the app): adds on-device receipt reading, Android cloud backup being off, Manage booking links, a Permissions section and the contact email.
- Tests: 11 new (calendar export x3, expiry x2, packing list, budget, split x2, backup, database upgrade).

## App 3.3.1 - 2026-10-21
- Privacy policy fix: it now points to Settings > About > Privacy choices (ads), where the button actually is (3.3.0 said KL Travel Pro). The published policy page matches.
- Tests: the policy test now checks this path. Full suite: 359/359 passing.

## App 3.3.0 - 2026-10-21
- **Edit from Travel**: open any event or stay and tap **Edit** (top right). Add to trip opens with that row exactly as the sheet has it; **Save changes** rewrites the same row instead of adding a new one, then Travel re-syncs. If the row was moved or deleted in the sheet meanwhile, it is found again by date, time and title (stays: name and check-in), or nothing is changed. Needs the Google account connected in Planner settings, same as adding.
- **Share trip plan**: new share button on the Timeline sends the whole trip, day by day (times, places, flight/seat/confirmation, notes), as plain text to any app.
- **Offline / stale badge** under the Timeline title: "Offline · showing what was synced 2h ago", or "Last synced 13h ago · tap sync to refresh" when the data is over 12 hours old.
- **Ad consent**: Google's consent form (UMP) now runs before any ad is requested, as AdMob requires for the EU, UK and Switzerland; everyone else sees nothing new. **Settings > About > Privacy choices (ads)** appears where the law requires a way to change it. The form's wording comes from AdMob > Privacy & messaging.
- **Privacy policy**: Settings > About > Privacy policy (also needed for the Play listing).
- **Crash reports**: if the app crashes, Settings > About offers **Share crash report** (you pick the app) or Delete. Nothing is sent automatically, and no analytics were added.
- Removed the one-tap Gmail sign-in code (hidden since 3.1.5). An old one-tap Gmail account now says to re-add it as Gmail (app password).
- `./gradlew test` now runs the debug unit tests only; the release copies of the Compose UI tests could never run and always showed as failures.
- Tests: 10 new (edit from Travel x3, trip plan, sync badge, crash report, privacy policy x2, edit matching x2); 5 removed with the one-tap Gmail client. Full suite: 359/359 passing.

## App 3.2.0 - 2026-10-17
- New **More > Settings > Card details**: choose which details each event card lists on Timeline, Transportation and Activities, and move them up or down. Fields: Location, Planned transport, Flight/seat/booking details, Address, Phone and **Note** (the sheet's Notes column, up to 3 lines). The planned cost on the right can be switched off too. Reset to default restores the old card (location + transport, then flight/booking details; address, phone and note off). Opening an event still shows everything. The choice is included in Backup.
- The Notes column already exists on the template (Events and Lodging) and in Planner's Add forms, so the template stays v3.0.
- Tests: 7 new (CardLayoutTest).

## App 3.1.5 - 2026-10-15
- Removed the **Gmail (one-tap sign-in)** option from Add an account. Gmail is now only **Gmail (app password)**. Accounts already connected through one-tap keep working; new ones use an app password.
- New **Ad status** line in More > Settings > KL Travel Pro (free version only): shows whether the banner loaded or the exact AdMob error (e.g. "No fill", "app not approved"), so a blank banner can be explained.
- Pro card wording: it now says "giveaway code" (Pro codes were removed in 3.0.1).
- Tests: 2 new, 3 changed (one-tap hidden but resolvable; ad status). Full suite: 347/347 passing.

## App 3.1.4 - 2026-10-14
- Live ads: the banner now uses KL Travel's real AdMob app and a new "KL Travel Banner" unit instead of Google's public test IDs. New units can take up to an hour to start filling; until the app is linked to its Play listing (AdMob > Apps > Add store) ad serving is limited. Nothing else changed.
- Hidden from the Add-an-account list: iCloud, AOL, Zoho and GMX (along with Yahoo). Already-saved accounts on those providers keep working; Gmail (app password), Gmail one-tap, Outlook and Other (custom IMAP) remain.
- Tests: 0 new; the provider-list tests now expect the four extra hidden providers.

## App 3.1.3 - 2026-10-14
- Fixed: Google Play rejects bundles that use Play Billing Library older than 8.0.0, and the 3.1.x line was still on 7.1.1 (the 3.0.2 fix had not carried over). Upgraded to 8.0.0 and adapted `ProManager.launchPurchase` to the new product-details result type. Everything else is exactly 3.1.2 (Gmail app-password default included). No behavior change.
- Tests: 0 new (library upgrade). Full suite: 346 passing.

## App 3.1.2 - 2026-10-14
- Gmail (app password) is now the default choice when adding an email account, and the one-tap option is labelled "Gmail (one-tap sign-in, test users only)" so other people aren't sent into a Google sign-in that only works for accounts added as test users. Existing accounts keep working.
- Tests: 1 new (provider order and label); the provider-list UI test now opens the list from the new default. Full suite: 346/346 passing.

## App 3.1.1 - 2026-10-14
- Gmail for everyone: new **Gmail (app password)** provider in Email accounts. It is plain IMAP with a 16-character Google app password (button opens Google's app-password page), so it needs no Google sign-in and works for any Gmail account today. The one-tap **Gmail** sign-in stays for the test users added in Google Cloud; opening it to the public needs Google's app verification (restricted Gmail scope), which is separate. Entire-account search on this option walks every folder including [Gmail]/All Mail, de-duped.
- Tests: 1 new (the provider is offered and is plain IMAP on imap.gmail.com:993). Full suite: 345/345 passing.

## App 3.1.0 - 2026-10-14
- Email search depth is now adjustable. **More > Planner settings > Email accounts > Search depth**: how far back (30 days, 4 months, 1 year, 3 years) and how many emails to keep (60, 150, 300). Defaults are the old 120 days / 60. The Email inbox screen shows the current setting.
- New **Search entire account** button on the Email inbox screen: no date limit and every folder (Gmail: Spam and Trash too; other IMAP providers: all folders, duplicates dropped), keeping up to 1000 travel-looking emails. It can take several minutes.
- Fixed a limit that was narrower than it looked: Outlook and the IMAP providers looked at only the newest ~60 (Outlook) / 400 (IMAP) emails of any kind *before* picking out the travel ones, so a busy mailbox could hide older bookings. Outlook now pages through the mailbox and fetches bodies only for the matches; Gmail pages its search results; IMAP reads in chunks. The scan log tells you when it hit the email limit.
- Search depth is part of Backup (`planner_searchDays`, `planner_searchMax`).
- Tests: 5 new (IMAP message limit and entire-account walk, Outlook and Gmail paging and the entire-account queries, depth presets), backup round-trip extended for the new settings; the Outlook fetch test was updated for header-then-body fetching. Full suite: 344/344 passing.

## App 3.0.1 - 2026-10-14
- Removed the old cross-app "Pro code": Settings no longer shows a "copy your Pro code" block, and typing a purchase-derived code no longer unlocks anything (it only existed to share one $5 purchase between two separate apps; there is one app now). Giveaway codes work exactly as before. Pro still comes from Play Billing, or a giveaway code.
- Backup now covers the former Planner's settings too: Places key, Claude key and model, the Places project id and per-trip start/end dates (saved as `planner_` keys). Email account passwords and the Google sign-in are deliberately NOT in a backup -- reconnect those after a restore. Restoring refreshes the Planner screens without a restart.
- Build: giveaway redeem URL supplied through local.properties for this build (never committed). The Play upload build is signed with the KL Travel upload key. Added R8 `-dontwarn` rules for Tink's unused optional downloader classes (the release build failed on them; the `small` build had not).
- Tests: 3 new (planner settings in the backup, round-trip through the Planner store, mail passwords never exported); the cross-app Pro code tests were removed with the feature.

## App 3.0.0 - 2026-10-14
- Merged KL Planner into KL Travel. There is now one app (`com.kl.travel`) instead of two. Everything the separate KL Planner did lives under **More**: **Add to trip** (write an event or lodging row into the trip's Google Sheet, with flight and place lookups), **Email inbox** (find bookings in your email and add them), **Create & fix trips** (new trip from the template, add an existing sheet, trip dates, "Fix sheet"), and **Planner settings** (Google account, lookup keys, email accounts, debug log). The Planner code is the old KL Planner v2.0.0, moved to `com.kl.travel.planner.*`; behavior is unchanged except as listed below.
- One trip list. The Planner screens use Travel's trips and Travel's active trip (no separate Planner list): a trip you create or add in the Planner screens appears in Travel and is opened there, and switching or deleting a trip in either place does the same in the other. Planner's optional trip start/end dates are kept by the Planner side.
- Hidden for now: Yahoo Mail in the email provider list (it does not work reliably). Gmail, Outlook, iCloud, AOL, Zoho, GMX and custom IMAP are still offered. It is one flag, `Providers.HIDDEN`, to bring back.
- Pro and ads: Travel's own banner ad and $5 Pro purchase now cover everything, Planner screens included. Planner's separate interstitial ad, $5 purchase and activation code are not carried over (there is only one app to unlock now). Pro codes and giveaway codes work as before.
- Removed: Settings > "KL Planner" / "Open KL Planner" (the companion app is built in) and the Pro-code wording about unlocking Planner.
- Changed for the merge: the Places key's Android restriction and the headers that must match it now use this app's real package and signing certificate, read at runtime (they used to be KL Planner's hardcoded ones). One AeroDataBox flight key: the Planner side uses the key saved in Travel's Settings unless one is typed in Planner settings. The Outlook sign-in redirect is now `com.kl.travel://oauth`.
- Build: the Play upload-key check now fails only when a release/bundle task actually runs, instead of breaking every build (debug, tests, `assembleSmall`) on a machine without the keystore; releasing without `keystore.properties` still fails loudly. Added R8 keep rules for the email library and encrypted storage, new dependencies (android-mail, security-crypto, play-services-auth) and a `TEMPLATE_VERSION` build field. `MainActivity` is now `singleTask` so the Outlook sign-in redirect lands on the open app.
- **Setup still needed before the Google/Outlook sign-ins work in this app** (they are tied to the old KL Planner package and signing key): (1) in the "kl-planner" Google Cloud project, add an Android OAuth client for package `com.kl.travel` with the SHA-1 of the key this app is signed with (for a Play install that is Play's app-signing key); (2) in the Microsoft Entra app registration "KL Planner", add the redirect URI `com.kl.travel://oauth` as a mobile/desktop platform; (3) re-run Settings > Planner settings > "Auto-create Places key" once so the key is restricted to this app. Until (1) is done "Connect Google Account" in Planner settings will fail.
- Tests: Planner's 160 tests moved in with it (Pro/ads/splash tests left behind with those features), plus 13 new ones for the merge (shared trip list, trip host, flight-key fallback, hidden Yahoo in the model and in the screen, signing-fingerprint formatting). Test classes now run in separate JVMs (`forkEvery = 1`) because the Planner UI flows time out when many Robolectric classes share one. Full suite: 337/337 passing.

## App 2.0.0 - 2026-10-13
- Version numbering: bumped to 2.0.0 (not 1.40.0) to mark Free/Pro as a major release -- going forward, a change of this size gets a major bump (2.0, 3.0...) instead of climbing the minor number indefinitely.
- Added: Free vs. Pro. The free version shows a banner ad (AdMob) above the bottom nav; a one-time $5 purchase ("Go Pro" in Settings > KL Travel Pro) removes it and unlocks the same Pro status in the KL Planner companion app. Since Play Billing has no built-in way to share a purchase across two different apps, a purchase generates a short self-verifying code (shown in Settings, works fully offline) you copy into the other app's "Got a code?" field.
- Added: free giveaway codes. The same "Got a code?" field also accepts one of 50 free codes from the "Travel Pro Codes" Google Sheet -- no purchase needed. Redeeming one now does two checks: the code's self-verifying checksum (fully on-device, confirms it's a genuine KL Travel giveaway code), then a live call to a small Google Apps Script Web App bound to that sheet (`tools/apps-script/Code.gs`), which atomically confirms the code is still marked "Available" and flips it to "USED" -- so a code can't be redeemed twice, and the sheet no longer needs updating by hand. Needs `GIVEAWAY_REDEEM_URL` set in `local.properties` to the deployed script's URL; blank means giveaway codes are refused with an explicit "not set up yet" message rather than silently granting Pro without ever checking the sheet.
- Added: "Open KL Planner" button in Settings -- opens the companion app directly if it's installed, otherwise its Play Store page (placeholder until KL Planner is actually published there).
- Ad unit/app IDs and the in-app product default to Google's own public test IDs when `local.properties` doesn't override them, so a build with nothing configured still runs with real test ads instead of failing. The actual AdMob IDs, the $5 "kl_travel_pro" Play Console product, and the giveaway-code redeem URL still need to be created by hand before a real purchase, a real ad, or live giveaway-code redemption will work -- see README.
- Tests: 8 new (ProCode/GiveawayCode generation, validation, tamper detection, cross-check against the Python code-generator script, and the new redeem flow: rejection-message mapping, a Pro code unlocking with no network call, an unconfigured giveaway redeem being refused rather than silently accepted, and garbage input being rejected without any network call). Full suite: 178/178 passing.

## App 1.39.3 - 2026-10-13
- Fixed sheet sync: the "bad date" warning could point at the wrong row. Dates/check-in-out dates are read from the plain CSV export when possible; the gviz fallback it only drops to on failure blanks mismatched-type cells and omits blank spacer rows, which shifts its row numbers out of sync with the real sheet. Now retries the plain export (and the tab-gid lookup that makes it possible) once before falling back, since Google's anonymous export can answer the first request with a transient interstitial page. If it still has to fall back to gviz, any "row N" in a warning from that data is now labeled "(row number approximate...)" instead of stated as fact. No other app behavior changed.
- Tests: 1 new (approx-row warning labeling). Full suite: 171/171 passing.

## App 1.39.2 - 2026-10-13
- Fixed: targetSdk was back at 35, so Play rejected the 1.39.1 bundle. Raised to 36. No app behavior changed.

## App 1.39.1 - 2026-10-13
- Fixed release signing: `bundleRelease` was signing with a newly generated keystore instead of the real KL Travel Play upload key already registered with Play App Signing, which would have caused every upload after the first to be rejected. Now reads the real key from `keystore.properties` / `signing/kltravel-upload.jks` (restored from backup) and fails the build loudly if that file is missing, instead of silently falling back to a key Play won't accept. No app behavior changed.
- Tests: 0 new (signing/build config only). Full suite: 170/170 passing.

## App 1.39.0 - 2026-10-12
- New **What's new** button (Settings > About): shows the real change history, right on the phone, newest first -- no internet connection or access to this repo needed. It reads `assets/CHANGELOG.md`, a bundled copy of this very file, parsed into cards by `data/Changelog.kt`'s `Changelog.parse()`. A new `VersionTest` guard (`bundledChangelogMatchesTheRealOne`) fails the build if that copy and this file ever drift apart, so it can't go stale the way a hand-copied "release notes" blurb would.
- The Claude setup prompt now also tells Claude: if asked what changed in some future version, point to Settings > About > What's new rather than guessing -- so that answer stays accurate even in a chat that knows nothing about this app beyond the prompt itself.
- Tests: 5 new (`ChangelogTest`'s parser coverage, `VersionTest`'s asset-sync guard). Full suite: 170/170 passing.

## App 1.38.0 - 2026-10-12
- First-run setup reordered: app-level setup (Maps key, flight key, lounges, alerts/permissions) now comes before the trip sheet, not after -- the sheet is specific to a trip, everything else is specific to the app, so it made sense to get the app itself working first. `SetupWizard.kt`'s `STEP_TITLES` and `saveStep()` renumbered accordingly; the "All set" summary reordered to match.
- The Welcome step -- the first thing anyone sees after the splash screen -- now leads with **Set up with Claude** instead of it being buried in Settings > About (the Settings button stays too, for anyone who skipped setup). A new "Don't have Claude yet?" toggle right there covers getting the app (Play Store, `com.anthropic.claude`) or using claude.ai in a browser, making a free account, and coming back to pick up where they left off -- for anyone who's genuinely never touched Claude before. "Set up manually instead" is the secondary path straight into the numbered steps.
- The Claude setup prompt itself was reordered to match: Maps key, flight key, default currency, permissions, then the trip sheet last.
- No new tests -- step renumbering and the new Welcome-step content aren't covered by the existing suite (no SetupWizard tests exist), and the prompt/link text changes are plain strings `VersionTest` doesn't need to know about. Full suite: 165/165 passing.

## App 1.37.1 - 2026-10-11
- The "Set up with Claude" prompt from 1.37.0 assumed the person was already comfortable chatting with an AI and knew what an API key or a Google Cloud project was. Fixed: the prompt now tells Claude the person may be brand new to both Claude and these technical concepts, so it explains things in plain language the first time they come up, confirms each step actually worked before moving on, and slows down (rather than repeating itself) if the person seems stuck. Also added a heads-up line in Settings > About: a first-time Claude user will be asked to make a free account before the chat even opens, which the pre-filled prompt can't carry them through (so that's not a dead end, just an expected extra step).
- No new tests -- this is a text-only change to `CLAUDE_SETUP_PROMPT` and the About section's supporting text; nothing new to assert beyond what `VersionTest` already guards.

## App 1.37.0 - 2026-10-11
- Currency converter (Tools tab) gets a configurable default "To" currency instead of always falling back to a hardcoded PHP: set it at Settings > Currency converter > "Default currency to convert to" (3-letter code, e.g. USD). It seeds the converter the first time it's ever opened, and it's always the first quick-pick chip there (labelled "(default)"), so switching to some other currency mid-trip and hopping back is one tap. `Prefs.fxDefaultTo` (backed up/restored like the other settings); `TravelViewModel.setFxDefault()` applies it immediately.
- New **Set up with Claude** button (Settings > About): opens Claude (the app if installed, otherwise claude.ai) with a ready-made prompt covering the whole setup — Maps key, flight key, sheet link, default currency — so Claude walks you through getting each one and tells you exactly where in Settings to paste it, instead of reading the numbered how-to cards yourself. The prompt is also copied to the clipboard as a fallback. `ui/Util.kt`'s `Context.setUpWithClaude()`; prompt text is `SettingsScreen.kt`'s `CLAUDE_SETUP_PROMPT`.
- Tests: 3 new (`PrefsTest`'s `fxDefaultTo` coverage, `ToolsTest`'s `fxQuickCodesLeadsWithTheDefaultAndDropsTheCurrentSelection`). Full suite: 165/165 passing.

## App 1.36.0 - 2026-10-08
- The Lodging tab gets a new **Website** column (last column, so it doesn't shift anything you've already filled in): optional, and only needed for a hotel that isn't one of the ~20 major chains the app already recognizes (Marriott, Hilton, Hyatt, IHG, Shangri-La, The Peninsula, and the rest from 1.35.0) — fill it in and the "Manage booking on ..." button uses that site directly instead of falling back to a Google search. If filled in, it wins outright, even for a recognized chain, in case you want a specific deep link instead of the chain's general lookup page. `net/Hotels.kt`'s `forHotel()` takes the new optional website; `HotelEntity`/`TripItem` carry it through (new Room migration, DB version 5 → 6); `SheetParser` reads a "Website" header (also accepts "URL"/"Link").
- Template bumped to 3.0 (new column = major bump, see CHANGELOG below) — paired with this app release since the parser depends on the new column.
- Tests: 5 new (`HotelsTest`, `TemplateTest`). Full suite: 162/162 passing.

## App 1.35.1 - 2026-10-08
- The flight "Manage booking on ..." button (renamed from "Change seat on ..." earlier today — it was never actually seat-specific, just the airline's own site) was still carrying EVA Air's old pre-existing link, which pointed at a seat-selection login page (`.../manage-your-trip/seat-login.aspx`) rather than EVA's general manage-booking page. Fixed to EVA's actual "View My Booking" page (`evaair.com/en-us/manage/view-my-booking/`), found in their own Manage navigation. No other airline was affected — EVA's was the only pre-existing link from before this app version's research pass, and it had slipped through unchecked.
- Full suite: 157/157 passing (no new tests; covered by the existing `forFlight("BR49")` check).

## App 1.35.0 - 2026-10-08
- Lodging gets the same treatment flights just got: a **Manage booking on ...** button, on both the Lodging tab's cards and a check-in/check-out row's own detail screen, next to Directions and Call. Hotels have no universal code like airlines' IATA codes, so it matches the hotel name from the sheet against ~20 major chains by brand keyword (Marriott, Hilton, Hyatt, IHG, Accor, Shangri-La, The Peninsula, Four Seasons, Wyndham, Choice, Best Western, Meliá, Radisson, NH, Jumeirah, Taj, Centara, Dusit, Rosewood, Banyan Tree, Red Roof), covering most of their sub-brands too (e.g. "Hyatt" catches Park Hyatt, Grand Hyatt, Hyatt Regency and more under one keyword). An unmatched/independent hotel falls back to a search for its own site. Deliberately avoided two false-positive traps: a bare "sol" would have wrongly matched Solaire Resort & Casino (Manila) as Meliá's Sol sub-brand, and a bare "peninsula" is too generic a word, so The Peninsula brand is matched by its actual 10 property names instead. New `net/Hotels.kt`; sources and confidence per chain are in the project's hotel-manage-booking-urls-research.md.
- Tests: 4 new (`HotelsTest`). Full suite: 157/157 passing.

## App 1.34.0 - 2026-10-08
- The "Change seat on ..." button used to only know EVA Air, Philippine Airlines and Cebu Pacific/Cebgo's own manage-booking pages, falling back to a Google search for every other airline. Researched and added real, verified manage-booking URLs for ~75 more airlines by IATA code — every Star Alliance, oneworld and SkyTeam member, plus the budget/non-aligned carriers already in the app (American, Delta, United, Emirates, AirAsia, Southwest, and so on). Two codes are deliberately left out rather than guessed: Czech Airlines (OK — retired this code in 2024, folded into Smartwings) and Xiamen Airlines (MF — no confident manage-booking URL found); both still fall back to a search, same as any airline not in the list. Also filled in real display names (instead of just the code) for the alliance-only airlines added for lounge matching back in 1.32.0, so their photo lookups use a proper name too. Sources and per-airline confidence are in the project's airline-manage-booking-urls-research.md, for when one of these inevitably moves.
- Tests: 1 new (`everyKnownAirlineHasItsOwnManageBookingSite`, in `SeatTest`). Full suite: 153/153 passing.

## App 1.33.0 - 2026-10-02
- The single Airline status chip in Settings > Lounge access doesn't say which alliance it's in, so 1.32.0's alliance matching credited it on every flight regardless of alliance. Ticking Airline status now reveals a Star Alliance / oneworld / SkyTeam picker; set it and the app only matches that alliance's lounges for Airline status specifically — leave none picked to keep the old "matches whichever alliance the flight is in" behavior. Doesn't affect a Business/First ticket match (from the Cabin column), which stays tied to that flight's own alliance regardless of this setting. New `Prefs.statusAlliance`, a `statusAlliance` parameter on `LoungeProgram.matches()`, and it's included in backup/restore. Tests: 1 new (`statusAllianceNarrowsAirlineStatusButNotABusinessTicket`) plus `BackupTest` extended. Full suite: 152/152 passing.

## App 1.32.0 - 2026-10-02
- Lounge matching is now alliance-aware instead of treating any airline-branded lounge as a match: ticking Airline status (or flying Business/First — see next point) only matches a lounge belonging to the *same* global alliance (Star Alliance, oneworld, SkyTeam) as the flight's own airline, per researched 2026 rosters and reciprocity rules (`claude/airline-lounge-access-research.md` in the project). An airline with no alliance (Emirates, Etihad, most budget carriers) or not yet active in one (Philippine Airlines, invited to oneworld in 2026 but not live) never counts as an alliance match. A short list of "ultra-premium" lounges each alliance carves out of reciprocal access (United Polaris, Lufthansa HON Circle/First, SWISS First, Austrian First, Thai Royal Orchid Spa, Singapore Private Room, BA Concorde Room, Hawaiian Premier Clubs, American's Chelsea Lounge at JFK) is also never matched this way, even on a First ticket. New `data/Alliance` enum, `net/Airlines.allianceOf()` (~70 airlines by IATA code), `LoungeProgram.allianceOfLounge()`/`isUltraPremiumLounge()`, and an alliance parameter on `LoungeProgram.matches()`.
- The Cabin column's Business/First auto-detection (`isBusinessCabin()`) is now actually wired up: a flight with Cabin Business/First automatically counts as a business/first ticket on its own lounge card, same alliance rule as above, with nothing to tick per flight. New `LoungeProgram.effective()`. Doesn't yet check international-vs-domestic or SkyTeam's same-day-connection rule — confirm access before relying on it.
- Tests: 4 new (`airlineStatusOnlyMatchesTheSameAlliance`, `ultraPremiumLoungesAreNeverMatchedByAllianceReciprocity`, `allianceOfFlight`, `effectiveAddsBusinessTicketAutomaticallyFromCabin`, all in `LoungeTest`). Full suite: 151/151 passing.

## App 1.31.1 - 2026-09-27
- Fixed the receipt scanner reading a credit card's last 4 digits as the total instead of the actual amount. It happened when a masked card number (or a stray "amount"/"balance" mention next to one, e.g. "Amount charged to card ending 1234") sat next to or right after a "Total"/"Amount"/"Balance" line with no total scanner recognized on the card's own line — the last-4 digits got treated as a plain number and, with nothing else to compare against, picked as the total. Card/masked-number lines (Visa, Mastercard, Amex, Discover, JCB, UnionPay, "card ending", "account ending", "last 4", asterisk/XXXX masking, etc.) are now never used as a source for the total, whether they're the matched line itself or the "check the next line" fallback. Tests: 3 new (`ReceiptParserTest`). Full suite: 147/147 passing.

## App 1.31.0 - 2026-09-27
- Any screen that isn't one of the 5 bottom tabs now closes on a left or right swipe, the same as its back button/gesture: an item's detail screen, Your trips, and inside More, Expenses/Tools/Settings and the document vault. The bottom tabs' own swipe-between-tabs paging is untouched — the main pager is disabled only while a More sub-screen (Expenses/Tools/Settings) is open, so a swipe there closes it instead of accidentally paging to an adjacent tab, and a swipe on the vault closes an open document first, then the vault, matching what its back button already did. New `ui/SwipeBack.kt`'s `Modifier.swipeBack`. Tests: 4 new (`SwipeBackTest`). Full suite: 144/144 passing.

## App 1.30.0 - 2026-09-25
- Fixed a gap where a hotel checkout's detail screen had no way to get directions back to the hotel: checkout intentionally skips the full "getting there" route/leave-by card since you're already there, but that meant nothing to tap for directions either, other than tapping the address text itself. Reported after needing directions back to the hotel from dinner and having to go find the check-in entry instead. Checkout (and any other row in the same situation) now shows a plain **Directions** button using its address. New `TripItem.wantsDirectionsButton` (`data/Models.kt`) makes the "skips the route card but still has somewhere to point to" case explicit and testable. Tests: 4 new (`TripItemTest`). Full suite: 140/140 passing.

## App 1.29.0 - 2026-09-24
- Settings: once a Maps key or flight key is saved, the raw input field gets out of the way instead of sitting there every visit — it collapses to a compact "Maps key added." / "Flight API key added." row with a checkmark, plus a **Re-add key** button that brings the field back if you ever need to swap the key out. A key set on a previous visit stays collapsed on the next one (not just for the rest of that session); a section with no key yet still opens with the field showing, same as before. Only touches Settings — the first-run setup guide still shows the fields as-is, since that's a one-time flow. New reusable `ui/SettingsScreen.kt`'s `SavedKeyRow` composable for the collapsed row. Tests: 4 new (`aSectionWithNoSavedKeyStartsExpanded`, `aSectionWithAnAlreadySavedKeyStartsCollapsed`, `tappingReAddKeyRevealsTheField`, `savingANewKeyCollapsesTheSectionAgain`). Also fixed a flaky test (`savingAMapsKeyRetriesAnAlreadyMountedPhoto`, from 1.28.0): it advanced the Compose test clock by a fixed amount to wait for a background retry, which doesn't reliably give a separate IO thread enough real time to finish; now polls for the result instead. Full suite: 136/136 passing.

## App 1.28.0 - 2026-09-24
- Maps and flight keys are now automated: paste (or type, or accept the clipboard offer) something that looks like a real key and it's **saved automatically** — no separate "Save" tap needed. Applies to both key fields, in Settings and the first-run setup guide (the Save/Clear buttons in Settings still work for a manual re-save or to clear it, and pasting a key in setup now survives tapping "Skip this step" instead of being silently lost).
- The moment a Maps key is saved (or cleared) anywhere in the app, every place photo already on screen retries right there — no more needing to leave the screen and come back, or reopen the item, to see photos appear after adding a key. (`net/MapsKey.kt`'s new `version`, read reactively by `PlacePhoto`.)
- Fixed a case where a real, well-known place (e.g. a 5-star hotel) showed no photo at all even though the address/navigate button worked fine: the photo search was only ever asking Google for its single top text-search match, and if that one match happened to be a sparse or duplicate listing with no photos attached, the app gave up rather than trying the next-best match. It now asks for up to 5 candidates in the same API call (Google's Text Search is priced per request, not per result, so this costs nothing extra) and picks the first one that actually has a photo. When a place genuinely has no photo indexed on Google, the app now says so ("No photo found for this ___ on Google.") instead of silently showing nothing, so it's clear that isn't a bug.
- Tests: 6 new (`keyChangedBumpsVersion`; `typingAWellFormedKeyAutoSavesItWithoutASeparateSaveTap`, `aFieldThatNeverLooksLikeAKeyIsNeverAutoSaved`, `anAlreadySavedValueIsNotReAutoSavedJustFromOpeningTheScreen`; `savingAMapsKeyRetriesAnAlreadyMountedPhoto`; `looksPastSeveralPhotolessCandidatesForTheOneWithAPhoto`). Full suite: 132/132 passing.

## App 1.27.0 - 2026-09-24
- Photos aren't just for lodging anymore: any Events row that's an activity (restaurant, meal, tour, wedding, meeting, etc.) now shows a photo on its detail screen too, the same way flights and hotels already do — as long as it has a Location and/or Address to search. Meals get worded as "restaurant" photos, everything else as "place" photos. Renamed the underlying `HotelPhotoClient`/`HotelPhoto` to `PlacePhotoClient`/`PlacePhoto` since it was never actually hotel-specific (same Google Places API (New) text-search-then-photo lookup, same on-disk cache, same photographer credit). Existing lodging photo caches are unaffected. Tests: 2 new (`wantsPlacePhoto`, `placeNoun`), `HotelPhotoTest.kt` renamed to `PlacePhotoTest.kt` (same 4 tests, updated names).

## App 1.26.0 - 2026-09-24
- Getting your Google Maps key and flight-updates key into the app is now much less fiddly: both fields have a Paste button (no more long-press-select-paste on a masked field) and an eye toggle so you can check what you actually pasted before saving. If you copy a key in the browser (from the Create the key / Open my keys / Open My Apps buttons) and switch back to KL Travel with the field still empty, the app now offers "Found a key on your clipboard. Use it?" — one tap instead of switching apps to paste by hand. Applies to both the first-run setup guide and Settings. Tests: 4 new (offers a well-formed clipboard key, stays quiet on clipboard junk, never nags once a key is already set, "No" dismisses the suggestion).

## App 1.25.3 - 2026-09-23
- First step of the iOS migration: added a `:shared` Kotlin Multiplatform module (Android + iOS targets registered) and moved the first three dependency-free files (`Csv.kt`, `LoungeAccess.kt`, `Seats.kt`) into `shared/src/commonMain`. No user-facing change — same behavior, same tests, now proven to build on the new module structure. The iOS targets are registered but not yet compiled anywhere (that needs a Mac); see the iOS starter brief for the rest of the migration plan.

## App 1.25.2 - 2026-09-23
- README title now shows the full version number (was a static "v1" that never changed) and a test guards it so it can't drift from the build version again. No app behavior change.

## App 1.25.1 - 2026-09-22
- App icon: added "TRAVEL" under the crown-and-KL mark, in the same blue with a cyan glow, so it's easy to tell apart from your other KL apps at a glance on the home screen. `ui/` assets only, no code change. Asset: `app/src/main/res/drawable-nodpi/ic_launcher_fg.png`.

## App 1.25.0 - 2026-09-22
- Transport and Activities tabs now match the Timeline: a divider line between days, and a past day starts collapsed into a "N items" dropdown you tap open (or shut again).

## App 1.24.0 - 2026-09-22
- Timeline: a clearer break between one day and the next (a divider line, not just extra padding).
- Timeline: a past day now starts collapsed into a "N items" dropdown instead of sitting in the list dimmed out. Tap the day's header to open it back up (it stays open until you tap it shut again) or to close it. Today and future days are unaffected and always open.
- Tests: 1 new (buildRows keeps a collapsed day's header but drops its entries and layover, including when every day is collapsed), 119 in all.

## App 1.23.2 - 2026-09-21
- Bundled sheet template is now 2.7 (see Template 2.7 below). No change to how the app reads a sheet.

## App 1.23.1 - 2026-09-21
- Bundled sheet template is now 2.6 (see Template 2.6 below). No change to how the app reads a sheet: empty rows between days are already ignored.

## App 1.23.0 - 2026-09-21
- Google usage limits, inside the app. Settings > Google usage counts this app's Google calls each month (Routes, Places, map loads) and stops at a limit you set. Defaults sit well under Google's free allowance: Routes 3,000, Places 1,000, map loads 3,000. At the limit the feature says so (map hidden, "limit reached, raise it in Settings") instead of calling Google. Limits are included in Backup and restore; the month's count is not.
- Fewer repeat calls: a route is reused for 10 minutes (reopening a screen, flipping between Drive and Rideshare, or standing still no longer calls Google again). The background leave-by check waits 30 to 60 minutes for events more than 90 minutes away instead of every 15, about a third fewer background calls over the 4 hours before an event.
- The route map is loaded only once a route exists, not once empty and again with the line, so each screen open is one map load instead of two.
- Live traffic switch (Settings > Google usage). Off uses plain travel time, Google's cheaper Routes tier with a 10,000 a month free allowance instead of 5,000. On by default; nothing changes unless you turn it off.
- Google's console caps (Settings > Google Maps key > Keep Google free) are still the only hard stop at Google's side; this new counter only sees this app's calls.
- Tests: 15 new (counting and limits, month rollover, no network call at the limit for routes, lounges and lodging photos, route reuse, background throttle, map-load counting on screen, backup of the limits), 118 in all.

## App 1.22.1 - 2026-09-21
- Much smaller download for the phone: 26.5 MB down to 9.2 MB. The APK you install is now a shrunk build (unused code and icons are stripped) instead of the debug build. Same app, same signature, so it installs over the top of 1.22.0 and keeps your data.
- Build note: hand-out APK is `./gradlew assembleSmall` (app/build/outputs/apk/small/app-small.apk); tests still run on the debug build.

## App 1.22.0 - 2026-09-21
- Transport pictures: a flight, ferry, train, bus or tricycle screen now shows a photo of what you will ride. EVA Air BR49 on a Boeing 787-9 shows an EVA Air 787-9; OceanJet shows an OceanJet ferry; Philippine Airlines on a Dash 8 shows that plane. The plane comes from the Aircraft column, or from the live flight lookup if the column is blank. If no photo of that exact plane exists it falls back to the plane type, then the airline.
- Photos are free ones from Wikimedia Commons (no key, no cost), saved on the phone after the first load so they work offline. Interior, seat, logo and map pictures are skipped. The photo is labelled "Example photo, your actual vehicle may differ" with the photographer and licence under it.
- Driving: Settings > My vehicle. Type what you drive (for example 2019 Toyota RAV4), add a photo, or both. Rows where you drive or use a rental car show it. A photo wins over the typed name; with neither, the row says where to add it. The vehicle name is included in Backup and restore (the photo stays on the phone).
- Any transport row: "Add my own photo" (or "Use a different photo") overrides the picture for that row, and "Reset" brings the example photo back. Taxis, Grab and vans show no picture, only the add-your-own button.
- Tests: 24 new (what each kind of row searches for, picking the right file from a real-format Commons response, skipping interiors/PDFs/small files, cache names, backup of the vehicle, and screen-level checks of the photo card), 103 in all.

## App 1.21.1 - 2026-09-21
- Layover fixes, checked against the real Philippines 2027 sheet:
  - The arrival can now come from the Notes ("arrives Taipei 5:25 AM on Feb 23", "arrive 3:20 PM") when End Time is blank. That was the missing Feb 23 layover at Taipei (BR49 to BR184, 2h 30m).
  - Flights days apart at the same airport are no longer treated as a connection (BR184 landing in Tokyo and PR431 leaving Tokyo two days later was showing a false 21h layover).
  - Gaps of 12 hours or more, or with a hotel check-in in between, show as "Stopover in TPE: 22h 25m" (Mar 20 to 21) instead of a red long-layover warning.
  - If two flights meet at an airport and the first has no arrival time anywhere, the card now says "arrival time missing" and how to add it, instead of showing nothing.
- Tests: the real sheet's flights and Caesar Park stay are now a test, plus the new cases (79 tests total).

## App 1.21.0 - 2026-09-21
- Layovers: when one flight lands at the airport the next flight leaves from (within 24 hours), a card sits between them on the Timeline and Transport tabs: "Layover in TPE: 2h 15m", with the landing time and the next departure. Red for a short connection (under 60 minutes), amber-toned for a long one (over 6 hours), and "Connection at TPE at risk" if the times no longer add up. Tap the card to open the next flight, whose lounge list starts at that airport.
- Flight screens show the same card for the flight before and the flight after.
- Live times: if the flight-status lookup says a flight is late ("Arrives 15:45" or "Now departs ..."), the layover moves with it and says "live times".
- Needs the airport codes in the flight Title ("EVA BR49 - DFW > TPE", arrows and "to" also work) and an End Time (arrival, local to the airport) on the first flight. The Start Time of the next flight is its departure. If the codes or End Time are missing, no layover card is shown rather than a wrong one.
- Fix: the lounge lookup now understands titles written with ">" (like the template example "TPE > NRT"), not only arrows and dashes.
- Tests: 12 new (route reading, same-day, overnight, date-line, long, short, delayed, missed, row order) plus a screen-level check of the card.

## App 1.20.4 - 2026-09-21
- Smaller download: the APK now carries 64-bit (arm64) code only, about 3.7 MB smaller (30.1 MB to 26.4 MB), because the phone download from chat was stalling. Every phone made since about 2019 is 64-bit. It installs over the top of the old version like any update.

## App 1.20.3 - 2026-09-21
- Splash screen: tap anywhere to skip the logo video. It still plays to the end if you don't tap. A small "tap anywhere to skip" note sits next to the version number.
- Added an automated tap-to-skip test (Robolectric); it fails without the tap and passes with it.

## App 1.20.2 - 2026-09-21
- AeroDataBox key help rewritten from phone screenshots. The main step is now "Open My Apps": on the Manage Apps page tap the shield icon under Authorization on the default-application row to see the Application Key. The key page (tap the </> Code snippets icon on the right edge, or Chrome > Desktop site) is the alternative.

## App 1.20.1 - 2026-09-21
- Flight key help: "Open my key" for AeroDataBox now opens the Flight status page where the key shows under the Headers tab once you are signed in and subscribed (it used to open the API overview, which never shows a key). Added a "My apps" backup link and the real free-plan limits (AeroDataBox 400 units a month, about 200 lookups; aviationstack 100 lookups a month).

## App 1.20.0 - 2026-09-21
- Swipe left and right anywhere on a bottom-tab screen to move between Timeline, Transport, Activities, Lodging and More. Tapping a tab still works and now slides there.
- Flight updates key: a "Get my free AeroDataBox key" (or aviationstack) button in Settings and in the first-run guide opens the page where you sign up, plus numbered step cards with a button for each step (sign up, pick the free plan, copy the key). The button follows the provider chip you have selected.

## App 1.19.0 - 2026-09-21
- Settings > Google Sheet: "New trip: get a blank sheet" opens a blank copy of the template (no data) in Google Sheets. Tap Make a copy and it lands in your own Drive; then fill it in, share it as Anyone with the link: Viewer, and paste the link. "Use the file" still opens the bundled .xlsx. The first-run setup guide uses the same button.
- The blank template is hosted as a view-only Google Sheet (template 2.5). When the template version changes, the hosted sheet must be updated too.

## App 1.18.1 - 2026-09-21
- Bundled sheet template updated to 2.5 (see below).

## App 1.18.0 - 2026-09-21
- First-run setup guide: the first time the app opens (fresh install only) it walks through the sheet link (with the template button), the Google Maps key (with the numbered how-to cards and the keep-it-free caps), the optional flight-updates key, lounge memberships, and alerts, notification and location permissions, then shows what was done and what was skipped. "Skip setup" is at the top of every screen, each step also has "Skip this step", and there is an "I have a backup file to restore" button on the first screen.
- Settings > About > "Run the setup guide again" reopens it. Phones that already have a trip or key never see it automatically.
- Notification permission is now asked in the guide instead of the moment the app opens.

## App 1.17.1 - 2026-09-21
- Seats: when the Seat column holds more than one seat (for example "Luis 3C / Sabrina 3D"), the flight screen lists every seat on its own line with whose it is ("Seats (2)", "Luis: 3C", "Sabrina: 3D"). Works with "/", ";", "," "&" or "and" between seats, and with the name before or after the seat. Transport list shows "Seat Luis 3C, Sabrina 3D".

## App 1.17.0 - 2026-09-21
- Settings > Google Maps key: new "Keep Google free (usage caps)" card with numbered steps and buttons that open the exact Google Cloud quota pages. Explains that Google has no monthly cap, so you set daily caps (100 Places, 150 Routes, 200 map loads a day), add a $1 budget alert, and leave application restrictions off.

## App 1.16.1 - 2026-09-21
- Splash now plays the whole crown video (10 seconds, no cap, no tap-to-skip) and shows "KL Travel v<version>" under the video.

## App 1.16.0 - 2026-09-21
- New start-up splash: your rotating KL crown video plays full screen on black when the app opens (up to 5 seconds, tap to skip, no sound). Android 12+ phones now show a plain black system splash first so there is no white flash. If the video can't play, the app just opens.

## App 1.15.3 - 2026-09-21
- Seat map button now opens seatmaps.com instead of SeatGuru ("Seat map on SeatMaps"). Known planes (EVA, Philippine Airlines, Cebu Pacific, Cebgo) open their own seat map; any other plane opens that airline's seatmaps.com page; other airlines open seatmaps.com. No search pages.

## App 1.15.2 - 2026-09-21
- SeatGuru button now opens SeatGuru directly (no search). EVA 787-9, 787-10, A330-300 and A330-200, Philippine Airlines A321 and A320 open their own seat map; other planes open that airline's SeatGuru page (Cebu Pacific and Cebgo use the Cebu Pacific page).

## App 1.15.1 - 2026-09-21
- SeatGuru button: the search no longer starts with site: (it starts with seatguru.com).

## App 1.15.0 - 2026-09-20
- Receipts: Expenses > camera button. Take a photo (or pick one from the gallery); the app reads the merchant, date, total and currency on the phone, guesses the category, converts foreign amounts to USD, and lets you check and fix everything before saving. The photo is kept with the expense (tap a receipt row to view it).
- Expenses now show spending by category and the original currency and amount for foreign receipts.
- Local database is now version 5 (existing expenses are kept).
- The app file is bigger (about 28 MB) because the receipt reader is built in, so it works with no signal.

## App 1.14.0 - 2026-09-20
- Settings > Backup and restore: Back up saves your keys, lounge memberships, alert settings, trips (names and sheet links), saved travel modes and expenses to one file; Restore loads it after a reinstall or on a new phone.

## App 1.13.1 - 2026-09-20
- Lounges: the list now shows only the lounges your memberships match, by default. A tappable All lounges chip shows every lounge, with a warning that access may not be given at the others.

## App 1.13.0 - 2026-09-20
- Meals now show on the Activities tab (Activities = everything except transport and lodging).

## App 1.12.1 - 2026-09-20
- Settings > Google Maps key: every how-to step now has tappable links that open the exact Google Cloud page (create project, billing, each API's Enable page, your keys). Same for the API is blocked fix steps.

## App 1.12.0 - 2026-09-20
- New Transportation tab: flights, boats, ferries, trains, buses, drives and transfers (by the Type column), each with flight number, seat and plane when known.
- New Activities tab: activities, tours, wedding events and other things that are not transport, meals or lodging.
- Bottom bar is now Timeline, Transport, Activities, Lodging, More. Expenses, Tools and Settings moved under More.

## App 1.11.2 - 2026-09-20
- Removed the Business / first class ticket option from the lounge card (domestic first class does not include lounge access). Lounges now match only the programs you tick in Settings. The Cabin column is still shown as information.

## App 1.11.1 - 2026-09-20
- Settings > Google Maps key: new Fix: API is blocked error steps (enable Places API (New), allow it on the key, billing, wait). The key steps now say lounges need Places API (New).

## App 1.11.0 - 2026-09-20
- Flight page: new "Seat map on SeatGuru" button that opens the SeatGuru map for that airline and plane (uses the Aircraft column). The airline's own page is now labelled "Change seat on ...".

## App 1.10.1 - 2026-09-20
- App icon (thumbnail) is now the KL crown logo.

## App 1.10.0 - 2026-09-20
- Multiple trips: a trip picker screen (tap the trip name at the top of the timeline, or Settings > Switch or add a trip). Each trip has its own Google Sheet, timeline, lodging, expenses and weather; add, rename, change the sheet, or delete trips. Your existing sheet becomes "My trip" with everything kept.
- Alerts and the home-screen widget follow the trip that is open.
- Local database is now version 4.

## App 1.9.0 - 2026-09-20
- Splash screen with the KL crown logo (Android 12+ system splash plus an in-app one, tap to skip).
- Version numbers: shown in Settings > About and on the splash; files are named with the version.
- Sheet template now carries a version stamp (2.2).

## App 1.8.0 - 2026-09-20
- Business / first class ticket chip on the lounge card switches on automatically from the new Cabin column.

## App 1.7.0 - 2026-09-20
- Hotels renamed Lodging (a tab named Hotels still works).
- Settings button to get a new Google Sheet template.

## App 1.6.0 - 2026-09-20
- Airport lounges with map, navigation and Settings > Lounge access.

## App 1.5.0 - 2026-09-20
- Seat, plane type and airline seat-map link on flights.

## App 1.4.0 - 2026-09-20
- Photos of lodging (Google Places).

## App 1.3.0 - 2026-09-20
- Google Maps key can be entered in Settings, with in-app instructions; web-based route map.

## App 1.2.0 - 2026-09-20
- Fix: lodging confirmation numbers with letters were dropped by Google's data feed; sheet is now read through the CSV export.

## App 1.1.0 - 2026-09-20
- Currency converter, weather per day, home-screen widget, secure passport/booking document vault.

## App 1.0.0
- First version: timeline from your Google Sheet, flight and traffic alerts, routes with Drive / Rideshare / Transit, lodging info, expenses.

## Template 3.0 - 2026-10-08
- New **Website** column on the Lodging tab (column K, appended after Notes so existing sheets' columns don't shift). Optional — only fill it in for a hotel that isn't a major chain the app already recognizes; paste its own site and the app's "Manage booking on ..." button uses that instead of guessing with a search. Styled to match the other headers; How to use tab and version history updated.

## Template 2.7 - 2026-09-21
- Columns are sized to fit their headers (the filter arrow no longer hides "Start Time", "Check-Out Date" and the like) and the long-text columns (Title, Address, Notes) wrap.
- Google Sheets copy: a small Apps Script re-fits the columns to their content every time the sheet is opened or edited (simple triggers, so it needs no approval). Widest column is capped so a long note wraps instead of stretching the sheet. Excel and the downloaded file cannot do this on their own; there use select all, Resize columns, Fit to data.
- Applied to the hosted Google template only. The Philippines 2027 and Alfredo's Wedding sheets are not changed.

## Template 2.6 - 2026-09-21
- Color coding. Every Events row is colored across the whole row by its Type: Flight blue, Boat/Ferry/Cruise teal, ground transport (Transport, Train, Bus, Drive, Taxi, Rideshare, Van...) yellow, Lodging purple, Meal orange, Wedding pink, Activity/Tour/Event green. Other types stay white. Rows on the Lodging tab are purple. It is a conditional-format rule, so a new row colors itself from its Type.
- Space between days: the how-to tab now says to leave two empty rows between one day and the next (the app ignores empty rows). A How-to legend shows the colors.
- Header row is now the same blue across every column (Seat, Aircraft and Cabin included).
- Also applied by hand to the hosted Google Sheet copy, and to the Philippines 2027 and Alfredo's Wedding trip sheets.

## Template 2.5 - 2026-09-21
- Seat column now documents several travelers: "Luis 32A / Sabrina 32B" (name, then seat, people separated by a slash). Note on the Seat header, updated how-to text and example row. Seat-map wording changed from SeatGuru to SeatMaps.

## Template 2.4 - 2026-09-20
- How to use text: meals are on the Activities tab.

## Template 2.3 - 2026-09-20
- Type dropdown now includes Boat, Ferry, Train, Bus, Drive, Tour and Wedding (used by the app's Transport and Activities tabs). How to use text updated; Cabin no longer switches lounge access.

## Template 2.2 - 2026-09-20
- Version stamp on the How to use tab and in the file properties.

## Template 2.1 - 2026-09-20
- Added the Cabin column (Events).

## Template 2.0 - 2026-09-20
- Hotels tab renamed Lodging. Added Seat and Aircraft columns. Confirmation, seat and phone columns formatted as text. How to use tab.

## Template 1.0
- Original Events and Hotels template (KLTravel_Template_v1.0.xlsx).
