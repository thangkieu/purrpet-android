# Purr Pet

A small pet that lives on your Android home screen: a cat, a dog, a marimo (a little moss ball) or a goldfish. You can have as many as you like, also several of a kind.

- **Care:** tap Feed, Play or Clean on the widget. The ring on each button shows how full that need is. Good days of care make it grow from baby to young to adult.
- **Company:** tap the pet to stroke it, and it asks how you are.
- **A surprise:** about one tap in 20, it does a somersault instead of its usual move.
- **Hide and seek:** now and then Play starts a game. Tap the box, cup or pot you think it hides in.
- **Gifts:** after a good day a gift waits beside the pet. Tap it, or the bubble over it, to put it in the pet's gallery.
- **A gallery for each pet:** its gifts, the ages it has grown to and the moves you've seen. Tap the pet in the app, or its name on the widget.
- **Festive rooms:** the room is decorated for Christmas, Chinese New Year, Hari Raya Puasa, National Day, Mid-Autumn and Deepavali. A switch in the widget's settings turns that off.
- **Your own cover:** the top of the app shows up to 12 photos and videos of yours, and takes its colours from them. Tap it for the next one, or hold it for all of them. Without any it shows the Purr suite's painted cat.
- **Every size from 2×2 to 4×4** has its own layout. Hold the widget and choose its settings to pick the pet, its name, and a light, dark, frosted or see-through look.

The app itself is where you add, rename, start over with or remove a pet and see its gallery. It has the theme, Google Drive and the backup file in Settings. It asks for no permissions, and uses the internet only for Google Drive once you connect it. Built with Kotlin, Jetpack Compose, Glance, WorkManager and DataStore, with the Purr suite's fonts, Nunito and Be Vietnam Pro.

## Install on your phone

1. On your phone, open this repository's **Releases** page and download **purrpet.apk** from the newest version (or from **latest**, the newest test build).
2. Open the downloaded file. Android asks whether to allow installing apps from that source. Allow it, then tap **Install**.
3. Open Purr Pet and tap **Add to home screen**, then tap the new widget to pick a pet. Or add and name your pets in the app first.

## Bring your pet from Purr Widgets

The pet widget began in [Purr Widgets](https://github.com/thangkieu/purrlook-android). To move your pets with their names, ages and gifts:

1. In Purr Widgets, open Settings and tap **Export** under Backup file.
2. In Purr Pet, open Settings and tap **Import** under Backup file, then pick that zip. Only the pets, the album and the theme are read from it. That album was shared by all pets, so its gifts go on the shared shelf.

Importing replaces the pets already in Purr Pet, after showing you what's in the file. **Go back** in Settings undoes it. From then on the two apps are separate: caring for a pet in one doesn't change the other.

## Google Drive backup and sync

Off until you tap **Connect Google Drive** in Settings and pick an account. Then:

- **Sync** keeps your pets the same on every phone connected to that account. It runs a few seconds after a tap on the widget, about every half hour, and each minute while the app is open. The theme, the covers and the widgets stay separate on each phone.
- **Backups** are saved each week, or when you tap Back up now. The last five from each phone stay. Your covers are in them, so a backup can be large if you have videos. An app without pets is never backed up by itself.
- **Restore** shows the date, the pets and the number of gifts and covers, and asks first. What you had is kept, up to five times over, so you can go back.

Purr Pet asks Google only for `drive.file`, so it sees the folder "Purr Pet backups" that it made and nothing else in your Drive. The files go straight from your phone to your Drive. There is no Purr Pet server.

### How sync works

Each phone writes one sync file of its own and reads the others' (`core/Sync.kt`, `data/PetDrive.kt`). Signing in, uploads, the schedule and the messages come from [the Drive library](https://github.com/thangkieu/purr-components/tree/main/drive) the Purr apps share. A pet has a shared id, and each thing about it (its name, each need, each gift, each move, its care days) has the time it last changed. The later change to each thing wins, so stroking a pet on one phone doesn't undo the meal it had on another. Removed pets are remembered too, so they don't come back. A new pet, gift or move makes older versions ask for an update instead of guessing.

### Google Cloud, once

Google only lets the app in after this, in [Google Cloud](https://console.cloud.google.com):

1. Make a project called Purr Pet and turn on the **Google Drive API**.
2. Under **Google Auth Platform**, set the app name to Purr Pet, the audience to External, add the scope `https://www.googleapis.com/auth/drive.file`, and publish the app so it is **In production**.
3. Add a client of the type **Android** with the package name `com.thangkieu.purrpet` and this SHA-1 of the signing key: `53:8F:65:43:F4:EC:FF:E8:56:A3:C0:44:B1:B6:09:A9:2D:3A:C9:6C`.

Nothing from there goes in the code. A build signed with another key, such as one made on your computer, needs an Android client of its own.

## Add a pet

1. Put its pictures in `app/src/main/res/drawable-nodpi`, named `pet_<species>_<age>_<picture>.webp`: 74 for each age, called the same as the cat's. Start with the baby. Until an older age has its own, the pet keeps the drawings of the age before. The build stops and lists the files if an age is incomplete.
2. Add one entry at the end of `Species` in `core/Pet.kt`: its label, home, what it chases and what it hides in. Never rename or remove a species, because saved pets use the name.
3. If you like, add its somersault too: `flip_1` to `flip_12`, drawn the right way up. The app does the turning. Without them it uses pictures it already has.
4. Only for a new home, thing to chase or hiding place: add it to `Home`, `Chase` or `HidingPlace` in the same file, then its picture and sizes where the compiler asks for them.

The tests go through every species, age and picture by themselves.

## Add a festive room

1. Add an entry to `Festival` in `core/Festival.kt`: the holiday's treat, whose date it uses, and how many days before and after to decorate.
2. Add its pictures. The wall, skirting, floor, rug, big corner piece, string, window and fish bowl's garland are `.webp` files in `drawable-nodpi`. All but the bowl's come in a light and a dark version. Name them, except the window and the bowl's, in `values/drawables.xml` and `values-night/drawables.xml`.
3. Give its wall colour and pictures in `widgets/PetDecor.kt`, where the compiler asks for them, and update the text of the switch in `widgets/PetSetupActivity.kt`.

To see a room on any day, tap the title "Pet" in the widget's settings seven times, then "Festive room". "Play the surprise" is there too, and "Surprise on every tap".

Hari Raya Puasa and Deepavali follow the dates MOM announces, about June each year. Add the new ones to `Gifts` in `core/Gifts.kt`.

## Make a release

Push a tag with the version number to a commit on main, or publish a release with a new tag on GitHub. GitHub Actions tests it, builds the signed release APK and publishes it under that tag as `purrpet.apk`.

- `v1.0.0` becomes a normal release. A tag with a suffix, like `v1.0.0-beta.1`, is a test build and is marked pre-release.
- `versionCode` is the Build workflow's run number, so it goes up with every build. Keep the workflow in `build.yml`: a new workflow file would start again from 1, and phones refuse to go down.
- For custom release notes, add `.github/release-notes/v1.0.0.md` before tagging. If you publish the release page by hand, paste the notes in there.
- Every push to main also updates the rolling `latest` test build, which calls itself "build 12" in the app.

### The signing key

The key is not in the repo. The workflow reads it from two repository secrets, `PURRPET_KEYSTORE_BASE64` (a PKCS12 keystore as base64) and `PURRPET_KEYSTORE_PASSWORD`. It is the same key as Purr Widgets, named `purrlook` in the keystore. `SIGNER_SHA256` in `build.yml` pins its certificate, and builds of main and tags stop before publishing if the key is missing or different. Keep a private backup: without the key, neither app can be updated in place.

## Build it yourself

```
git clone --recurse-submodules https://github.com/thangkieu/purrpet-android.git
./gradlew :app:testDebugUnitTest :app:assembleDebug
```

The covers come from the library the Purr apps share, in the [Purr components](https://github.com/thangkieu/purr-components) repository. It's here as the submodule `libs/purr-components`, which stays at one version until you update it. In a clone without it, run `git submodule update --init`. The release build leaves out unused library code (`app/proguard-rules.pro`).

Needs JDK 17 or newer and the Android SDK (API 37). A build made this way is signed with your own computer's debug key, so it can't install over a downloaded Purr Pet.

## Copyright

Made with ❤️ by [thangkieu](https://me.purrspective.uk) in Singapore

© 2026 thangkieu. All rights reserved. See LICENSE.
