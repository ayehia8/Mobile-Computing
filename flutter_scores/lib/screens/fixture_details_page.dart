// ignore_for_file: deprecated_member_use
import 'package:flutter/material.dart';

import '../data/fixture_repository.dart';
import '../models/fixture.dart';
import '../services/scores_bridge.dart';
import '../utils/date_format.dart';

class FixtureDetailsPage extends StatefulWidget {
  const FixtureDetailsPage({
    super.key,
    required this.repository,
    required this.bridge,
    required this.bridgeEnabled,
    required this.fixtureId,
  });

  final FixtureRepository repository;
  final ScoresBridge bridge;
  final bool bridgeEnabled;
  final int fixtureId;

  @override
  State<FixtureDetailsPage> createState() => _FixtureDetailsPageState();
}

class _FixtureDetailsPageState extends State<FixtureDetailsPage> {
  bool _sending = false;

  Future<void> _sendToScores(Fixture fixture) async {
    setState(() => _sending = true);
    try {
      final sent = await widget.bridge.sendMatch(fixture);
      if (!mounted) return;
      ScaffoldMessenger.of(context).showSnackBar(
        SnackBar(
          content: Text(
            sent
                ? 'Match sent to Scores. An admin confirms it there before it is added.'
                : 'Scores is not installed on this device.',
          ),
        ),
      );
    } on ScoresBridgeException catch (error) {
      if (!mounted) return;
      ScaffoldMessenger.of(context).showSnackBar(
        SnackBar(content: Text(error.message)),
      );
    } finally {
      if (mounted) setState(() => _sending = false);
    }
  }

  Future<void> _editScore(Fixture fixture) async {
    final homeController = TextEditingController(
      text: (fixture.homeScore ?? 0).toString(),
    );
    final awayController = TextEditingController(
      text: (fixture.awayScore ?? 0).toString(),
    );

    final saved = await showDialog<bool>(
      context: context,
      builder: (dialogContext) {
        return AlertDialog(
          title: const Text('Match score'),
          content: Row(
            children: <Widget>[
              Expanded(
                child: TextField(
                  controller: homeController,
                  keyboardType: TextInputType.number,
                  decoration: const InputDecoration(labelText: 'Home'),
                ),
              ),
              const Padding(
                padding: EdgeInsets.symmetric(horizontal: 8),
                child: Text(' - '),
              ),
              Expanded(
                child: TextField(
                  controller: awayController,
                  keyboardType: TextInputType.number,
                  decoration: const InputDecoration(labelText: 'Away'),
                ),
              ),
            ],
          ),
          actions: <Widget>[
            TextButton(
              onPressed: () => Navigator.of(dialogContext).pop(false),
              child: const Text('Cancel'),
            ),
            FilledButton(
              onPressed: () {
                final home = int.tryParse(homeController.text.trim());
                final away = int.tryParse(awayController.text.trim());
                if (home == null ||
                    away == null ||
                    home < 0 ||
                    home > 99 ||
                    away < 0 ||
                    away > 99) {
                  return;
                }
                widget.repository.updateScore(fixture.id, home, away);
                Navigator.of(dialogContext).pop(true);
              },
              child: const Text('Save'),
            ),
          ],
        );
      },
    );

    homeController.dispose();
    awayController.dispose();

    if (saved == true && mounted) {
      ScaffoldMessenger.of(context).showSnackBar(
        const SnackBar(content: Text('Result updated.')),
      );
    }
  }

  Future<void> _delete(Fixture fixture) async {
    final confirmed = await showDialog<bool>(
      context: context,
      builder: (dialogContext) => AlertDialog(
        title: const Text('Delete fixture?'),
        content: Text('Remove ${fixture.title} from the Flutter app?'),
        actions: <Widget>[
          TextButton(
            onPressed: () => Navigator.of(dialogContext).pop(false),
            child: const Text('Cancel'),
          ),
          TextButton(
            onPressed: () => Navigator.of(dialogContext).pop(true),
            child: const Text('Delete'),
          ),
        ],
      ),
    );

    if (confirmed == true) {
      widget.repository.remove(fixture.id);
      if (mounted) Navigator.of(context).pop();
    }
  }

  @override
  Widget build(BuildContext context) {
    return Scaffold(
      appBar: AppBar(title: const Text('Fixture details')),
      body: ListenableBuilder(
        listenable: widget.repository,
        builder: (context, _) {
          final fixture = widget.repository.byId(widget.fixtureId);
          if (fixture == null) {
            return const Center(child: Text('This fixture was deleted.'));
          }

          return ListView(
            padding: const EdgeInsets.all(20),
            children: <Widget>[
              _ScoreHeader(fixture: fixture),
              const SizedBox(height: 20),
              if (fixture.fromScores)
                Padding(
                  padding: const EdgeInsets.only(bottom: 12),
                  child: Chip(
                    avatar: const Icon(Icons.call_received, size: 18),
                    label: const Text('Received from Scores'),
                  ),
                ),
              FilledButton.icon(
                onPressed: () => widget.repository.toggleFavorite(fixture.id),
                icon: Icon(
                  fixture.favorite ? Icons.star : Icons.star_border,
                ),
                label: Text(
                  fixture.favorite
                      ? 'Remove from favourites'
                      : 'Add to favourites',
                ),
              ),
              const SizedBox(height: 10),
              OutlinedButton.icon(
                onPressed: () => _editScore(fixture),
                icon: const Icon(Icons.edit),
                label: Text(
                  fixture.played ? 'Edit score' : 'Set final score',
                ),
              ),
              const SizedBox(height: 10),
              FilledButton.icon(
                onPressed: widget.bridgeEnabled && !_sending
                    ? () => _sendToScores(fixture)
                    : null,
                icon: _sending
                    ? const SizedBox(
                        width: 18,
                        height: 18,
                        child: CircularProgressIndicator(strokeWidth: 2),
                      )
                    : const Icon(Icons.send),
                label: const Text('Send to Scores'),
              ),
              const SizedBox(height: 20),
              Text(
                widget.bridgeEnabled
                    ? 'Scores must be installed on this device. The fixture is sent '
                        'through an Android intent, so both apps stay independent.'
                    : 'The Android bridge is disabled in this build.',
                style: Theme.of(context).textTheme.bodySmall,
                textAlign: TextAlign.center,
              ),
              const SizedBox(height: 24),
              TextButton.icon(
                onPressed: () => _delete(fixture),
                icon: const Icon(Icons.delete_outline),
                label: const Text('Delete from Flutter'),
                style: TextButton.styleFrom(
                  foregroundColor: Theme.of(context).colorScheme.error,
                ),
              ),
            ],
          );
        },
      ),
    );
  }
}

class _ScoreHeader extends StatelessWidget {
  const _ScoreHeader({required this.fixture});

  final Fixture fixture;

  @override
  Widget build(BuildContext context) {
    final colors = Theme.of(context).colorScheme;
    final text = Theme.of(context).textTheme;

    return Card(
      color: colors.primaryContainer,
      child: Padding(
        padding: const EdgeInsets.all(20),
        child: Column(
          children: <Widget>[
            Text(
              fixture.title,
              style: text.titleLarge?.copyWith(
                color: colors.onPrimaryContainer,
              ),
              textAlign: TextAlign.center,
            ),
            const SizedBox(height: 12),
            Text(
              fixture.scoreLabel,
              style: text.displayMedium?.copyWith(
                color: colors.onPrimaryContainer,
                fontWeight: FontWeight.bold,
              ),
            ),
            const SizedBox(height: 8),
            Text(
              formatFixtureKickoff(fixture.kickoff),
              style: text.bodyMedium?.copyWith(
                color: colors.onPrimaryContainer,
              ),
            ),
            const SizedBox(height: 8),
            Text(
              fixture.played ? 'Finished' : 'Upcoming',
              style: text.labelLarge?.copyWith(
                color: colors.onPrimaryContainer,
              ),
            ),
          ],
        ),
      ),
    );
  }
}
