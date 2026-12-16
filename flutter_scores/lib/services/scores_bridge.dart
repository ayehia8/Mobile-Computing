import 'package:flutter/services.dart';

import '../models/fixture.dart';

/// Dart side of the same-device bridge.
///
/// Android -> Flutter uses the launch intent extras, exposed by the native host as
/// `getInitialMatch` (and `incomingMatch` while the app is already open).
/// Flutter -> Android uses `sendMatchToScores`, which starts the Scores import flow.
class ScoresBridge {
  ScoresBridge({MethodChannel? channel})
      : _channel = channel ?? const MethodChannel(channelName);

  static const String channelName = 'com.example.scoresapp/bridge';

  final MethodChannel _channel;

  Future<Map<String, dynamic>?> getInitialMatch() async {
    try {
      return await _channel.invokeMapMethod<String, dynamic>('getInitialMatch');
    } on MissingPluginException {
      return null;
    } on PlatformException {
      return null;
    }
  }

  Future<bool> sendMatch(Fixture fixture) async {
    try {
      final sent = await _channel.invokeMethod<bool>(
        'sendMatchToScores',
        fixture.toBridgeMap(),
      );
      return sent ?? false;
    } on MissingPluginException {
      throw const ScoresBridgeException(
        'The Scores app is not installed on this device.',
      );
    } on PlatformException catch (error) {
      throw ScoresBridgeException(
        error.message ?? 'The Scores app rejected the match.',
      );
    }
  }

  /// Registers the handler used when Android opens another match while Flutter is
  /// already running. Pass null to remove it.
  void listenForIncoming(void Function(Map<String, dynamic> match)? onMatch) {
    if (onMatch == null) {
      _channel.setMethodCallHandler(null);
      return;
    }

    _channel.setMethodCallHandler((call) async {
      if (call.method != 'incomingMatch') return;
      final arguments = call.arguments;
      if (arguments is Map) {
        onMatch(Map<String, dynamic>.from(arguments));
      }
    });
  }
}

class ScoresBridgeException implements Exception {
  const ScoresBridgeException(this.message);

  final String message;

  @override
  String toString() => message;
}
