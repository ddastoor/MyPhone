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
