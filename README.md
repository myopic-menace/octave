# Octave
A music player for the files on the phone, in Duskfall 2.0. Native Java, framework only, no lambdas (the build uses dx).

- `PlayQueue`: what plays, in which order (shuffle, repeat, play next, reorder, saved as text). Pure Java.
- `Library`, `Track`: the songs Android knows about, 20 seconds or longer.
- `PlayerService`: background playback, one MediaSession for the lock screen, headphones, Prism and cars.

The screens use `PlayerService` directly while they are open; everything else goes through the session.
`MainActivity` holds the window: `HomePage` (the only screen with the background, `Art`), `Tabs` (Library, Playlists, Search), `Detail` and `PlayerPage`. `Menus` has the sheets, `Store` the plays, favorites and playlists.

## Tests
- `test/QueueTest.java` runs on any computer; the command is at the top of the file.
- `test/GroupsTest.java` too.
- `test/device/` (`ScreensTest` draws every screen to pictures) needs the Robolectric set-up that Folio's screen pictures use, with the `R.java` that aapt2 makes.
