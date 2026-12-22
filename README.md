# Octave (working name)
A music player for the files on the phone, in Duskfall 2.0. Native Java, framework only, no lambdas (the build uses dx).

- `PlayQueue`: what plays, in which order (shuffle, repeat, play next, reorder, saved as text). Pure Java.
- `Library`, `Track`: the songs Android knows about, 20 seconds or longer.
- `PlayerService`: background playback, one MediaSession for the lock screen, headphones, Prism and cars.

The app connects with `MediaBrowser` and controls it through the session. After music access is allowed it sends the custom action `reload`.
There is no screen yet.

## Tests
- `test/QueueTest.java` runs on any computer; the command is at the top of the file.
- `test/device/PlayerServiceTest.java` needs the Robolectric set-up that Folio's screen pictures use, with the `R.java` that aapt2 makes.
