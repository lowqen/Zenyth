## What's New

### Added

- **Play a bot**: 36 characters and 25 engine levels wait in the new _Play_ tab, with a challenge mode, a friendly one with hints and take-backs, and blindfold games.
- **Your Renju rating**: a few games against the bots give you an estimate with its range, a chart, and who to play next. It is not an official rating.
- **Taraguchi-10**: play the whole opening against a bot, with the swaps, the limited areas and the ten offered fifth moves.
- **A library for your databases**: open, rename, merge or split them, and find one by name. Deleted ones stay in a trash for 30 days, and the database you had moves in by itself.
- **Folders in the library**: connect a folder on your phone and use the `.db` files in it directly.
- **Reviews that stay**: finished reviews are kept, and one you stopped goes on from where it was.
- **Share a review**: the board, the accuracy and the win-rate curve in one picture.
- **A new joseki home**: a learning path, an opening atlas and every course. Your own joseki can be tagged, searched and saved one at a time.
- **Your colours**: the app follows your wallpaper on Android 12 and later, or pick an accent, a palette and one of nine app icons under _Settings ▸ Design_.
- **Your font**: use the phone's own, or a TTF or OTF file.
- **Japanese**: the whole app, the bots and their lines included. Official joseki lessons are in English for now.
- **The sound of a stone**: a short wooden click when a stone lands. It is silent when your phone is, and _Settings ▸ General_ turns it off.
- **The board for TalkBack and keyboards**: TalkBack reads every point and says each move, and the arrow keys with Enter place a stone.

### Improved

- **A faster engine**: Rapfi 0.45.3 reads about a third more positions a second than before on a Galaxy A16. The figure is approximate.
- **Much smaller databases**: those kept in the app move to a new format once. One of 8.17 million positions went from 79 MB to 9 MB.
- **Large databases**: a bar says what is happening while one is prepared and opened. One that needs more memory than your phone has free is turned down with the reason.
- **Saving a database**: only what changed is written, and it can happen during a search.
- **A clearer review report**: one table compares both sides, followed by the moves that mattered and what to play instead.
- **A new evaluation graph**: gold points mark the moves that swung the game, and dragging along it goes to a move.
- **Research tabs**: review, move order, openings and rankings share one look, and the opening board shows the game count of every next move.
- **Smoother to use**: tabs, pages, cards and covers glide in. Choose what moves and how fast under _Settings ▸ Design_.
- **A floating tab bar**: only the chosen tab shows its name. Settings moved to the gear at the top right.
- **Engine console**: see the engine's messages or every line, filter them, and save them to a file.
- **Battery**: an analysis left in the background stops 30 minutes after you leave the app. _Settings ▸ Engine_ changes the time or turns this off.
- **First start**: a short new setup for the language and notifications.

### Fixed

- **Forbidden points in Renju**: Black's forbidden points were not marked on the board and could be played.
- **The engine closing in the background**: Android could stop it for using the processor after its service had ended too early.
- **The board you left**: the one set aside when a link or a database opens is still offered after the app has been closed.
- **Saved reports**: the table of grades came out crooked in English and Chinese Markdown files.

### Removed

- **Playing the full engine on the board**: games are played in the _Play_ tab now. One you had going is offered on the board with _Back to my board_.
- **Position proof and the review queue**: both are gone from the research tab.

---

<details>
<summary>All changes</summary>

### New Features

- **play**: Play 31 bots with a style of their own, and 25 engine levels
- **play**: Add bots that adapt to the game, bot lines and blindfold games
- **play**: Negotiate the Taraguchi-10 opening with a bot
- **play**: Estimate a Renju rating, play reference games and move record files
- **play**: Give the bots a tab of their own
- **play**: Fold the rarely used game options behind one line
- **library**: Merge databases and split one by opening
- **library**: Set the position a database opens on
- **library**: Keep the app's databases in the ZDB format
- **library**: Draw covers from the opening, with its code and name
- **library**: Open a database on the board from its cover
- **library**: Say what a large database is waiting for
- **engine**: Ship Rapfi 0.45.3
- **engine**: Save databases as a journal of changes, also during a search
- **engine**: View, filter and save the engine console
- **review**: Keep reviews, continue stopped ones and share a card
- **review**: Carry the engine's log in reports
- **review**: Show a review's work on the board and its progress in a bar
- **review**: Rebuild the report around one table and the moves that mattered
- **board**: Redraw the evaluation graph
- **board**: Show engine readings as tiles
- **board**: Play a sound for every stone
- **board**: Read the board aloud and play from a keyboard
- **explorer**: Show the game count of every next move
- **research**: Give the four tabs one look
- **joseki**: Add the joseki home, the opening atlas and course pages
- **joseki**: Ship curriculum 2026.12.06.5
- **joseki**: Search by title, class, tag and note
- **design**: Add accents, palettes, app icons, fonts and motion controls
- **design**: Add a Cupertino style
- **design**: Take the accent from the wallpaper by default
- **settings**: Redraw the first page as tiles, and add About and licence pages
- **onboarding**: Draw the first setup on one board
- **i18n**: Add Japanese

### Bug Fixes

- **engine**: Read forbidden points again
- **engine**: Keep the service up while the engine works in the background
- **engine**: Hold database queries while an analysis runs
- **board**: Keep the board set aside across a restart
- **board**: Drop the yellow tint around the board
- **openings**: Put the third stone of every opening picture on the right
- **rankings**: Let the filters scroll away with the list
- **review**: Line up the grade table in Markdown reports
- **library**: Refuse a database that does not fit in memory
- **app**: Tell a first launch by what the app left behind

### Performance

- **engine**: Tune the dot-product build with a profile from a phone
- **engine**: Free the engine's memory while a database is converted
- **library**: Convert databases in the background before they are opened
- **app**: Compile the app's own screens ahead of time
- **motion**: Start a movement once the new page is built

### Dependencies

- **deps**: Update Kotlin to 2.5.0, Gradle to 9.9.4, Hilt to 2.61 and the Android libraries
- **deps**: Build the engine with NDK r30

### Chores

- **game**: Remove the old engine-game code
- **ci**: Check the engine's public source and its build against the shipped files
- **fdroid**: Bring the recipe to 0.17.0

</details>

**Full Changelog**: [v0.16.0...v0.17.0](https://github.com/lowqen/Zenyth/compare/v0.16.0...v0.17.0)

---

### Downloads

#### Android

- **arm64**: `Zenyth-0.17.0.apk` (Android 8.0 or later, 48.5 MB)

[Verify the APK](https://github.com/lowqen/Zenyth#readme) using the package name and signing-certificate SHA-256 fingerprint below.

    dev.gomoku.rapfidroid
    F8:30:FF:50:9B:96:CB:A8:01:3E:B0:0D:1B:DB:C2:F4:FE:EF:41:C9:35:03:D5:06:B3:C9:DA:65:22:A9:B9:2E

#### Source

- **Engine**: [lowqen/rapfi at `d8c1a3ac`](https://github.com/lowqen/rapfi/tree/d8c1a3acfc4be5b6e667e625e6b2a9368e6a66dd) is the corresponding source of the Rapfi engine in this APK (GPL-3.0-or-later)
- **App**: BSD-2-Clause. Every notice is in [LICENSES.md](https://github.com/lowqen/Zenyth/blob/main/LICENSES.md)

### Installation

**Android**: download the APK and open it. It installs over 0.16.0 and keeps your settings, databases and games.  
**Before you update**: 0.16.0 cannot open a database once it is converted, so export any you may want to take back.
