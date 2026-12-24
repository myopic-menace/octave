Octave 0.19.2: tidier with large text, and numbers that agree

Fixed
- Opening an empty playlist, or "Recently played" before anything was played, closed Octave. It opens now.
- Short messages stand above the small player instead of covering it.

Large text and small phones
- Titles, buttons and rows are no longer cut off or broken in the middle of a word. Octave's own words get a little smaller first, so they stay whole.
- The equalizer's labels no longer run together, and all have the same size.
- The names of the headphone modes and the count of new songs keep their shape.

Numbers
- A song's length is the same on Home, in the player, in the small player, on the lock screen and on the widget. For some files Android only guesses the length; Octave now shows the real one as soon as the song is open.
- After midnight Home names the night it still is, so "Friday night" stays Friday until 5 AM.

Behind the scenes
- Every screen is now checked at phone size, on a small phone and with large text before each release, together with the numbers, the Back button, settings and coming back to Octave. A tester also taps around at random over badly named files, and makes sure that no song is lost.
