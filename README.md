# Phone

A simple, private phone app for Android. Incoming calls always get the full call screen, calls
can be recorded automatically from the first second, you can answer with a quick SMS or
WhatsApp message instead of picking up, and it blocks numbers together with
[SpamWall](https://github.com/jayveerraj/SpamWall).

Everything stays on the phone: no internet permission, no account, no analytics.

## Features

### Calls that fill the screen

- **Always full screen.** Some phones (Motorola, for example) show an incoming call only as a
  small banner while you're using another app, and you have to answer from the notification.
  Phone opens its call screen itself whenever a call comes in, also over other apps. Turn it
  off in *Settings → Always full screen* to get a banner while the phone is unlocked instead.
- **Like an iPhone:** *slide to answer* while the phone is locked (no answering from a pocket),
  *Answer* / *Decline* buttons while it's unlocked.
- **Leave the call screen any time.** Go home, check an OTP in your messages, open another app:
  the call keeps going. Come back with the green *Return* banner at the top of Phone, the call
  notification, or the call chip in the status bar on newer Android versions.
- Volume buttons silence the ringtone. The screen turns off at your ear.

### Who's calling

Besides the contact's name and SpamWall's verdict, the incoming call screen shows what the
network and the number itself reliably say, all worked out on the phone:

- **Network caller name.** Where the network sends the caller's name (CNAP), numbers that aren't
  in your contacts show that name, with the number below it. *Settings → Network name for
  contacts* also shows it for saved contacts, in small text under their name.
- **Number series** for callers that aren't contacts: *Telemarketer (140 series)*, *Bank or
  financial service (1600 series)*, and *International call · Country* for numbers from
  another country than your SIM's. A series says what a number is, not whether it's safe: most
  scam calls come from ordinary numbers.
- **Earlier calls** from your call log: "3 previous calls · last 2 days ago", or "No previous
  calls".

Phone doesn't show the operator or state a number belongs to: since number portability, the
number no longer tells them reliably.

### Announce caller

*Settings → Announce caller* has Phone say who's calling while the phone rings: "Ann Lee is
calling", or "Call from 9 8 7 6 5 4 3 2 1 0" digit by digit for numbers without a name. Choose
**Always** or **Only with headphones or Bluetooth**; it's off (**Never**) until you turn it on.

- The first announcement comes after about one ring, then again every few seconds while the phone
  keeps ringing. Answering, declining, the volume keys or *Silence* stop it at once.
- It plays like the ringtone, at ring volume, on the speaker and connected headphones. It stays
  quiet whenever the ringtone would: in silent or vibrate mode, or when Do Not Disturb silences the
  call. Callers Do Not Disturb lets through (starred contacts, repeat callers) are announced.
- Hidden numbers, calls SpamWall labelled and calls that come in during another call are never
  announced.
- It uses Android's text-to-speech engine (Speech Services by Google on most phones), in the
  language set there. Phone only starts it while a call rings.

### During a call

Mute, keypad (tones), speaker, Bluetooth and wired headset, hold, add a call, swap and merge
(conference, see [Conference calls](#conference-calls)), call waiting with *Hold & answer* or *End & answer*, and choosing the SIM when
there's no default (with *Remember for this number*, see [A SIM for each number](#a-sim-for-each-number)).

### Conference calls

- After merging calls into a conference, tap **Manage** under *Conference call* to see who's in
  it. The list follows the call: people show up as they join and disappear when they leave.
- Each person shows their contact name, or the number. **Private** takes them out of the
  conference into a call of their own; the conference waits on hold (tap it at the top to swap,
  *Merge* brings everyone back together). **End** hangs up on just that person. Each button only
  shows when the network allows it for that person.
- The top says whether the conference is active (and for how long) or on hold. *End for everyone*
  ends the whole conference.
- It's part of the call screen, so it also works over the lock screen. Back or the arrow returns
  to the call controls.
- Some networks, often for VoLTE conferences, don't tell the phone who's in the conference. Phone
  then says "Participants aren't available for this call"; *End for everyone* still works.

### Call recording

- **Auto-record calls** (*Settings → Call recording*): on or off, for incoming calls only or
  for all calls. Recording starts the moment a call connects, so you never have to start it
  in the middle of a conversation.
- An **Auto-record tile** for Quick Settings (edit your tiles and drag *Auto-record* in) switches
  auto-record on and off and shows which calls it records. Without microphone access it opens
  Phone's Settings to allow it first.
- A **Record** button on the call screen for single calls.
- Recordings go to the shared `Recordings/Phone` folder (Android 12+; `Music/Call recordings`
  before), where file managers and music players find them. *Recordings* in Phone plays,
  shares and deletes them, and Recents shows a microphone next to recorded calls.

Android keeps the audio of a call itself for the apps that come with the phone. Phone records
from the microphone instead, and what the microphone gets during a call depends on the phone:
both voices, mostly yours, or silence. Phone tells you on the call screen when Android gives it
silence; another *Sound source* in Settings or the speaker may help. Check the law where you
live before recording calls: some places require telling the other person.

### Quick replies

*Message* on an incoming call declines it and sends a short reply ("Can't talk now. I'll call
you back."...):

- **SMS** goes out right away, from the SIM the call came in on.
- **WhatsApp** opens the chat with the reply typed in; tap send. WhatsApp offers no way for
  other apps to send on their own.

Edit the replies in *Settings → Quick replies*. Missed calls in Recents have the same replies.

### Call back reminders

*Remind me* on an incoming call declines it and reminds you to call back **in 15 minutes**,
**in 1 hour** or **in 3 hours**. Every call in Recents has the same *Remind me*.

- When it's time, a notification shows who to call back: tap it or *Call back* to call,
  *Message* for the quick replies, *Dismiss* to let it go.
- Upcoming reminders are listed at the top of Recents, to call right away or cancel.
- Reminders survive a restart of the phone. Phone doesn't ask for the exact alarms permission,
  so a reminder can come a few minutes late, sometimes more when the phone has been lying unused
  or battery saver is on.
- Sound and pop-up are set in Android's notification settings for Phone, under *Call reminders*.

### Missed calls

Phone shows missed calls itself, instead of Android's plain notification:

- **One missed call** shows the contact's name and photo, or the number with SpamWall's verdict
  ("Silenced by SpamWall: Telemarketing"), with **Call back** and **Message** (the quick replies,
  by SMS or WhatsApp).
- **Several** become one notification, "3 missed calls" and who called; tap it for the missed
  calls in Recents. When they all came from the same person, *Call back* and *Message* stay.
- **Opening Recents** marks the missed calls read (in the call log too, so other apps see them
  as read) and removes the notification. Calling back, messaging or swiping it away does too.
- Calls blocked by SpamWall or by Android's blocked numbers never show: they weren't missed, and
  Recents lists them as blocked. Calls SpamWall only silenced rang quietly, so they do show.
- The lock screen shows only "Missed call" until you unlock. Vibration and the rest are in
  Android's notification settings for Phone, under *Missed calls*.
- Without the phone permission or with Phone's notifications turned off, Android shows its own
  missed-call notification again.

### Blocking, with SpamWall

- **Block** a number from an incoming call, from Recents or from a contact.
- Blocked numbers go into Android's own blocked numbers list, which works for every call,
  contacts included, and for every app.
- **With [SpamWall](https://github.com/jayveerraj/SpamWall)** installed and connected
  (*Settings → Connect SpamWall*):
  - every number you block is also added to your SpamWall rules, so SpamWall's connected
    messaging apps block its messages too;
  - incoming calls and Recents show SpamWall's verdict for numbers that aren't contacts
    ("Silenced by SpamWall: Telemarketing series");
  - series, country and shared list blocking keep working through SpamWall itself.

### Speed dial

- **Long-press 2–9** on the empty dialpad to call the contact or number on that key. A key with
  nothing on it asks whether to assign someone and opens the picker. A small dot under a key
  shows it has a speed dial.
- **Long-press 1** calls your voicemail (on the SIM chosen on the dialpad, if any). Phone tells
  you when your SIM has no voicemail number.
- **Settings → Speed dial** lists keys 2–9 to assign, change or remove. Search your contacts
  (and choose the number, for contacts with several) or type any number.
- A speed dial keeps the number and the contact's name as they were when you assigned it, so it
  keeps working after the contact is deleted.
- Once you've typed something, long-pressing a key just types it: a slow press in the middle of
  a number never calls anyone.

### A SIM for each number

On dual SIM phones, Phone remembers which SIM to call a number on, for example your office on
the work SIM and family on the other one:

- Tick **Remember for this number** under the SIM chips on the dialpad, or under the SIMs on the
  call screen when Android asks which SIM to use. On the dialpad the box is already ticked for a
  number with a remembered SIM: choose another SIM to change it, untick it to forget it.
- From then on, calls to that number from Recents, Contacts, Favorites, speed dial, the dialpad
  and the missed call and reminder notifications go out on that SIM, however the number is
  written (`+91 98765 43210`, `098765-43210`).
- A contact's numbers show the SIM they're called on (*Calls on SIM 2*, or *Default SIM*); tap it
  to choose another SIM or go back to the default.
- Choosing a SIM on the dialpad without ticking the box is for that one call.
- When the remembered SIM is no longer in the phone, calls go out as usual: on the default SIM,
  or Android asks. The choice works again once the SIM is back.
- Phone never changes Android's default SIM. Calls other apps place themselves follow Android's
  SIM settings; numbers they open in Phone's dialpad get the remembered SIM. Phones with one SIM
  see none of this.

### And the usual

- **Recents** grouped by number and day, missed-calls filter, SIM labels, and actions per call:
  message, remind me to call back, add or open contact, block, copy, delete.
- **Contacts** with search by name or number, **Favorites** (starred contacts) one tap away.
- **Dialpad** with T9 search of names and numbers, tones, paste (long press the number), `+`
  (long press 0), speed dial and voicemail (long press 1–9) and a SIM choice on dual SIM phones,
  remembered per number if you like.

## Permissions

| Permission | Used for |
|---|---|
| Phone, call log, contacts | Placing and showing calls, Recents, caller names (given by Android to the default phone app) |
| Notifications, full screen | The incoming call screen, the call notification and missed calls |
| Microphone | Call recording, asked for when you turn it on |
| SMS | Quick replies by SMS, asked for the first time you send one |
| Run at startup | Setting call back reminders again after the phone restarts |

Phone has no internet permission.

## Building

Requires JDK 17+, the Android SDK (compileSdk 37) and a checkout of
[SpamWall](https://github.com/jayveerraj/SpamWall) next to this one: Phone builds SpamWall's
client library from it.

```sh
git clone https://github.com/jayveerraj/SpamWall.git
git clone https://github.com/jayveerraj/Phone.git
cd Phone
./gradlew :app:testDebugUnitTest :app:assembleDebug
```

Use `-PspamwallDir=<path>` if SpamWall is somewhere else. Release builds on GitHub Actions are
signed when the `PHONE_KEYSTORE_BASE64`, `PHONE_KEYSTORE_PASSWORD` and `PHONE_KEY_ALIAS` secrets
are set.

## Releases

Download the newest signed APK: [Phone.apk](https://github.com/jayveerraj/Phone/releases/latest/download/Phone.apk).
Every signed build on `main` replaces the APK in the `latest-build` release.

After installing, open Phone and tap *Set as default* so Android uses it for calls.

## Credits

- [Fossify Phone](https://github.com/FossifyOrg/Phone) (GPL-3.0), whose call handling showed the
  way for several parts of Phone: keeping the calls in one place for the call screen and the
  notification, choosing which of two calls is shown on top, opening the call screen from the
  in-call service while the phone is unlocked, and the call screen's lock screen and proximity
  handling. Phone is written in Compose and doesn't contain Fossify's code; its license, the
  GPL-3.0, is also Phone's.
- [call_manage](https://github.com/Chooloo/call_manage) by Chooloo, which inspired Fossify's
  call manager.
- Icons from [Material Design icons](https://github.com/google/material-design-icons) by Google
  (Apache 2.0).

## License

[GPL-3.0](LICENSE)
