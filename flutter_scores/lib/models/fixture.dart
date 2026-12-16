/// A football fixture shown by the Flutter companion app.
///
/// The same field names are used by the Android bridge:
/// `homeTeam`, `awayTeam`, `kickoff` (epoch millis), `homeScore`, `awayScore`,
/// `favorite`.
class Fixture {
  const Fixture({
    required this.id,
    required this.homeTeam,
    required this.awayTeam,
    required this.kickoff,
    this.homeScore,
    this.awayScore,
    this.favorite = false,
    this.fromScores = false,
  });

  final int id;
  final String homeTeam;
  final String awayTeam;
  final DateTime kickoff;
  final int? homeScore;
  final int? awayScore;
  final bool favorite;
  final bool fromScores;

  bool get played => homeScore != null && awayScore != null;

  String get scoreLabel => played ? '$homeScore - $awayScore' : 'vs';

  String get title => '$homeTeam vs $awayTeam';

  Fixture copyWith({
    String? homeTeam,
    String? awayTeam,
    DateTime? kickoff,
    int? homeScore,
    int? awayScore,
    bool? favorite,
    bool? fromScores,
    bool clearScore = false,
  }) {
    return Fixture(
      id: id,
      homeTeam: homeTeam ?? this.homeTeam,
      awayTeam: awayTeam ?? this.awayTeam,
      kickoff: kickoff ?? this.kickoff,
      homeScore: clearScore ? null : (homeScore ?? this.homeScore),
      awayScore: clearScore ? null : (awayScore ?? this.awayScore),
      favorite: favorite ?? this.favorite,
      fromScores: fromScores ?? this.fromScores,
    );
  }

  /// Payload understood by the Android `MainActivity` import handler.
  Map<String, dynamic> toBridgeMap() {
    return <String, dynamic>{
      'homeTeam': homeTeam,
      'awayTeam': awayTeam,
      'kickoff': kickoff.millisecondsSinceEpoch,
      'homeScore': homeScore ?? -1,
      'awayScore': awayScore ?? -1,
      'favorite': favorite,
    };
  }

  /// Reads the extras Android sends when it opens this app on a match.
  factory Fixture.fromBridge(
    Map<String, dynamic> map, {
    required int id,
  }) {
    final kickoffMillis =
        (map['kickoff'] as num?)?.toInt() ??
            DateTime.now().millisecondsSinceEpoch;
    final home = (map['homeScore'] as num?)?.toInt();
    final away = (map['awayScore'] as num?)?.toInt();
    final hasScore = home != null && away != null;

    return Fixture(
      id: id,
      homeTeam: (map['homeTeam'] as String?)?.trim() ?? 'Home team',
      awayTeam: (map['awayTeam'] as String?)?.trim() ?? 'Away team',
      kickoff: DateTime.fromMillisecondsSinceEpoch(kickoffMillis),
      homeScore: hasScore ? home : null,
      awayScore: hasScore ? away : null,
      favorite: map['favorite'] == true,
      fromScores: true,
    );
  }
}
