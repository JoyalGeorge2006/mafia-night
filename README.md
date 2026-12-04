# Mafia Night

Offline Mafia party game for Android. One phone hosts a room over WiFi or its hotspot. Others join. No internet, no accounts, no ads.

- `engine/`: pure Kotlin rules engine, room/host controller and the local socket server. Tested on the JVM.
- `app/`: Android app (Jetpack Compose). Auto-find rooms with Android NSD, manual host address as backup.
- Roles: Mafia, Doctor, Detective, Townsperson. The host plays with a random role. The host phone is the voice narrator.

Run tests: `./gradlew :engine:test`
