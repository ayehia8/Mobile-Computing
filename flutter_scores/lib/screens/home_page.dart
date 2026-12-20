// ignore_for_file: deprecated_member_use
import 'package:flutter/material.dart';

import '../data/fixture_repository.dart';
import '../models/fixture.dart';
import '../services/scores_bridge.dart';
import '../utils/date_format.dart';
import 'add_fixture_page.dart';
import 'fixture_details_page.dart';

class HomePage extends StatelessWidget {
  const HomePage({
    super.key,
    required this.repository,
    required this.bridge,
    required this.bridgeEnabled,
    this.banner,
    this.onBannerDismissed,
  });

  final FixtureRepository repository;
  final ScoresBridge bridge;
  final bool bridgeEnabled;
  final String? banner;
  final VoidCallback? onBannerDismissed;

  Future<void> _openAdd(BuildContext context) async {
    final added = await Navigator.of(context).push<bool>(
      MaterialPageRoute<bool>(
        builder: (_) => AddFixturePage(repository: repository),
      ),
    );
    if (added == true && context.mounted) {
      ScaffoldMessenger.of(context).showSnackBar(
        const SnackBar(content: Text('Fixture added to the Flutter app.')),
      );
    }
  }

  void _openDetails(BuildContext context, int fixtureId) {
    Navigator.of(context).push(
      MaterialPageRoute<void>(
        builder: (_) => FixtureDetailsPage(
          repository: repository,
          bridge: bridge,
          bridgeEnabled: bridgeEnabled,
          fixtureId: fixtureId,
        ),
      ),
    );
  }

  void _showBridgeInfo(BuildContext context) {
    showDialog<void>(
      context: context,
      builder: (dialogContext) => AlertDialog(
        title: const Text('Connected to Scores'),
        content: const Text(
          'This is a separate Flutter project.\n\n'
          'Scores can open a match here, and this screen can send a fixture back. '
          'The handoff uses Android intents on the same device, so no server or '
          'network connection is required.',
        ),
        actions: <Widget>[
          TextButton(
            onPressed: () => Navigator.of(dialogContext).pop(),
            child: const Text('Got it'),
          ),
        ],
      ),
    );
  }

  @override
  Widget build(BuildContext context) {
    return Scaffold(
      appBar: AppBar(
        title: const Text('Flutter Scores'),
        actions: <Widget>[
          IconButton(
            onPressed: () => _showBridgeInfo(context),
            icon: const Icon(Icons.swap_horiz),
            tooltip: 'How the bridge works',
          ),
        ],
      ),
      body: ListenableBuilder(
        listenable: repository,
        builder: (context, _) {
          final upcoming = repository.upcoming;
          final results = repository.results;

          return CustomScrollView(
            slivers: <Widget>[
              if (banner != null)
                SliverToBoxAdapter(
                  child: _BridgeBanner(
                    message: banner!,
                    onDismiss: onBannerDismissed,
                  ),
                ),
              const SliverToBoxAdapter(
                child: _IntroCard(),
              ),
              SliverToBoxAdapter(
                child: _SectionHeader(
                  title: 'Upcoming fixtures',
                  count: upcoming.length,
                ),
              ),
              if (upcoming.isEmpty)
                const SliverToBoxAdapter(
                  child: _EmptySection('Nothing scheduled yet.'),
                )
              else
                SliverList.builder(
                  itemCount: upcoming.length,
                  itemBuilder: (context, index) => FixtureCard(
                    fixture: upcoming[index],
                    onTap: () => _openDetails(context, upcoming[index].id),
                    onToggleFavorite: () =>
                        repository.toggleFavorite(upcoming[index].id),
                  ),
                ),
              SliverToBoxAdapter(
                child: _SectionHeader(
                  title: 'Results',
                  count: results.length,
                ),
              ),
              if (results.isEmpty)
                const SliverToBoxAdapter(
                  child: _EmptySection('No results yet.'),
                )
              else
                SliverList.builder(
                  itemCount: results.length,
                  itemBuilder: (context, index) => FixtureCard(
                    fixture: results[index],
                    onTap: () => _openDetails(context, results[index].id),
                    onToggleFavorite: () =>
                        repository.toggleFavorite(results[index].id),
                  ),
                ),
              const SliverToBoxAdapter(child: SizedBox(height: 88)),
            ],
          );
        },
      ),
      floatingActionButton: FloatingActionButton.extended(
        onPressed: () => _openAdd(context),
        icon: const Icon(Icons.add),
        label: const Text('Add fixture'),
      ),
    );
  }
}

class FixtureCard extends StatelessWidget {
  const FixtureCard({
    super.key,
    required this.fixture,
    required this.onTap,
    required this.onToggleFavorite,
  });

  final Fixture fixture;
  final VoidCallback onTap;
  final VoidCallback onToggleFavorite;

  @override
  Widget build(BuildContext context) {
    final colors = Theme.of(context).colorScheme;
    final source = fixture.fromScores ? ' · from Scores' : '';

    return Card(
      margin: const EdgeInsets.symmetric(horizontal: 16, vertical: 6),
      clipBehavior: Clip.antiAlias,
      child: InkWell(
        onTap: onTap,
        child: Padding(
          padding: const EdgeInsets.fromLTRB(12, 12, 4, 12),
          child: Row(
            children: <Widget>[
              CircleAvatar(
                radius: 24,
                backgroundColor: colors.primaryContainer,
                foregroundColor: colors.onPrimaryContainer,
                child: Text(
                  fixture.scoreLabel,
                  style: Theme.of(context).textTheme.labelLarge,
                ),
              ),
              const SizedBox(width: 12),
              Expanded(
                child: Column(
                  crossAxisAlignment: CrossAxisAlignment.start,
                  children: <Widget>[
                    Text(
                      fixture.title,
                      style: Theme.of(context).textTheme.titleMedium,
                    ),
                    const SizedBox(height: 2),
                    Text(
                      '${formatFixtureKickoff(fixture.kickoff)}$source',
                      style: Theme.of(context).textTheme.bodySmall,
                    ),
                  ],
                ),
              ),
              IconButton(
                onPressed: onToggleFavorite,
                tooltip: fixture.favorite
                    ? 'Remove from favourites'
                    : 'Add to favourites',
                icon: Icon(
                  fixture.favorite ? Icons.star : Icons.star_border,
                  color: fixture.favorite ? Colors.amber.shade700 : null,
                ),
              ),
              const Icon(Icons.chevron_right),
            ],
          ),
        ),
      ),
    );
  }
}

class _IntroCard extends StatelessWidget {
  const _IntroCard();

  @override
  Widget build(BuildContext context) {
    final colors = Theme.of(context).colorScheme;
    final text = Theme.of(context).textTheme;

    return Card(
      margin: const EdgeInsets.fromLTRB(16, 12, 16, 4),
      color: colors.secondaryContainer,
      child: Padding(
        padding: const EdgeInsets.all(16),
        child: Column(
          crossAxisAlignment: CrossAxisAlignment.start,
          children: <Widget>[
            Row(
              children: <Widget>[
                Icon(Icons.sports_soccer, color: colors.onSecondaryContainer),
                const SizedBox(width: 8),
                Text(
                  'The Flutter companion',
                  style: text.titleMedium?.copyWith(
                    color: colors.onSecondaryContainer,
                  ),
                ),
              ],
            ),
            const SizedBox(height: 8),
            Text(
              'Open a match in Scores and tap "Open in Flutter". Send a fixture '
              'back from the details screen and it appears in the Android app.',
              style: text.bodyMedium?.copyWith(
                color: colors.onSecondaryContainer,
              ),
            ),
          ],
        ),
      ),
    );
  }
}

class _BridgeBanner extends StatelessWidget {
  const _BridgeBanner({required this.message, this.onDismiss});

  final String message;
  final VoidCallback? onDismiss;

  @override
  Widget build(BuildContext context) {
    final colors = Theme.of(context).colorScheme;

    return Container(
      margin: const EdgeInsets.fromLTRB(16, 12, 16, 0),
      padding: const EdgeInsets.symmetric(horizontal: 12, vertical: 8),
      decoration: BoxDecoration(
        color: colors.primaryContainer,
        borderRadius: BorderRadius.circular(12),
      ),
      child: Row(
        children: <Widget>[
          Icon(Icons.call_received, color: colors.onPrimaryContainer),
          const SizedBox(width: 8),
          Expanded(
            child: Text(
              message,
              style: TextStyle(color: colors.onPrimaryContainer),
            ),
          ),
          IconButton(
            onPressed: onDismiss,
            icon: Icon(Icons.close, color: colors.onPrimaryContainer),
            tooltip: 'Dismiss',
          ),
        ],
      ),
    );
  }
}

class _SectionHeader extends StatelessWidget {
  const _SectionHeader({required this.title, required this.count});

  final String title;
  final int count;

  @override
  Widget build(BuildContext context) {
    return Padding(
      padding: const EdgeInsets.fromLTRB(20, 20, 20, 6),
      child: Row(
        children: <Widget>[
          Expanded(
            child: Text(
              title,
              style: Theme.of(context).textTheme.titleSmall?.copyWith(
                    letterSpacing: 0.4,
                    fontWeight: FontWeight.w700,
                  ),
            ),
          ),
          Text(
            '$count',
            style: Theme.of(context).textTheme.labelMedium,
          ),
        ],
      ),
    );
  }
}

class _EmptySection extends StatelessWidget {
  const _EmptySection(this.message);

  final String message;

  @override
  Widget build(BuildContext context) {
    return Padding(
      padding: const EdgeInsets.fromLTRB(20, 0, 20, 8),
      child: Text(
        message,
        style: Theme.of(context).textTheme.bodySmall,
      ),
    );
  }
}
