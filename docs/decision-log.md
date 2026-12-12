# Decisions made while the owner was away

Choices made without asking, so they can be reviewed later. Each says what was chosen and how to change it.

## v1.36.1 – v1.37.0
- **WhatsApp voicemail in two steps.** WhatsApp drops captions on audio, so the "Voicemail for my call at …" text goes as its own message first, then the recording (MyPhone's button or a notification). The user taps Send each time; nothing is auto-sent.
- **Typed notes keep the old prefix.** Only voice notes use "Voicemail for my call at dd/MM/yyyy HH:mm"; text-only notes still start "[Re. my call on …] =>".
- **New look (v1.37.0).** Grouped rounded lists in Recents, Contacts and Frequents; numbers spaced like the stock dialer; green instead of mauve accents; dark-mode avatars; compact birthday rows; Android-style Settings rows.

## v1.38.0 (backlog batch 1)
- **"Call back in 30m" is one fixed button** on the incoming-call screen (15m / 1h stay in Message). It declines with "Can't talk right now, I'll call you back in 30 mins." and sets an in-app reminder.
- **Meeting-end reminder** is set 2 minutes after the busy meeting ends when you decline with the "In a meeting until …" reply.
- **Double-call guard is on by default** (Settings → Sounds & calling). It asks once when calling the same number again within 10 seconds, or a 4th time within 10 minutes with no answer. Emergency numbers and * / # codes are never held up.
- **Auto-tidy Recents is off by default** (Settings → Call screening). When on, it hides numbers with at most 2 calls, 3+ days old, that aren't saved, starred, noted, blocked or spam, from "All" only; a footer shows them again. Android's call log is untouched.

## v1.39.0 (backlog batch 2)
- **"Usually around now" on Favorites** sits above the Favorites grid, only when your call history shows a pattern for this time of day (same engine as the dialpad row).
- **Texting several missed calls**: long-press a call in Recents to start selecting; "Text" sends each person their own SMS (never a group MMS). Blocked numbers can't be selected. If SMS permission is missing MyPhone asks once; if refused, nothing is sent.
- **Driving auto-reply is off by default.** "Driving" means Android Auto / car mode is on, or a Bluetooth audio device whose name looks like a car (brand names, "car", "Uconnect", "SYNC"…). Only saved, non-spam contacts get the fixed text "Driving right now. I'll call you back when I stop." (no custom message yet; can add one if wanted).

## v1.40.0 (backlog batch 3)
- **Call list mode** builds on the existing Call Queue: after each call the banner asks "How did it go?" (Done / No answer / Call back, optional note). "No answer" sends the person to the back of the list, at most 2 tries. "Call back" sets a 1-hour reminder. The note is saved on that call. At the end a summary stays up with "Share summary" until closed (before, the queue just vanished).
- **Flash call** rings for about 7 seconds after dialling starts, then hangs up; if they pick up it hangs up at once. No note prompt or follow-up card after it. Started from the Recents call menu ("Flash call (rings briefly)"). Per-contact presets were not added.
- **SIM toolbox** (overflow menu → SIM toolbox): per SIM, the own number when Android knows it, plus Balance & validity / Data left / My number via USSD. Defaults: Jio *333# / *333# / *1#, Airtel *123# / *121# / *282#, Vi *199#, BSNL *123# / *124# / *888#, MTNL *444#. Codes are editable per SIM and kept on the phone (not in Vault backups). Menu-style USSD (needing replies) only shows its first screen.
- **Fix found by the layout check:** the Call Queue's "End queue" ✕ was a 28dp tap target; now 40dp.

## v1.41.0 (integrations batch 4)
- **MyPhone now posts the missed-call notification itself** (Android hands this to the default phone app, as with Google's Phone app). One missed call gets Call back, Message (type the reply in the notification; sent as SMS, or the SMS app opens if MyPhone may not send SMS) and Remind in 1h. Several missed calls show a count and names. Opening Recents clears it and Android's missed-call count. It is built from the call log, so another app can't fake its content.
- **Out-of-office auto-reply is off by default.** "Away" means a current calendar event titled like Out of office / OOO / Vacation / Holiday / Leave / Sick / Away / PTO… that is all-day or at least 4 hours. Saved, non-spam contacts you miss get "I'm away until Mon 15 Dec and will get back to you when I'm back."
- **Quiet until my alarm** = Strict Focus Shield until the next Clock alarm (MyPhone's own reminders ignored), or 7:00 next morning when no alarm is set. In Settings (call screening) and as a Quick Settings tile "Quiet till alarm".
- **Assistant shortcuts not added:** Google Assistant's "call X on <app>" (App Actions) only works for apps installed from the Play Store. "Hey Google, call Mom" already goes through MyPhone as the default phone app.

## v1.42.0 (integrations batch 5)
- **"Send to contact" share target.** Share any text (address, link, note) from another app → "Send to contact" → pick a person (name, nickname or number, or type a number) → SMS or WhatsApp opens with the text filled in. You tap Send there; MyPhone never sends it itself.
- **Running late is SMS only.** The banner shows from 30 minutes before a meeting until 15 minutes after it starts, only when the event has other attendees. Attendees are matched to your contacts by email, then by exact name; only those with a phone number are listed. Each ticked person gets their own SMS ("Running about 10 minutes late for "Design review". Sorry!"); 5/10/15/20 minutes. WhatsApp was left out because it would need one WhatsApp screen per person. ✕ hides the banner for that meeting.
- **Client calls go to the calendar through a notification, not silently.** Off by default (Settings → Sounds & calling → "Client calls to Calendar"). "Client" is now one of the ready-made contact tags. After a call with a number tagged Client that connected for at least 10 seconds, a notification "Add "Call with <name>" to your calendar?" opens your Calendar app's new-event screen filled in (start/end, direction, length, in-call notes, marked Free); you tap Save there. Fully automatic logging would need MyPhone to hold calendar *write* access, which the app has deliberately never requested since v1.18.0 (a test enforces it). **Your answer (12 Dec):** keep one tap; MyPhone stays without calendar write access.

## v1.43.0 (batch 6)
- **Photo notes live with the call note.** Recents → a call's menu → "Note & photos" (renamed from "Note"; also in a contact's call list). Camera opens your camera app and saves straight into MyPhone's private folder; Gallery uses Android's photo picker. Neither needs a camera or storage permission. Photos are shrunk to 2048 px and turned upright. They stay on the phone: they move with a cable/Wi-Fi phone-to-phone transfer, but are not in Vault backups or Google's cloud backup (size), same as voice memos. Tap a photo to view, share or delete it.
- **Automatic weekly backup goes to a folder, not straight to Google Drive.** MyPhone has no internet access, so it can only write through Android's folder picker. Google Drive usually isn't offered there, so pick a phone folder (e.g. Documents). Your phone's own Google backup (already on, end-to-end encrypted) separately covers MyPhone's data. Once a week, while the battery isn't low, MyPhone saves an encrypted `.myphone` file (the same file as Export, restored with Import), keeping the newest 4 that it made. The passphrase is kept on the phone, sealed with an Android Keystore key, so the backup can run unattended. If a backup fails, you get a notification and Settings shows why.

## v1.44.0 (batch 7: picked from my unanswered idea lists)
You hadn't chosen from my last two idea lists (7 integrations, 4 conveniences) before going to sleep. I built the ones that need no new sensitive permission and left the rest for you (see "Waiting for you" below).
- **Expected calls from Calendar.** An unsaved number written in one of today's events *you made yourself* (title, location or notes, any format: "Plumber 98200 11223") isn't scored or auto-rejected as suspected spam, and still rings during meetings when "silence unknown callers in meetings" is on. The call screen already showed the matching event. Events with other guests don't count, so a spammer can't get through with a calendar invite. Numbers you reported, and calls whose caller ID fails the carrier check (spoofed), stay blocked. Always on; no setting.
- **"Use as contact photo".** In Gallery / Google Photos → Use as → "Contact photo (MyPhone)" → pick the contact. The picture is cropped to a centred square automatically (no manual crop screen) and saved to the contact in Android's contacts at 720×720. Phone-only (temporary) contacts aren't offered.
- **Resume music after calls is off by default** (Settings → Sounds & calling). It sends one "Play" when the last call ends, only if something was playing when the first call started and it hasn't already resumed on its own. Most reliable on outgoing calls; on incoming ones some phones pause the music before MyPhone can see it was playing.
- **No-signal fallback is on by default** (Settings → Sounds & calling, or "Don't ask again" in the dialog). Only when every SIM reports no service: before calling, MyPhone asks Call anyway (first, since Wi‑Fi calling may still work) / WhatsApp call / Google Meet. Emergency numbers and */# codes never ask; if the phone can't tell (no permission), it doesn't ask.

### Waiting for you (not built)
- Missed calls from WhatsApp, Signal, Telegram and Meet in Recents: needs Notification access.
- Automatic Delivery Pass when you open Swiggy, Zomato or Uber: needs Usage access.
- Tasker / MacroDroid hooks: sends call events to another app.
- Send my location by SMS: needs the location permission.
- One-tap group call: merging several calls depends on the carrier, and it's risky to build without testing on your phone.

## v1.45.0
- **Quiet hours for Work contacts is off by default** (Settings → Sounds & calling). It uses the same hours as "Work SIM quiet hours" (7 PM–9 AM and weekends unless you change them there), on any SIM. Contacts tagged Work ring silently then, and if you don't answer they get "Off work right now. I'll call you back tomorrow." by SMS. Calling again within 5 minutes rings normally (for urgent cases). VIPs, emergency numbers and Delivery Pass always ring.
- **Gentle ringing was not built.** MyPhone doesn't play the normal ringtone (Android does), so ramping it up would mean changing your ring volume during each call; if anything went wrong it could stay quiet and you'd miss calls. Most phones have this built in: Settings → Sound → "Vibrate first, then ring gradually".
- **Crash fix (important, existed since v1.11.0).** On phones with older time-zone data (Android 10/11 without a time-zone update), opening the dialpad or a contact crashed MyPhone: the time-zone table used the new name "Europe/Kyiv", which those phones don't know. Unknown names are now skipped, with "Europe/Kiev" as a fallback. Found by the Android 11 emulator run once it printed crash logs.
- **Emulator test suite (GitHub) is green again on the Pixel 7.** It had failed on every push since mid-afternoon (before the overnight work). Causes:
  - the notification shade was left open over the app;
  - the Android 11 time-zone crash above;
  - flows that never scrolled on a small screen or at large fonts;
  - checks that looked for phone numbers Android masks or now shows with spaces;
  - a share check broken by shell quoting.

  Now: Pixel 7 (Android 14) passes everything, including live blocked, incoming and outgoing calls, one-tap Recents delete, "Send to contact", alarms and zero crashes. The small phone (Android 11, 130% font) passes all live checks. Its last flow issue, a leftover search on the main screen, is fixed but not yet confirmed by a run. A failed flow now prints the screen, crash log and foreground app, and the live call checks still run.

## v1.45.1 (fixes from a code review of tonight's work)
I had a separate reviewer read the night's code. It found no crashes; these were fixed:
- **Weekly backup could stop for good** after a force-stop or an OEM battery cleaner (Android drops the job, Settings kept saying "On"). MyPhone now puts the job back whenever it starts, which includes any incoming call.
- **Out-of-office and expected calls now only use your own calendar events.** Before, a public-holiday calendar ("Summer bank holiday"), a partner's shared "Vacation" or a colleague's "annual leave" invitation could trigger "I'm away" texts, and an event on a subscribed calendar could vouch for a caller.
- **A spoofed caller ID keeps its spam warning** even if the number is in your calendar.
- **No "Off work" text after an emergency-callback ring.**
- **Contact photos go on the Google copy of the contact** (not WhatsApp's or Telegram's copy, which those apps overwrite).
- **"Use as contact photo" only takes pictures from other apps**, so another app can't use it to read MyPhone's private files.
- **Music resume survives a second call** arriving within 1.5 s; two backups can no longer run at once; deleting a call (or clearing history) deletes its photos.
- Not changed: Recents still labels an expected caller's past calls as suspected spam (the label is worked out separately there). Minor; can align later.

## v1.46.0 (making the app bug-free, smooth and fast)
- **Stay in Touch removed** at your request. Its saved data stays in backups (so restoring an older backup still works) but nothing reads it any more.
- **Favorites redesigned:** large avatar tiles without frames; tap calls, long-press opens the contact; more columns on wide screens; a cake badge on the photo for birthdays and anniversaries; a hint when there are no favorites yet.
- **Bug hunt** (four reviewers: calls, data, screens, system). Fixed: contact edits overwriting every email/note/address and renaming WhatsApp copies; Recents delete removing neighbouring calls; settings-file corruption crash loop; missed-call "Message" needing SMS permission; reminders notifying again after you saw them; MyPhone unblocking numbers you had blocked in Android; announcer and auto-answer during Do Not Disturb; auto-replies from the wrong SIM; a crash path in call screening.
- **Left as is:** callback reminders use Android's alarm-clock alarm, so they show as your "next alarm" in the status bar. That's the only kind of alarm Android never delays, and reminders must fire on time.
- **Speed:** release build optimized by R8 (5.7 MB), startup profile, search off the main thread, background loading. The emulator run now reports cold start, frame times and main-thread disk access with source names.

## v1.47.0 (choose number, remember the default)
- **Your request:** a contact with several numbers asks which one to call, remembers the choice as the default, and the default can be cleared. As in Google's Phone app.
- **Where the default lives:** on the Android contact (its "default number" flag, which Google Contacts also uses), not inside MyPhone. So it syncs with Google Contacts, survives reinstalling MyPhone, and a default you set in Google Contacts works here too. Needs contacts write access, which MyPhone already asks for to edit contacts; if it's missing, MyPhone asks first and then places the call either way.
- **"Remember this choice" is ticked by default.** Google leaves it unticked; you described choosing as setting the default, so it starts ticked. Untick it for a one-off call.
- **Clearing:** "Clear default" under the numbers on the contact, or long-press the number. Long-press also offers "Set as default" and "Copy number".
- **When it asks:** the Call button on a contact in Contacts, Favorites tiles and frequent contacts, search results (unless the digits you typed match one number) and the birthday banner. Anything that already names one number (Recents, dialpad, speed dial, a number row on the contact) calls that number.
- **On-device-only (temporary) contacts** have one number, so they never ask.
- **Also in v1.47.0 (from the code review):** Recents row menus stay on their call when a new call arrives; flash calls don't count time in the SIM picker; Safe Exit's notification rings when the fake call screen can't open by itself (phone unlocked and in use, no "display over other apps"); backups leave out unreadable data instead of saving it empty; no repeat speaker/mute automation when MyPhone is re-attached to a call already in progress.
- **Measured, left as is:** the remaining main-thread disk work is mostly opening MyPhone's own database once when the app starts. Loading the ~20 stores in the background instead would let a blocked caller ring through if a call is what starts the app, so they keep loading before the first call is screened.
- **Second review (of today's code) found and fixed before release:** saving an edited contact could overwrite its default number (the edit now changes the row holding the number the form showed); a backup where a part couldn't be read is now marked so "Replace" restores leave that part alone (the first fix could make such a backup look like an old "everything" backup); block/unblock re-marking of past calls runs strictly in order; Recents row keys use the call date so a full (300-call) history doesn't renumber them; the Recents birthday banner uses the default number too.


## v1.47.1
- **Private calls with Android Auto:** when Telecom hands a live call to another screen (Android Auto, a restart) and back, MyPhone used to treat it as a new call and forget it was a "Dial privately" call, so it could land in Recents. The call's private and flash marks are now kept and restored when the same call comes back (matched by number and the time Android created the call).
- **Measured, not ours:** the emulator report's remaining "resource never closed" and "hidden API" warnings have no MyPhone code in their stack traces; they come from Android and libraries.
