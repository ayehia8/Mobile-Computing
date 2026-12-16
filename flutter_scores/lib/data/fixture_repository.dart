import 'dart:math';

import 'package:flutter/foundation.dart';

import '../models/fixture.dart';

/// In-memory store for the Flutter app. The companion app deliberately owns its own
/// data; the Android handoff happens through explicit intents, not a shared database.
class FixtureRepository extends ChangeNotifier {
  FixtureRepository({List<Fixture>? seed})
      : _fixtures = List<Fixture>.of(seed ?? _defaultSeed()) {
    _nextId = _fixtures.fold<int>(1, (maxId, fixture) => max(maxId, fixture.id)) + 1;
  }

  final List<Fixture> _fixtures;
  late int _nextId;

  List<Fixture> get all => List<Fixture>.unmodifiable(_fixtures);

  List<Fixture> get upcoming {
    final list = _fixtures.where((fixture) => !fixture.played).toList()
      ..sort((a, b) => a.kickoff.compareTo(b.kickoff));
    return list;
  }

  List<Fixture> get results {
    final list = _fixtures.where((fixture) => fixture.played).toList()
      ..sort((a, b) => b.kickoff.compareTo(a.kickoff));
    return list;
  }

  Fixture? byId(int id) {
    for (final fixture in _fixtures) {
      if (fixture.id == id) return fixture;
    }
    return null;
  }

  Fixture add({
    required String homeTeam,
    required String awayTeam,
    required DateTime kickoff,
    int? homeScore,
    int? awayScore,
    bool favorite = false,
  }) {
    final fixture = Fixture(
      id: _nextId++,
      homeTeam: homeTeam.trim(),
      awayTeam: awayTeam.trim(),
      kickoff: kickoff,
      homeScore: homeScore,
      awayScore: awayScore,
      favorite: favorite,
    );
    _fixtures.add(fixture);
    notifyListeners();
    return fixture;
  }

  /// Adds a match received from the Scores Android app. If the same fixture is already
  /// present it is returned unchanged, so opening the handoff twice is harmless.
  Fixture importFromScores(Map<String, dynamic> map) {
    final fixture = Fixture.fromBridge(map, id: _nextId);
    final existing = _fixtures.where(
      (item) =>
          item.homeTeam.toLowerCase() == fixture.homeTeam.toLowerCase() &&
          item.awayTeam.toLowerCase() == fixture.awayTeam.toLowerCase() &&
          item.kickoff.millisecondsSinceEpoch ==
              fixture.kickoff.millisecondsSinceEpoch,
    );
    if (existing.isNotEmpty) return existing.first;

    _nextId++;
    _fixtures.insert(0, fixture);
    notifyListeners();
    return fixture;
  }

  void toggleFavorite(int id) {
    final index = _fixtures.indexWhere((fixture) => fixture.id == id);
    if (index < 0) return;
    final current = _fixtures[index];
    _fixtures[index] = current.copyWith(favorite: !current.favorite);
    notifyListeners();
  }

  void updateScore(int id, int homeScore, int awayScore) {
    final index = _fixtures.indexWhere((fixture) => fixture.id == id);
    if (index < 0) return;
    _fixtures[index] = _fixtures[index].copyWith(
      homeScore: homeScore,
      awayScore: awayScore,
    );
    notifyListeners();
  }

  void remove(int id) {
    final before = _fixtures.length;
    _fixtures.removeWhere((fixture) => fixture.id == id);
    if (_fixtures.length != before) notifyListeners();
  }

  static List<Fixture> _defaultSeed() {
    final now = DateTime.now();

    DateTime kickoff(int dayOffset, {int hour = 20, int minute = 0}) {
      return DateTime(now.year, now.month, now.day, hour, minute)
          .add(Duration(days: dayOffset));
    }

    return <Fixture>[
      Fixture(
        id: 1,
        homeTeam: 'Al Ahly',
        awayTeam: 'Zamalek',
        kickoff: kickoff(-6),
        homeScore: 2,
        awayScore: 1,
        favorite: true,
      ),
      Fixture(
        id: 2,
        homeTeam: 'Pyramids',
        awayTeam: 'Ismaily',
        kickoff: kickoff(-4),
        homeScore: 0,
        awayScore: 0,
      ),
      Fixture(
        id: 3,
        homeTeam: 'Al Masry',
        awayTeam: 'Future FC',
        kickoff: kickoff(-2),
        homeScore: 1,
        awayScore: 3,
      ),
      Fixture(
        id: 4,
        homeTeam: 'Pyramids',
        awayTeam: 'Zamalek',
        kickoff: kickoff(1),
      ),
      Fixture(
        id: 5,
        homeTeam: 'Future FC',
        awayTeam: 'Al Ahly',
        kickoff: kickoff(3, hour: 18, minute: 30),
        favorite: true,
      ),
      Fixture(
        id: 6,
        homeTeam: 'Ismaily',
        awayTeam: 'Ceramica Cleopatra',
        kickoff: kickoff(6),
      ),
    ];
  }
}
