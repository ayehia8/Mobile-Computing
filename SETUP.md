# Build setup

## Requirements

- Android Studio, or a JDK 17/21 plus the Android SDK
- Internet access on the first Gradle sync
- Optional: a Gemini API key for the online assistant
- Optional: the Flutter SDK for the companion app in `flutter_scores/`

## Open the project

1. **File > Open** and select the repository root, not a file inside it.
2. Accept the prompt to trust the project.
3. Let Gradle sync. It downloads Gradle 8.9, AGP 8.7.3, Kotlin 2.0.21 and the libraries on the first sync.
4. If Android Studio asks for an SDK, install **Android 15 (API 35)**. `local.properties` is created automatically and must never be committed.
5. Pick an emulator or a device and press **Run**.

## Versions

- Gradle 8.9, Android Gradle Plugin 8.7.3, JDK 17 source level
- Kotlin 2.0.21 with the Compose compiler plugin
- KSP 2.0.21-1.0.28, required by Room
- compileSdk and targetSdk 35, minSdk 24
- Room 2.6.1, DataStore 1.1.1, Lifecycle 2.8.7, Compose BOM 2024.10.01
- OkHttp 4.12.0 for the assistant request
- JUnit 4.13.2, Mockito 5.14.2, MockWebServer 4.12.0 for the unit tests
- Flutter 3 / Dart 3 for `flutter_scores` (tested with Flutter 3.50.2)

If you change the Kotlin version, the KSP version has to start with the same number. For Kotlin 2.0.21 that means KSP 2.0.21-1.0.x.

## Layout

```
settings.gradle.kts
build.gradle.kts
gradle.properties
ABSTRACTS.md                    the abstracts, including the Phase 2 one
TEAM_CONTRIBUTIONS.md           work split across the six members
app/build.gradle.kts
app/src/main/AndroidManifest.xml
app/src/main/java/com/example/scoresapp/
    ScoresApplication.kt
    agent/            LlmClient, OpenAiCompatibleClient, AgentEngine, ToolRegistry, OfflinePlanner, Models
    data/local/       Entities, Daos, AppDatabase, MatchWithTeams, SeedData, SettingsDataStore
    data/repository/  MatchRepository
    ui/               view models, activities, AgentScreen, MatchFormatting, FlutterBridge, Theme
app/src/main/res/values/        strings.xml, themes.xml
app/src/main/res/values-night/  themes.xml
app/src/test/                   JUnit + Mockito unit tests
app/src/androidTest/            Espresso UI tests
flutter_scores/                 standalone Flutter companion app
```

Each Kotlin file sits in the folder that matches its `package` line. If you add a file, put it in the matching folder or the compiler will not find it.

## Using the data layer

```kotlin
val vm: MatchViewModel = viewModel()
val results by vm.results.collectAsStateWithLifecycle()
val upcoming by vm.upcoming.collectAsStateWithLifecycle()

LazyColumn {
    items(results, key = { it.match.id }) { item ->
        Text("${item.homeTeam.name} ${item.match.homeScore} - ${item.match.awayScore} ${item.awayTeam.name}")
    }
}
```

## Assistant setup

Open the **Assistant** tab and tap the settings icon. Three fields control the model:

- **Base URL**: defaults to `https://generativelanguage.googleapis.com/v1beta/openai`, Gemini's OpenAI-compatible endpoint. Change it for OpenAI, Groq, OpenRouter or a local Ollama server.
- **Model**: defaults to `gemini-2.5-flash`.
- **API key**: a Gemini key from Google AI Studio, or the key for whichever provider the URL points at. It is stored in the app's own DataStore and is not written into the source tree.

Leave the key empty, or turn on **Force offline demo mode**, to use the built-in planner. It understands a small set of commands such as "show upcoming matches", "mark Al Ahly as favourite", "set the score of Pyramids vs Zamalek to 2-1", "add a match between Pyramids and Zamalek tomorrow at 20:00", "delete the Al Ahly match" and "turn dark mode on". This keeps the agent loop demonstrable without a network.

The request is a normal `POST {baseUrl}/chat/completions` with a Bearer token, a system prompt that lists the tools, and the chat history. Each model reply is parsed as a JSON action list, the actions run against the repository, and the results go back as a `TOOL_RESULTS` message. The loop is capped at six steps so a confused model cannot run forever. A `delete_match` action is held until the user confirms it in the dialog.

## Admin mode and regular users

Match data is managed by an admin. Tap the lock icon in the top bar and enter the PIN; the default is `1234`. The same dialog changes the PIN and logs out. The top bar shows `Admin mode` or `Regular user mode` under the app name, and the lock icon is open for an admin and closed for a regular user.

- Admin: the **Add match** button is visible, a fixture from Flutter can be imported, scores and kickoff times can be edited, and the assistant can call `add_match`, `update_score`, `reschedule_match` and a global `delete_match`. Changes go to Room and every screen updates from the same flows.
- Regular user: the add, score and reschedule controls are hidden. The user can favourite a match and remove a match from their own list. Those choices are stored in DataStore (`user_favorite_ids` and `user_hidden_ids`) and are applied as an overlay, so the shared match rows in Room are unchanged. The assistant refuses `add_match`, `update_score` and `reschedule_match`; its `set_favorite` and `delete_match` calls only update the personal overlay.

The logged-in flag and PIN are stored in DataStore and are not sent anywhere. This is a local demo lock, not an account system, so the PIN is not a security boundary for the database itself.

The Assistant tab shows the active mode under its title (`Admin mode` or `Regular user mode`). The system prompt also tells the model which mode it is in, and the `get_app_status` tool returns `canAddMatch`, `canUpdateScore`, `canReschedule`, `favoriteIsPersonal` and `deleteIsPersonal`, so the model explains the restriction instead of repeatedly trying an action it is not allowed to do.

## Running the Flutter companion

`flutter_scores/` is a normal Flutter project. It needs an Android SDK that `flutter doctor` can see, plus JDK 17 or 21 for its Gradle build.

```
cd flutter_scores
flutter pub get
flutter run
```

To build an APK instead:

```
flutter build apk --debug
```

Install both APKs on the same device or emulator. From a match in Scores, tap **Open in Flutter companion**; Flutter starts on that match. In Flutter, open a fixture and tap **Send to Scores**; Scores opens an import dialog and, when an admin confirms, adds the fixture.

The handoff uses explicit intents and the same extra names on both sides:

| Extra | Meaning |
|-------|---------|
| `bridge_home_team` | Home team name |
| `bridge_away_team` | Away team name |
| `bridge_kickoff` | Kickoff as epoch milliseconds |
| `bridge_home_score` | Home score, or `-1` when there is none |
| `bridge_away_score` | Away score, or `-1` when there is none |
| `bridge_favorite` | Favourite flag |

Scores detects the Flutter package through the `<queries>` element in `AndroidManifest.xml`, and Flutter does the same for `com.example.scoresapp`. Neither app needs a server.

## Behaviour notes

- `ScoresApplication.onCreate()` seeds the database with 8 teams and 12 matches when the matches table is empty.
- `MatchRepository.results()` and `upcoming()` re-query once a minute, so a match moves from upcoming to results while the app is open.
- Dark mode and the favourites-only filter are stored in DataStore and survive a restart.
- The main screen has Results, Upcoming and Assistant tabs. The first two share the same card, favourite toggle, delete confirmation and responsive one/two-column layout.
- Tapping a match starts `MatchDetailsActivity` with an explicit `Intent` that carries the match id in `MatchDetailsActivity.EXTRA_MATCH_ID`. The details screen observes that match through `MatchViewModel.match(id)`.
- The details screen supports favourite, edit score, reschedule, delete and the Flutter handoff.
- Adding a match is admin-only. The list screen hides the add button until an admin logs in, and the assistant's `add_match` tool checks the same flag. Editing an existing score is still available to a regular user.
- Adding a match and editing a score both validate their inputs, so an empty or identical team selection is rejected before it reaches Room.
- Incoming Flutter fixtures are checked in `FlutterBridge.readImportedMatch` before the dialog appears: both names are required, they must differ, and the kickoff must be positive.

## Building from the command line

The build needs JDK 17 or 21. If the JDK that Android Studio ships with is newer than that, AGP 8.7.3 rejects it, so point Gradle at a supported one.

Windows:

```
set JAVA_HOME=C:\path\to\jdk-21
gradlew.bat assembleDebug
```

macOS or Linux:

```
export JAVA_HOME=/path/to/jdk-21
./gradlew assembleDebug
```

The APK is written to `app/build/outputs/apk/debug/app-debug.apk`.

In Android Studio the same setting is under **Settings > Build, Execution, Deployment > Build Tools > Gradle > Gradle JDK**.

## Tests

Android unit tests:

```
gradlew.bat testDebugUnitTest
```

The HTML report is in `app/build/reports/tests/testDebugUnitTest/index.html`. The suite covers score and date formatting, the repository and team import, the tool registry, the agent loop (including a denied deletion), the offline planner and the HTTP client against MockWebServer.

Espresso tests need a running device or emulator:

```
gradlew.bat connectedDebugAndroidTest
```

If no device is attached, the sources can still be compiled with `gradlew.bat assembleDebugAndroidTest`.

Flutter tests:

```
cd flutter_scores
flutter analyze
flutter test
```

## Checking the database

Run the app, then open **View > Tool Windows > App Inspection > Database Inspector** and select `scores.db`. There should be 8 teams and 12 matches on a fresh install. Toggling a favourite, adding a match, or deleting a row updates the list immediately. A fixture sent from Flutter appears in Upcoming after you confirm the dialog.
