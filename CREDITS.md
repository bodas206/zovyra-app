# Credits

ZOVYRA is free software: you can redistribute it and/or modify it under the
terms of the GNU General Public License, version 3 or later, as published by the
Free Software Foundation. See `LICENSE`.

## This project

Written for ZOVYRA. The app, its player, its search and its downloads.

## Third-party code and libraries

- **jsoup** (MIT) - reads the pages this app searches.
- **AndroidX / Jetpack Compose** (Apache 2.0) - the interface.
- **AndroidX Media3 / ExoPlayer** (Apache 2.0) - playback.
- **Kotlin coroutines** (Apache 2.0).

## Code taken from other free projects

When code is taken from another GPLv3 project, it is recorded here with the
project, its author, its licence, and the files it lives in.

- **Flow** (https://github.com/A-EDev/Flow), GPLv3 - its `DraggablePlayerLayout`
  is the reference for the player's expand and collapse motion: one fraction
  driving scale and translation, a spring on release, velocity thresholds, and
  raw pointer deltas scaled to the transformed surface. Any of that motion that
  ends up in this app is derived from that work and is credited here, file by
  file, when it lands.
