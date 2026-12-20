// ignore_for_file: deprecated_member_use
import 'package:flutter/material.dart';

import '../data/fixture_repository.dart';
import '../utils/date_format.dart';

class AddFixturePage extends StatefulWidget {
  const AddFixturePage({super.key, required this.repository});

  final FixtureRepository repository;

  @override
  State<AddFixturePage> createState() => _AddFixturePageState();
}

class _AddFixturePageState extends State<AddFixturePage> {
  final GlobalKey<FormState> _formKey = GlobalKey<FormState>();
  final TextEditingController _homeController = TextEditingController();
  final TextEditingController _awayController = TextEditingController();

  late DateTime _kickoff;
  bool _favorite = false;
  String? _error;

  @override
  void initState() {
    super.initState();
    final tomorrow = DateTime.now().add(const Duration(days: 1));
    _kickoff = DateTime(tomorrow.year, tomorrow.month, tomorrow.day, 20);
  }

  @override
  void dispose() {
    _homeController.dispose();
    _awayController.dispose();
    super.dispose();
  }

  Future<void> _pickDate() async {
    final picked = await showDatePicker(
      context: context,
      initialDate: _kickoff,
      firstDate: DateTime(2020),
      lastDate: DateTime(2100),
    );
    if (picked == null) return;
    setState(() {
      _kickoff = DateTime(
        picked.year,
        picked.month,
        picked.day,
        _kickoff.hour,
        _kickoff.minute,
      );
    });
  }

  Future<void> _pickTime() async {
    final picked = await showTimePicker(
      context: context,
      initialTime: TimeOfDay.fromDateTime(_kickoff),
    );
    if (picked == null) return;
    setState(() {
      _kickoff = DateTime(
        _kickoff.year,
        _kickoff.month,
        _kickoff.day,
        picked.hour,
        picked.minute,
      );
    });
  }

  void _save() {
    final home = _homeController.text.trim();
    final away = _awayController.text.trim();
    if (_error != null) setState(() => _error = null);
    if (!_formKey.currentState!.validate()) return;
    if (home.toLowerCase() == away.toLowerCase()) {
      setState(() => _error = 'Choose two different teams.');
      return;
    }

    widget.repository.add(
      homeTeam: home,
      awayTeam: away,
      kickoff: _kickoff,
      favorite: _favorite,
    );
    Navigator.of(context).pop(true);
  }

  @override
  Widget build(BuildContext context) {
    return Scaffold(
      appBar: AppBar(title: const Text('New fixture')),
      body: Form(
        key: _formKey,
        child: ListView(
          padding: const EdgeInsets.all(16),
          children: <Widget>[
            TextFormField(
              controller: _homeController,
              decoration: const InputDecoration(
                labelText: 'Home team',
                border: OutlineInputBorder(),
              ),
              textInputAction: TextInputAction.next,
              validator: (value) => (value == null || value.trim().isEmpty)
                  ? 'Enter the home team.'
                  : null,
            ),
            const SizedBox(height: 12),
            TextFormField(
              controller: _awayController,
              decoration: const InputDecoration(
                labelText: 'Away team',
                border: OutlineInputBorder(),
              ),
              textInputAction: TextInputAction.done,
              validator: (value) => (value == null || value.trim().isEmpty)
                  ? 'Enter the away team.'
                  : null,
            ),
            const SizedBox(height: 20),
            Text(
              'Kickoff',
              style: Theme.of(context).textTheme.labelLarge,
            ),
            const SizedBox(height: 8),
            Row(
              children: <Widget>[
                Expanded(
                  child: OutlinedButton.icon(
                    onPressed: _pickDate,
                    icon: const Icon(Icons.calendar_today),
                    label: Text(formatFixtureDate(_kickoff)),
                  ),
                ),
                const SizedBox(width: 8),
                Expanded(
                  child: OutlinedButton.icon(
                    onPressed: _pickTime,
                    icon: const Icon(Icons.schedule),
                    label: Text(
                      TimeOfDay.fromDateTime(_kickoff).format(context),
                    ),
                  ),
                ),
              ],
            ),
            const SizedBox(height: 8),
            SwitchListTile(
              contentPadding: EdgeInsets.zero,
              title: const Text('Add to favourites'),
              value: _favorite,
              onChanged: (value) => setState(() => _favorite = value),
            ),
            if (_error != null) ...<Widget>[
              const SizedBox(height: 8),
              Text(
                _error!,
                style: TextStyle(color: Theme.of(context).colorScheme.error),
              ),
            ],
            const SizedBox(height: 24),
            FilledButton.icon(
              onPressed: _save,
              icon: const Icon(Icons.check),
              label: const Text('Add fixture'),
            ),
            const SizedBox(height: 8),
            Text(
              'The fixture stays in the Flutter app until you open it and tap '
              '"Send to Scores".',
              style: Theme.of(context).textTheme.bodySmall,
              textAlign: TextAlign.center,
            ),
          ],
        ),
      ),
    );
  }
}
