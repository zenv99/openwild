# Security & Privacy

OpenWild is built so that **nothing about you leaves your phone** unless you tap it. It goes online to download a region pack when you tap Download, to send a photo you chose to share, and — only if you turn on Online check and tap it — to ask Pl@ntNet about a plant.

| Guarantee | How it's enforced |
|---|---|
| Internet only for region downloads, photos you choose to send, and an optional Pl@ntNet check | `INTERNET` is used by `PackManager` to fetch region packs from GitHub (this repo's "packs" release). It refuses any host other than github.com / githubusercontent.com, HTTPS only (plain http blocked by the network security config, system certificates only), and checks each pack's SHA-256 before installing. Those requests carry no account, ID or location. `PhotoInbox` sends plant photos the user picked to the private OpenWild photo inbox, through the OpenWild upload relay (`relay/`, openwild-relay.q-21f.workers.dev), only after they tap Send on a permission screen that lists exactly what goes (photos re-encoded so no GPS, time or camera data; plant name; stage; the name they want credited). `PlantNet` sends photos to the OpenWild relay (`/v1/plantnet`), which forwards them to Pl@ntNet with a key held only as a Worker secret and stores nothing; the app contains no Pl@ntNet key. CI fails the build if any other permission appears, if plain http is allowed, if network code appears outside `PackManager`/`PhotoInbox`/`PlantNet`, if `PhotoInbox` names any host other than the relay or carries an inbox key, or if `PlantNet` names any host other than the relay and plantnet.org image hosts. |
| Works offline | Identification, search, safety info and photos all run from the downloaded pack with no signal. |
| No tracking | No analytics, ads, crash reporters, accounts, or Google Play Services. |
| No cloud backup | `allowBackup="false"` and backup/transfer rules exclude all app data. CI checks this. |
| Not debuggable | Published APKs are release builds (minified, `debuggable=false`). CI checks this. |
| Camera & photos | Used only on the device for identification; never saved outside the app's private cache. |
| Location | Optional and coarse. Only used on the device to suggest your region. Deny it and pick a region manually. |
| Sharing | "Share sighting", "Wrong ID?", "Feedback" and "Tip" only hand text/a photo to another app **when you tap them**. |
| New regions | Downloaded in the Packs tab, or imported from a file you choose (Packs → Import file). |

## Why Android shows a warning when installing

Any APK installed outside the Play Store from a developer Google doesn't know triggers a Play Protect warning. It's not a malware detection. It goes away once OpenWild is distributed through Google Play or F-Droid. You can also tap "Scan app" / "Send for scan" in the Play Protect dialog.

## Signing key

Releases are signed with a private key held only in CI secrets. **Only install OpenWild from this repo's Releases page.** Local debug builds use the default Android debug key.

## Reporting a problem

Open an issue on this repo.

## Online check (opt-in)

The online check is off until the user taps "Check online" and agrees in a dialog. It then sends only the
photos being identified (re-encoded JPEG: no location, time or camera data), the region and the offline answer
to the private OpenWild inbox through the OpenWild upload relay (the same single host as photo sharing). A GitHub Action in
that private repository identifies them and writes a result file that the phone reads back. The photos are
deleted after the check unless the user ticked "Let OpenWild keep these photos". Results are removed after two
days. The phone never contacts any other server; the cloud check itself fetches reference photos from
iNaturalist, never sending the user's photos there. "Turn off online check" withdraws the consent.

Identify online also asks the Pl@ntNet identify API (plants only, not mushrooms), through the OpenWild relay. A photo is sent only when the person taps Identify online, and only if the phone has a connection; it can be turned off in settings. The relay holds the Pl@ntNet key as a Worker secret (the app has none), keeps no photos or logs, limits each install and stays under the free tier of about 500 identifications a day. Results are shown with the on-device answer and a Pl@ntNet credit. They are not a reason to eat anything. iNaturalist's computer-vision API is not public, so it is not used. No fungi identification service had terms that allow this app to call it.

## Sending photos to improve OpenWild

"Send these photos to improve OpenWild" goes to the private inbox through the same relay. Photo sharing under
CC BY 4.0 and precise location are on by default, with a notice and a switch for each on the send screen and in
About. Photos are re-encoded (no EXIF). The exact coordinates and their accuracy stay in the private inbox; public
files show at most the 0.2-degree cell around a confirmed find, and nothing for rare, protected or traded taxa
(iNaturalist practice). There is no account and no device ID: the sender is a SHA-256 hash of a random id the app
made for itself, and the inbox keeps a per-hash record of how many reports a maintainer confirmed, used only to
order the review queue and weight candidate labels. "How sure are you?" and the optional background are
self-reported and count for little next to that record.

The send also carries the day the plant was seen (from the photo's own date, else the camera's clock, else the day of sending; the hour when known). The photos themselves still carry no EXIF. With no signal, a send is saved in the app's private storage and goes out by itself when the phone is online, even after the app is closed or the phone restarts. Each send has a random id so a retry is not filed twice, and the waiting count with a "Send now" button is in About.
