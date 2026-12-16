import 'package:flutter_scores/data/fixture_repository.dart';
import 'package:flutter_scores/models/fixture.dart';
import 'package:flutter_test/flutter_test.dart';

void main() {
  group('FixtureRepository', () {
    late FixtureRepository repository;

    setUp(() {
      repository = FixtureRepository(
        seed: <Fixture>[
          Fixture(
            id: 1,
            homeTeam: 'Al Ahly',
            awayTeam: 'Zamalek',
            kickoff: DateTime(2026, 1, 10, 20),
            homeScore: 2,
            awayScore: 1,
          ),
          Fixture(
            id: 2,
            homeTeam: 'Pyramids',
            awayTeam: 'Ismaily',
            kickoff: DateTime(2026, 2, 1, 18),
          ),
          Fixture(
            id: 3,
            homeTeam: 'Future FC',
            awayTeam: 'Al Masry',
            kickoff: DateTime(2026, 1, 20, 20),
          ),
        ],
      );
    });

    test('splits upcoming and results and sorts both', () {
      expect(repository.upcoming.map((f) => f.id), <int>[3, 2]);
      expect(repository.results.map((f) => f.id), <int>[1]);
    });

    test('add assigns a new id and appears in upcoming', () {
      final created = repository.add(
        homeTeam: '  New Team ',
        awayTeam: 'Other Team',
        kickoff: DateTime(2026, 3, 1, 20),
      );

      expect(created.id, greaterThanOrEqualTo(4));
      expect(created.homeTeam, 'New Team');
      expect(repository.byId(created.id), isNotNull);
      expect(repository.upcoming, contains(created));
    });

    test('toggleFavorite only changes the selected fixture', () {
      repository.toggleFavorite(2);

      expect(repository.byId(2)!.favorite, isTrue);
      expect(repository.byId(1)!.favorite, isFalse);
    });

    test('updateScore moves the fixture into results', () {
      repository.updateScore(2, 3, 0);

      expect(repository.byId(2)!.scoreLabel, '3 - 0');
      expect(repository.results.map((f) => f.id), contains(2));
      expect(repository.upcoming.map((f) => f.id), isNot(contains(2)));
    });

    test('remove deletes only the requested fixture', () {
      repository.remove(3);

      expect(repository.byId(3), isNull);
      expect(repository.all.length, 2);
    });

    test('importFromScores deduplicates the same teams and kickoff', () {
      final payload = <String, dynamic>{
        'homeTeam': 'Pyramids',
        'awayTeam': 'Ismaily',
        'kickoff': DateTime(2026, 2, 1, 18).millisecondsSinceEpoch,
        'homeScore': -1,
        'awayScore': -1,
        'favorite': false,
      };

      final first = repository.importFromScores(payload);
      final second = repository.importFromScores(payload);

      expect(first.id, 2);
      expect(second.id, 2);
      expect(repository.all.where((f) => f.title == 'Pyramids vs Ismaily').length, 1);
    });

    test('a fixture from Scores keeps its score and source flag', () {
      final fixture = repository.importFromScores(<String, dynamic>{
        'homeTeam': 'Zamalek',
        'awayTeam': 'Al Ahly',
        'kickoff': DateTime(2026, 4, 1, 20).millisecondsSinceEpoch,
        'homeScore': 1,
        'awayScore': 1,
        'favorite': true,
      });

      expect(fixture.played, isTrue);
      expect(fixture.scoreLabel, '1 - 1');
      expect(fixture.fromScores, isTrue);
      expect(fixture.favorite, isTrue);
    });

    test('the bridge payload round-trips through fromBridge', () {
      final original = Fixture(
        id: 99,
        homeTeam: 'Home',
        awayTeam: 'Away',
        kickoff: DateTime(2026, 5, 5, 21, 15),
        homeScore: 4,
        awayScore: 2,
        favorite: true,
      );

      final restored = Fixture.fromBridge(original.toBridgeMap(), id: 1);

      expect(restored.homeTeam, 'Home');
      expect(restored.awayTeam, 'Away');
      expect(restored.kickoff, original.kickoff);
      expect(restored.homeScore, 4);
      expect(restored.awayScore, 2);
      expect(restored.favorite, isTrue);
    });
  });
}
