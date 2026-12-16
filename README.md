# Scores App

An Android app for browsing football results and upcoming fixtures, built with Kotlin and Jetpack Compose. The Phase 2 version adds an assistant that drives the app through tools, and a separate Flutter companion app that can exchange a match with the Android app.

## What it does

- Results tab for finished matches, Upcoming tab for fixtures that have not started
- Each match card shows both teams, the score (or "vs"), the kickoff time, a favourite button and a delete button
- Tapping a card opens the details screen, a second activity started with an explicit Intent
- An admin mode: log in with a PIN to add matches, change scores, reschedule, delete for everyone and import matches from Flutter. Regular users browse, favourite and remove matches from their own view only, and ask the assistant for help
- Dark mode and a favourites-only filter, both saved with DataStore
- One column on phones, two columns from 600 dp upwards
- An Assistant tab where you describe what you want in plain English and the model calls app tools to read and change the same Room data
- A separate Flutter app in `flutter_scores/` that receives a match from Scores and can send a fixture back

## Assistant

The assistant is a small agent loop, not a chat box bolted onto the list. The system prompt lists the tools the model may call, and the model answers with JSON actions such as:

```json
{"actions":[{"tool":"update_score","arguments":{"matchId":5,"homeScore":2,"awayScore":1}}]}
```

`AgentEngine` runs each action against the repository, sends the results back as a `TOOL_RESULTS` message, and repeats until the model gives a plain answer or six steps have passed. A delete waits for a confirmation dialog before the tool is executed.

The model is reached with an OpenAI-compatible chat-completions request, so the same client works with Gemini (the default), OpenAI, Groq, OpenRouter or a local Ollama server. The base URL, model name and API key are editable from the settings icon in the Assistant tab and stored only on the device. With no key the app switches to an offline planner that understands a fixed set of demo commands, so the loop can still be shown without a network.

The tools are `list_matches`, `get_match`, `list_teams`, `set_favorite`, `update_score`, `reschedule_match`, `add_match`, `delete_match`, `set_dark_mode`, `set_favorites_only`, `open_match_details` and `get_app_status`. `add_match`, `update_score` and `reschedule_match` are checked against the admin session before they touch the shared database. `set_favorite` and `delete_match` work for both modes, but for a regular user they write to the personal overlay in DataStore instead of the match row. The assistant is told the current mode in its system prompt, and `get_app_status` reports each allowed action (including `favoriteIsPersonal` and `deleteIsPersonal`) so it can explain the limit instead of retrying. The top bar and the Assistant tab show the active mode.

## Admin mode and regular users

Tap the lock icon in the top bar and enter the PIN (the default is `1234`). The top bar shows which mode is active under the app name, and the lock icon is open for an admin and closed for a regular user.

**Admin**

- sees the **Add match** button on the Results and Upcoming tabs;
- can import a fixture sent from Flutter;
- can edit scores and reschedule matches from the details screen;
- can favourite a match;
- can delete a match for everyone.

Every admin change is written to Room and appears on all screens immediately.

**Regular user**

- can view matches and open the details screen;
- can favourite a match and remove a match from their own list;
- sees no score, reschedule or add controls;
- can still ask the assistant to show, favourite or remove matches.

The regular user's favourites and removals are stored in DataStore (`user_favorite_ids` and `user_hidden_ids`), so they do not change the shared match rows. An admin sees the full shared list; logging in as admin also shows matches that the regular user removed. The assistant applies the same rules: it refuses `add_match`, `update_score` and `reschedule_match` for a regular user, while `set_favorite` and `delete_match` only change that user's personal overlay.

The admin can change the PIN and log out from the same dialog. The login state and PIN are kept in DataStore on the device only. This is a local demo lock, not an account system.

## Flutter companion

`flutter_scores/` is a standalone Flutter project. It has its own in-memory fixture list, details screen and add-fixture form. The two apps talk through explicit Android intents on the same device, so there is no server or account:

- Scores to Flutter: "Open in Flutter" on the details screen starts the Flutter activity with the match extras, and Flutter opens that match in its own details screen.
- Flutter to Scores: "Send to Scores" starts the Scores `MainActivity` with the same extras. Scores shows a confirmation dialog and inserts the fixture through the repository.

The native side of the bridge is `ui/FlutterBridge.kt` in the Android app and `android/app/src/main/kotlin/.../MainActivity.kt` in the Flutter app. The Flutter UI reaches its host through the `com.example.scoresapp/bridge` method channel.

## How it is built

- Kotlin 2.0.21, AGP 8.7.3, minSdk 24, targetSdk 35
- Jetpack Compose with Material 3
- Room for the teams and matches tables, with foreign keys and a relation object
- DataStore for the user settings and the assistant configuration
- OkHttp for the chat-completions request
- MVVM: Compose screen -> view model -> repository -> Room / DataStore
- Flutter 3 (Dart) for the companion app

## Tests

Android unit tests use JUnit 4, Mockito and MockWebServer:

```
gradlew.bat testDebugUnitTest
```

They cover the repository, the tool registry, the agent loop, the offline planner and the HTTP client. The Espresso test in `app/src/androidTest` checks the three tabs, the mode label and the Flutter import dialog; it needs a device or emulator (`connectedDebugAndroidTest`). Flutter has its own unit and widget tests:

```
cd flutter_scores
flutter analyze
flutter test
```

## Project layout

```
app/src/main/java/com/example/scoresapp/
    ScoresApplication.kt
    agent/               LLM client, agent loop, tool registry, offline planner
    data/local/          entities, DAO, database, seed data, settings
    data/repository/     MatchRepository
    ui/                  activities, view models, assistant screen, formatting, bridge
app/src/test/            JUnit and Mockito unit tests
app/src/androidTest/     Espresso UI tests
flutter_scores/          standalone Flutter companion app
```

## Building

The build needs JDK 17 or 21. In Android Studio set the Gradle JDK to 21, or from the command line:

```
./gradlew assembleDebug
```

The APK is written to `app/build/outputs/apk/debug/app-debug.apk`. More detail, including the assistant settings and the Flutter steps, is in `SETUP.md`.

## Team

| Name | Student ID |
|------|------------|
| Ali Yahya Mohamed Gaber | 2023170374 |
| Mohamed Omar Ahmed Mokhtar Harash | 2023170524 |
| Baraa Abdullah Fathy Othman | 2023170135 |
| Youssef Samy Hanna Shafiq | 2022170517 |
| Mohamed Hassan Mohamed Abdeltawab | 2022170363 |
| Mostafa Walid Metwally Mohamed | 2023170616 |

The division of work is described in `TEAM_CONTRIBUTIONS.md`, and the abstracts are in `ABSTRACTS.md`.
