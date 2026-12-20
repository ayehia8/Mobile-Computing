// ignore_for_file: deprecated_member_use
import 'package:flutter/material.dart';
import 'package:flutter_scores/data/fixture_repository.dart';
import 'package:flutter_scores/main.dart';
import 'package:flutter_scores/models/fixture.dart';
import 'package:flutter_test/flutter_test.dart';

void main() {
  FixtureRepository sampleRepository() {
    return FixtureRepository(
      seed: <Fixture>[
        Fixture(
          id: 1,
          homeTeam: 'Al Ahly',
          awayTeam: 'Zamalek',
          kickoff: DateTime.now().subtract(const Duration(days: 2)),
          homeScore: 2,
          awayScore: 1,
        ),
        Fixture(
          id: 2,
          homeTeam: 'Pyramids',
          awayTeam: 'Ismaily',
          kickoff: DateTime.now().add(const Duration(days: 2)),
        ),
      ],
    );
  }

  testWidgets('shows both sections and the seeded fixtures', (tester) async {
    await tester.pumpWidget(
      ScoresApp(bridgeEnabled: false, repository: sampleRepository()),
    );
    await tester.pumpAndSettle();

    expect(find.text('Flutter Scores'), findsOneWidget);
    expect(find.text('Upcoming fixtures'), findsOneWidget);
    expect(find.text('Results'), findsOneWidget);
    expect(find.text('Pyramids vs Ismaily'), findsOneWidget);
    expect(find.text('Al Ahly vs Zamalek'), findsOneWidget);
  });

  testWidgets('opens fixture details with the Scores action', (tester) async {
    await tester.pumpWidget(
      ScoresApp(bridgeEnabled: false, repository: sampleRepository()),
    );
    await tester.pumpAndSettle();

    await tester.tap(find.text('Pyramids vs Ismaily'));
    await tester.pumpAndSettle();

    expect(find.text('Fixture details'), findsOneWidget);
    expect(find.text('Send to Scores'), findsOneWidget);
    expect(find.text('Upcoming'), findsOneWidget);
  });

  testWidgets('the add fixture button opens the form', (tester) async {
    await tester.pumpWidget(
      ScoresApp(bridgeEnabled: false, repository: sampleRepository()),
    );
    await tester.pumpAndSettle();

    await tester.tap(find.text('Add fixture'));
    await tester.pumpAndSettle();

    expect(find.text('New fixture'), findsOneWidget);
    expect(find.text('Home team'), findsOneWidget);
    expect(find.text('Away team'), findsOneWidget);
  });

  testWidgets('favourites can be toggled from the list', (tester) async {
    final repository = sampleRepository();
    await tester.pumpWidget(
      ScoresApp(bridgeEnabled: false, repository: repository),
    );
    await tester.pumpAndSettle();

    await tester.tap(find.byIcon(Icons.star_border).first);
    await tester.pump();

    expect(repository.all.any((fixture) => fixture.favorite), isTrue);
  });
}
