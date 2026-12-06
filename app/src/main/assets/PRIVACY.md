# KL Travel privacy policy

Effective November 11, 2026 (version 5.5.0). Applies to the KL Travel Android app (package com.kl.travel). Developer: KL Ventures.

## The short version

- KL Travel has no server and no user accounts of its own. Your trips, settings, email passwords and documents stay on your phone.
- The app talks directly to the services you set up (your Google Sheet, your email, Google Maps and the others listed below). Only the data each feature needs is sent, and only to that service.
- The free version shows Google AdMob ads. Ads are the only third party that receives data you did not choose to send.
- There is no analytics or tracking SDK. Crash reports stay on your phone unless you choose to share one.

## What the app stores on your phone

- Your trips, events, lodging, expenses and settings.
- API keys you enter (Google Maps, flight status, Claude), kept in the app's private storage.
- Email account details for the email import, with passwords encrypted on the device.
- Receipt photos and expenses. Receipt text is read on your phone with Google ML Kit's on-device text recognition; the photos are never uploaded.
- Documents and photos you add to the Vault, behind your screen lock.
- Confirmation screenshots you attach to an event or stay (booking confirmations, boarding passes, tickets, QR codes). They are picked with Android's photo picker, which gives the app only the pictures you choose, and are never uploaded, shared with a trip, shown on a web link or put in a backup file. Deleting a trip deletes its screenshots.
- A crash report, if the app crashes (see below).

Uninstalling the app deletes all of it. Android cloud backup of the app's data is turned off. The in-app Backup feature saves a file only where you choose (for example your own Google Drive or Files). Email passwords and Google sign-in are never included in a backup.

## What is sent, and to whom

Each item is sent only when you use the feature it belongs to.

| Feature | Sent to | What is sent |
|---|---|---|
| Your trip sheet | Google (Sheets, Drive) | Reads the trip sheet whose link you paste; when you add or edit entries, writes rows to your own sheet using your Google sign-in |
| Maps, routes, place photos | Google Maps Platform, with your own API key | Addresses and place names from your trip; your location only when you pick "My location" as the starting point |
| Flight status | AeroDataBox (RapidAPI) or aviationstack, with your own key | Flight numbers and dates |
| Weather | Open-Meteo | Trip locations and dates |
| Currency converter, and converting trip costs to your "Show costs in" currency | Frankfurter, ExchangeRate-API | Currency codes only (and, for a cost already paid, the day it was paid) |
| Email import | Your email provider (Gmail via IMAP, Outlook via Microsoft Graph, or the IMAP server you enter) | Your sign-in, to read recent emails. Read-only: nothing is sent, deleted or changed |
| Claude email reading (optional) | Anthropic, with your own Claude API key | The text of a booking email that none of the built-in rules recognize |
| Transport photos | Wikimedia Commons | Aircraft or vehicle names |
| Pro purchase | Google Play Billing | Handled entirely by Google Play |
| Giveaway codes | The KL Travel code checker (a Google Apps Script) | The code you type, to mark it used |
| Ads (free version) | Google AdMob | See below |
| Sharing a trip (optional) | The people you choose, through the app you pick (text, email...) | A file with the trip's events and stays, its sheet link, your name and how you get to each place. Never your keys, accounts, expenses, packing list or settings |
| Web link (optional) | The people you send it to, through the app you pick | A link with the trip sheet's ID, the trip's name and your name. Opening it shows the trip in their browser: the page (hosted on GitHub Pages) reads the sheet straight from Google, like anyone with the sheet's link can. For pictures and weather, the visitor's browser also sends place, hotel, city and airline names to Wikipedia and Wikimedia Commons and city names to Open-Meteo, and loads a Google map only when they tap Show map. Costs are not shown. The app sends nothing to the website, and GitHub's privacy policy applies to visits |
| Group (optional, off until you turn it on) | Your trip's Google Sheet ("Group" tab), using your Google sign-in | Your name, Google email, and either your Google Maps location-sharing link or your current location, its accuracy, your battery level and the time; your battery level and when it was read are also updated while the app is open (when it opens, then at most every 10 minutes after a change of 5 points or more); plus pings ("Luis wants your location") |
| KL Master Config (optional, after Sign in with Google) | Google (Sheets and Drive), your own Google account | Finds or makes one private spreadsheet called "KL Master Config" in your own Google Drive (never shared with anyone). KL Travel writes its settings there (your Google email, the app's package name, version and signing fingerprint, the web page address, and your Google Maps and flight keys, only in the "KL Travel" tab) and reads them back to fill in setup. Nothing is sent anywhere else |
| Manage booking and seat-map links | Airline, hotel and seat-map websites | Nothing; the links open in your browser, where those sites' own policies apply |

These services handle your data under their own privacy policies. The developer never receives, sells or shares your data.

## Ads

The free version shows banner ads from Google AdMob. AdMob may collect device information, such as the advertising ID, IP address and app activity, to show and measure ads. If you are in the EEA, the UK or Switzerland, the app asks for your consent before any ad is requested, and you can change your choice at any time in More > Settings > About > Privacy choices (ads). Buying Pro removes ads completely, and no ad requests are made after that. Google's policy: https://policies.google.com/technologies/partner-sites

## Location

Location is only ever taken while KL Travel is open. The app does not request or use background location. It is used in three ways:

- When you pick "My location" as the starting point on an event, to work out routes and leave-by times from where you are. It is sent only to Google's routing service for that purpose and is not stored.
- Group (only if you turn on "Show me on this trip's group map"). If you choose "Through the trip sheet", your current location is written into the Group tab of that trip's Google Sheet when you open the app, when someone in the group pings you while the app is open, and once when your battery reaches 5% while the app is open. Only your latest location is kept (each update replaces the last one), and turning sharing off removes it. If you choose "Google Maps location sharing" (the default), only the sharing link you paste is stored, and Google Maps handles your location under Google's policy. Everyone who can open that trip sheet, including anyone with its link, can see its Group tab.
- Low-battery alert (only while you are on a trip's group map). The app checks your battery level about every 15 minutes, including when it is closed. When it reaches 5%, it writes into the Group tab, once, your battery level and the last location the app saved while it was open, with the time it was taken (for example "last seen 4:12 PM"), so your group is notified and can route to you. No new location is taken for this. That saved location stays on your phone until then, and is never used for ads. You can turn this alert off in More > Group, and choose whether it can go out again after charging past 10% or at most once a day.

## Permissions

- Location (precise and approximate): optional, for "My location" as a starting point and, if you turn it on, Group. While the app is open only; KL Travel never asks for background ("all the time") location.
- Notifications: optional, for leave-now and flight alerts the app creates on your phone.
- Internet and network state: to reach the services above.

## Crash reports

If the app crashes, a description of the error (the app version, the phone model and Android version, and the technical error) is saved on your phone. It is never sent automatically. You can share it from More > Settings > About, using the app you choose, or delete it there.

## Children

KL Travel is not directed at children under 13 and does not knowingly collect information from them.

## Your choices

- Each feature is off until you set it up, and you can remove any key, email account or sheet in Settings.
- You can change ad consent in Settings, or remove ads with Pro.
- You can turn Group sharing off at any time in More > Group; your location is removed from the trip sheet.
- You can delete everything by clearing the app's data or uninstalling it.

## Changes and contact

If this policy changes, the new version will ship inside the app and its effective date will change. Questions: poleman16ft@gmail.com
