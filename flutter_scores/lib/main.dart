// ignore_for_file: deprecated_member_use
import 'package:flutter/material.dart';

import 'data/fixture_repository.dart';
import 'screens/fixture_details_page.dart';
import 'screens/home_page.dart';
import 'services/scores_bridge.dart';

void main() {
  WidgetsFlutterBinding.ensureInitialized();
  runApp(const ScoresApp());
}

class ScoresApp extends StatefulWidget {
  const ScoresApp({
    super.key,
    this.bridgeEnabled = true,
    this.repository,
  });

  /// Disabled by widget tests, so no platform channel is needed.
  final bool bridgeEnabled;

  /// Allows tests to inject deterministic data.
  final FixtureRepository? repository;

  @override
  State<ScoresApp> createState() => _ScoresAppState();
}

class _ScoresAppState extends State<ScoresApp> {
  final GlobalKey<NavigatorState> _navigatorKey = GlobalKey<NavigatorState>();
  late final FixtureRepository _repository =
      widget.repository ?? FixtureRepository();
  late final ScoresBridge _bridge = ScoresBridge();

  String? _banner;

  @override
  void initState() {
    super.initState();
    if (widget.bridgeEnabled) {
      _connectBridge();
    }
  }

  Future<void> _connectBridge() async {
    _bridge.listenForIncoming(_acceptMatch);
    final initialMatch = await _bridge.getInitialMatch();
    if (initialMatch != null) {
      _acceptMatch(initialMatch);
    }
  }

  void _acceptMatch(Map<String, dynamic> match) {
    final fixture = _repository.importFromScores(match);
    if (!mounted) return;

    setState(() {
      _banner = 'Received ${fixture.title} from the Scores app.';
    });

    WidgetsBinding.instance.addPostFrameCallback((_) {
      _navigatorKey.currentState?.push(
        MaterialPageRoute<void>(
          builder: (_) => FixtureDetailsPage(
            repository: _repository,
            bridge: _bridge,
            bridgeEnabled: widget.bridgeEnabled,
            fixtureId: fixture.id,
          ),
        ),
      );
    });
  }

  @override
  void dispose() {
    if (widget.bridgeEnabled) {
      _bridge.listenForIncoming(null);
    }
    super.dispose();
  }

  @override
  Widget build(BuildContext context) {
    return MaterialApp(
      navigatorKey: _navigatorKey,
      title: 'Flutter Scores',
      debugShowCheckedModeBanner: false,
      theme: ThemeData(
        colorScheme: ColorScheme.fromSeed(seedColor: const Color(0xFF00796B)),
        useMaterial3: true,
      ),
      home: HomePage(
        repository: _repository,
        bridge: _bridge,
        bridgeEnabled: widget.bridgeEnabled,
        banner: _banner,
        onBannerDismissed: () => setState(() => _banner = null),
      ),
    );
  }
}
