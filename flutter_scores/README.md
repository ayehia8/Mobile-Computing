# Flutter Scores

A small Flutter companion for the Android Scores app. It is a separate project with its own
fixture list, details screen and add-fixture form. The two apps exchange a single match
through Android intents on the same device, so there is no server, account or shared
database.

## What it does

- Lists upcoming fixtures and finished results, with a favourite star
- Opens a fixture to show its score, kickoff time, favourite state and source
- Adds a fixture with the platform date and time pickers
- Edits a score, deletes a fixture from the Flutter list
- Receives a match from Scores, and sends a fixture back to Scores

## How the handoff works

Scores starts this app with `com.example.flutter_scores.MainActivity` and puts the match in
the launch intent extras. The Flutter host reads those extras and exposes them to Dart over
the `com.example.scoresapp/bridge` method channel. `getInitialMatch` returns the launch
match, and `incomingMatch` is pushed if Scores opens another one while this app is running.

Going the other way, the Dart side calls `sendMatchToScores`. The host builds an explicit
intent for `com.example.scoresapp.ui.MainActivity` with the action
`com.example.scoresapp.action.IMPORT_MATCH` and the same extras. Scores shows a confirmation
dialog and adds the fixture when the user accepts.

The extra names are `bridge_home_team`, `bridge_away_team`, `bridge_kickoff` (epoch
milliseconds), `bridge_home_score`, `bridge_away_score` and `bridge_favorite`. A score of
`-1` means the match has not been played.

The Android bridge lives in `android/app/src/main/kotlin/com/example/flutter_scores/MainActivity.kt`.
The Dart side is in `lib/services/scores_bridge.dart`, and the fixtures are in
`lib/data/fixture_repository.dart`.

## Run it

You need the Flutter SDK, plus an Android SDK that `flutter doctor` can see.

```
flutter pub get
flutter run
```

Build a debug APK with:

```
flutter build apk --debug
```

Install this APK and the Scores APK on the same device or emulator. If the bridge is used in
a widget test, pass `bridgeEnabled: false` to `ScoresApp` so no platform channel is needed.

## Tests

```
flutter analyze
flutter test
```

The unit tests cover the repository, the bridge payload round-trip and the score/date
helpers. The widget tests open the details screen, the add-fixture form and the favourite
toggle.

## Project layout

```
lib/
    main.dart                    app entry and bridge bootstrap
    models/fixture.dart          fixture model and bridge payload
    data/fixture_repository.dart in-memory fixture store and seed data
    services/scores_bridge.dart  method channel client
    screens/                     home, details and add-fixture screens
    utils/date_format.dart       kickoff formatting without intl
test/                            unit and widget tests
android/                         Flutter host activity and Gradle project
```
