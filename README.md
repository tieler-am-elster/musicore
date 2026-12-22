# Musicore

An Android app that helps you make sense of a big YouTube Music library. Musicore reads your saved songs, uses an LLM to sort them by genre and mood, organises them into collections, and lets you talk to an assistant that can search, explain and edit your library.

> Status: early development. Musicore is a personal project and has no releases yet; you build it yourself.

## What it does

- **Imports your library.** Bring in songs from a [Metrolist](https://github.com/MetrolistGroup/Metrolist) backup file. Musicore manages YouTube Music songs, not local audio files.
- **Sorts with an LLM.** Every song gets genres and moods. A mood combines feeling, energy, tempo and complexity, so "flat wall-of-sound background for focus" and "energetic and varied for jogging" end up in different places.
- **Collections and structure.** Songs, albums and artists can be grouped into collections, and the sorter can propose a structure for your library.
- **AI descriptions.** The model can write short descriptions of collections and artists.
- **An assistant chat.** Ask for music in plain language. The assistant can look through your library, suggest music from outside it, and create, rename or edit collections and tags. Changes are shown to you first (the "lock edits" option), and songs are only added to your library when you ask for them.
- **Add music.** Search YouTube Music for songs, albums and artists and add them to your library, with AI tagging.
- **Backup and restore** of the app's data from Settings.
- Optional web search for the assistant, and privacy switches such as whether the model may know which songs are saved.

The app has three tabs: Assistant, Library and Saved.

Not yet in `main`: the organising screens, a statistics screen and Google Takeout import are being finished on a separate branch.

## How the AI part works

Musicore calls models through [OpenRouter](https://openrouter.ai) with **your own API key**. You enter the key in Settings; it is stored encrypted with a key held in the Android Keystore. Defaults are a Claude Haiku model for sorting and DeepSeek Chat for the assistant, both changeable in Settings. Sorting runs have a spending cap (default $1 per run) so a large library can't cost more than you expect.

Your library lives in a local database on the phone. Only what a request needs is sent to the model.

## Building

Requirements: JDK 21, the Android SDK (platform 37, build-tools 37) and a device or emulator running Android 8.0 (API 26) or newer.

```sh
git clone https://github.com/tieler-am-elster/musicore
cd musicore
echo "sdk.dir=/path/to/Android/Sdk" > local.properties
./gradlew :app:assembleDebug
```

The APK is written to `app/build/outputs/apk/debug/`. Install it with `adb install`.

To install a build next to your regular one, with its own separate database, pass an application ID suffix:

```sh
./gradlew :app:assembleDebug -PappIdSuffix=.test
```

Unit tests: `./gradlew :app:testDebugUnitTest`.

## Tech

Kotlin, Jetpack Compose with Material 3, Room 3 (with exported schemas and migrations), WorkManager for long sorting runs, Coil for images, and kotlinx.serialization. Code is under `app/src/main/java/com/vldrzh/musicore/`:

| Package | Contents |
| --- | --- |
| `ui` | Screens, navigation, theme |
| `assistant` | Chat service, tools the model can call, prompts |
| `sorting` | OpenRouter client, song sorter, description writer |
| `structure` | Proposals for how to organise the library |
| `manage` | Library edits (collections, tags) |
| `data` | Room entities, DAOs, migrations, backup |
| `metrolist`, `youtube` | Backup import and YouTube Music lookups |

## License

Released under the MIT License, chosen when the repository was created. The LICENSE file was on the old `master` branch and is not yet in `main`.
