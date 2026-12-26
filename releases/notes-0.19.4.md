Octave 0.19.4: Optimize library remembers what is done

- Optimize library now leaves out songs it has already been through. It only looks up songs that are new, that another app changed, or that still miss a part you turn on, such as lyrics.
- That includes songs where nothing was found and changes you turned down. When a service gave no answer, that part is tried again next time.
- A new switch, Check all songs again, does everything from the start. It shows once some songs are done.
- The first run after this update still looks into your songs once to see what they have. After that, it is only the new ones.
