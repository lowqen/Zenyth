## Zenyth 0.17.0

**Bots to play, a library for your databases, and a faster engine.** This
release brings over most of what Zenyth Web had and the app did not.

### Play a bot

* **36 characters and 25 engine levels.** 31 characters with a style and a
  rating of their own, 5 that adapt to how the game is going, and plain engine
  levels. They run on a separate engine, so your analysis settings and database
  do not change how strong they are.
* **Three ways to play:** *challenge* without help, *friendly* with three hints
  and three take-backs, or everything on. Blindfold shows only the latest
  stones, or none.
* **My Renju rating.** An estimate from your bot games with its 95 % range, a
  chart, what it rests on and who to play next. It is not an official rating.
  Game records can be exported and imported, in the form Zenyth Web uses.
* **Taraguchi-10** against a bot: the swaps, the limited areas and the ten
  offered fifth moves.
* **A tab of its own.** Play is now one of the five tabs, and it is the bots'.
  The board's own mode for playing the full engine, with its opening rules and
  clock, is gone. A game left there is offered on the board with *Back to my
  board*. Settings moved to the gear at the top right, which took the place of
  the light and dark switch; the theme is under Settings ▸ Design.
* **The tab bar floats**, with the name on the chosen tab only.
* **Japanese (日本語).** The whole app, the bots and their lines included. The
  official joseki courses are shown in English until they have a Japanese text.
* **Settings are tiles** with a picture of what each holds, a key that changes the
  theme at once, and a search behind the key at the top right.
* **Stones are heard.** A short wooden click when you, the engine or a bot plays.
  It is silent when the phone is. Settings ▸ General turns it off.

### Design

* **Your colour.** The app takes its accent from your wallpaper on Android 12+.
  Or pick one of nine accents or your own by hue and strength, in four palettes:
  calm, vivid, colourful, faithful.
  The board and the colours that carry a value do not change.
* **Nine app icons**, picked by hand or matched to the colour.
* **Your font.** The phone's own, or a TTF or OTF file up to 10 MB.
* **Motion.** Tabs, pages and library covers move smoothly now. What moves, how
  fast (50 to 200 %) and a higher refresh rate while it does are yours to set.
* A softer light background, a blurred tab bar, and an iOS-like style, Cupertino.

### Library

* **A tab for your databases**, with covers, stats and the openings they hold.
  Open one, rename it, merge several or split one by opening. Deleted ones stay
  in a trash for 30 days. The database you had moves in by itself.
* **New covers:** the opening's three stones on a small board, with its code (D4, I7 …)
  and name. Direct openings are sage, indirect ones lavender.
* **Open from the cover:** ▶ puts a database on the board at once. Databases can be
  found by name.
* **Connect a folder** on the phone to use the `.db` files in it directly.
* **A smaller format (ZDB)** for databases kept in the app. A database of 8.17
  million positions went from 79 MB to 9 MB on a Galaxy A16. Each is converted
  once, in the background after it is added or when the engine first opens it;
  that one took about 70 seconds. The original is replaced only after every
  record has been read back and compared.
  Folder files stay `.db`, and so do exports.
* **Large databases:** a bar over the tabs says what is happening while one is
  prepared and opened. One that needs more memory than the phone has free is
  turned down with the reason.

### Reviews, research and joseki

* Finished reviews are kept, and a stopped one goes on from where it was.
* A share card: the board, the accuracy and the win-rate curve in one image.
* Reports carry the engine's log, one line for each position, on screen and in
  the HTML file.
* A redrawn evaluation graph. Gold points mark the moves that swung the game;
  drag along it to go to a move.
* The report opens on one table of both sides and the moves that mattered, each
  with its advice. Every move is one tap away.
* A review shows its work on the board and its progress in a bar.
* A new joseki home: a learning path, an opening atlas and all courses. Your
  own joseki can be tagged, classed and searched, saved one at a time, and
  opened in the move-order explorer.
* The opening explorer shows the game count of every next move. Without the
  RenjuNet data, openings and rankings show only how to add it.
* The four research tabs share one look, in the order review, move order,
  openings, rankings.
* Removed: the position proof and the queue that reviewed several game files in
  a row.

### Engine

* **Rapfi 0.45.3.** On a Galaxy A16 the dot-product build reads about a third
  more positions a second than 0.16.0's (an approximate figure: the two
  versions' benchmarks search different trees). `BENCH 9557e5ec`, the same on
  the phone as on a PC.
* **Saving a database** writes only what changed, and can happen during a
  search.
* **An analysis left running in the background now stops 30 minutes after you
  leave the app.** Settings ▸ Engine changes the time or turns this off.
* **The engine console** shows the engine's messages or every line, filters
  them, and saves them to a file.

### Accessibility

* TalkBack reads every point of the board, says each move as it is played, and
  can play on a point. On a keyboard the arrow keys move a cursor and Enter or
  Space plays.

### Fixes

* In Renju, Black's forbidden points were not marked on the board and could be
  played. Both are fixed.
* The board set aside when a link or a database opens is still offered after
  the app has been closed.
* The engine could be closed by Android for using the processor in the
  background, because its service had stopped too early.

### Upgrading

* Installs over 0.16.0 with your settings, database and game files intact.
* **0.16.0 cannot open a converted database.** Before updating, export any
  database you may want to take back to an older version.
* A fresh install starts with a short, newly drawn setup — welcome, language,
  notifications — and follows the phone's light or dark theme. An update skips
  the setup and keeps the theme you had.
* The APK is about 2.5 MB larger than 0.16.0's (48.5 MB).

### Licence and source

The engine is **Rapfi, GPL-3.0-or-later**. The corresponding source for the
engine in this APK is **https://github.com/lowqen/rapfi**, tag
`zenyth-v0.17.0` (branch `android`): upstream `3e4856ad` (0.45.3), two blocks
in `Rapfi/CMakeLists.txt` for the Android build, the result-invariant patches
and the ZDB storage as one commit each, and Zstandard 1.6.0 (BSD-3-Clause);
`android/` holds the build options and the profile the dot-product build was
optimised with.

The app itself is BSD-2-Clause and its interface is a port of Yixin-Board
(BSD-2-Clause, copyright 2009 to 2017 Kai Sun). The network weights and the
opening evaluation grades are CC0 1.0. Full notices:
[LICENSES.md](https://github.com/lowqen/Zenyth/blob/main/LICENSES.md), and
inside the app under Settings ▸ About ▸ Licences.
