# Octave
A music player for the files on the phone, in Duskfall 2.1. Native Java, framework only, no lambdas (the build uses dx).

- `PlayQueue`: what plays, in which order (shuffle, repeat, play next, reorder, saved as text). Pure Java.
- `Library`, `Track`: the songs Android knows about, 20 seconds or longer. The albums, artists and names in plain letters are worked out once, off the main thread; ask `Library.groups` for them, not `Groups.by`. A folder holds the songs of all the folders inside it too (`Groups.folders`). The Folders list has one level (`Library.topFolders`): what is in Music, and the phone's other folders; the rest are inside those, as a list on top of the songs (`Detail.FolderList`). Ev picked that in the folder lab, 23 December 2026.
- `PlayerService`: background playback, one MediaSession for the lock screen, headphones, Prism and cars.
- `CarMenu`, `CoverProvider`: what Android Auto can open (lists over 500 are cut into parts by letter, so nothing is out of reach), what a spoken request means, and the covers it shows.
- `Loudness`, `Levels`: even volume. `Levels` decodes six short pieces of a song the first time it is up, `Loudness` measures them (BS.1770), and loud songs are turned down to -16 LUFS.
- `Tone`: the equalizer's ten sliders, the ready-made sounds and the person's own. Sounds saved with the five sliders of 0.9.3 and before are carried over. `Mixer` brings them to the music: Android's `DynamicsProcessing` with 60 bands, or the phone's own equalizer, which mostly has five, where that is missing. All songs share one sound session.
- `Spectrum`: how strong each pitch of a song is to the ear. With it `PlayerService.hear` plays two sounds at the same loudness, so that louder doesn't pass for better. `EarTest`: the rounds of tune by ear.
- `Smart`: two things Octave can do on top of the person's sound, each with a switch and off at first. Adjust each song compares a song's `Spectrum`, found once and kept in `Store`, with what music usually looks like, and makes up for part of what goes far beyond that, by 3 dB at most. What is usual comes from Pestana, Ma, Reiss, Barbosa and Black, "Spectral Characteristics of Popular Commercial Recordings 1950-2010" (AES 135). Fuller when quiet gives back the bass that the ear loses at low volume, after ISO 226. Between songs the sound glides, so that nothing breaks the gapless playback.
- A song can have a sound of its own on each pair of headphones (Sound for this song in its menu, `Store.sound`, found by `Track.key`). It takes the place of the usual sound while that song plays, and adjust each song leaves it alone.
  Every pair of headphones has a sound of its own, kept under its name (`Output`); `PlayerService.checkPair` switches when the music moves.
- `Headset`, with `Sony` and `Bose`: battery, noise control and how much of the outside comes in, in the headphones' own language. Pure Java. `Headphones` brings the Bluetooth connection and holds it only between `open` and `close`, because the makers' apps can't connect meanwhile. `HomePage` shows the pair in a small button, which opens `HeadphoneCard`.
- `Quality`: full quality over Bluetooth. `MediaPlayer` already plays 24-bit files with all their bits and at their own rate, so what counts is the codec: `Quality` asks Android for the best one the phone and the headphones share, for each pair that has it on, again at every connection. Android allows that only for headphones linked to the app (`CompanionDeviceManager`), through two methods called by reflection. How to do it was learned from [LdacLock](https://github.com/Chemical118/LdacLock) (MIT).
- `Widget`: the home screen widget in three layouts (card, row, square). `PlayerService` draws it; without the player it shows the last song. Prism draws the card behind it and says so with `duskfall_glass` in the widget options; on other launchers the widget brings its own.
- `Lyrics`: the words saved in MP3, FLAC, Ogg, Opus and MP4 files, with or without times.

The screens use `PlayerService` directly while they are open; everything else goes through the session.
`MainActivity` holds the window: `HomePage` (the only screen with the background, `Art`), `Tabs` (Library, which opens on Playlists, and Search), `Detail`, `PlayerPage` (with `LyricsView` in place of the record) and `EqualizerPage` (`Sliders`, and `EarPage` for tune by ear on top). `Menus` has the sheets, `Store` the plays, favorites and playlists.

## Look
Duskfall 2.1 (one card everywhere: `Glass`, and `Frost` for the same card on the art; pill buttons; mint titles), with what Ev set in the Octave lab on 22 December 2026 in place of the fan and the frosted card: the playing album's colors behind Home (`Art`, down to the bottom of the screen), the cover as a turning record, no card, a plain play icon, and a progress bar in the album's colors (`Art.accents`). The library, lyrics, equalizer, widget and icon follow his picks in Octave lab 2, the same day. The equalizer was picked again in its own lab on 23 December 2026: ten sliders, everything open, Original or Yours, own sounds among the ready-made ones, and tune by ear. The headphones follow lab 3: a small button on Home, and a sheet with everything open, a line icon, battery as numbers, round buttons in the accent and the slider under them.

`Look` holds the two choices in Settings: the playing cover as a turning record or a square with soft corners, and the album's colors or the aurora ones. Ask it for colors, not `Art`, wherever the playing song is shown.

## Tests
- `test/QueueTest.java` runs on any computer; the command is at the top of the file.
- `test/GroupsTest.java`, `LyricsTest.java`, `LoudnessTest.java`, `ToneTest.java` and `HeadsetTest.java` (made-up Sony and Bose headphones) too.
- `test/device/` (`ScreensTest` draws every screen to pictures, `WidgetTest` the widget) needs the Robolectric set-up that Folio's screen pictures use, with the `R.java` that aapt2 makes.

## Thanks
The ready-made sound Even, for the Sony WH-1000XM6, is half of the way to neutral in the average of two measurements, by Kuulokenurkka and Super Review, from [AutoEq](https://github.com/jaakkopasanen/AutoEq) (MIT, Copyright (c) 2018-2022 Jaakko Pasanen).

What Octave knows about the headphones' languages comes from [XM Control](https://github.com/7rulnik/xm-control) (MIT, Copyright (c) 2026 7rulnik) and [bosectl](https://github.com/aaronsb/bosectl) (MIT, Copyright (c) 2026 Aaron Bockelie).
