import 'package:material_ui/material_ui.dart';

import '../bridge/we_secure_api.g.dart';
import '../state/we_secure_controller.dart';

class PrivacyScreen extends StatefulWidget {
  const PrivacyScreen({
    super.key,
    required this.controller,
    this.onOpenLiveWatch,
  });
  final WeSecureController controller;
  final VoidCallback? onOpenLiveWatch;

  @override
  State<PrivacyScreen> createState() => _PrivacyScreenState();
}

class _PrivacyScreenState extends State<PrivacyScreen> {
  String _filter = 'All';
  static const _groups = <String, List<String>>{
    'Camera': ['CAMERA'],
    'Microphone': ['RECORD_AUDIO'],
    'Location': [
      'ACCESS_FINE_LOCATION',
      'ACCESS_COARSE_LOCATION',
      'ACCESS_BACKGROUND_LOCATION',
    ],
    'Media and files': [
      'READ_MEDIA_IMAGES',
      'READ_MEDIA_VIDEO',
      'READ_MEDIA_AUDIO',
      'READ_MEDIA_VISUAL_USER_SELECTED',
      'MANAGE_EXTERNAL_STORAGE',
      'READ_EXTERNAL_STORAGE',
    ],
    'Special access': [
      'ACCESSIBILITY',
      'NOTIFICATION_ACCESS',
      'DEVICE_ADMIN',
      'SYSTEM_ALERT_WINDOW',
    ],
    'SMS': [
      'READ_SMS',
      'RECEIVE_SMS',
      'SEND_SMS',
      'RECEIVE_MMS',
      'RECEIVE_WAP_PUSH',
    ],
  };

  @override
  Widget build(BuildContext context) {
    final scan = widget.controller.latestCompletedScan;
    final apps = widget.controller.apps;
    final changedPackages = widget.controller.findings
        .where((f) => f.ruleId == 'AL-3' || f.ruleId.contains('AL3'))
        .map((f) => f.packageName)
        .whereType<String>()
        .toSet();
    final rows = <(String, AuditedApp, String, String)>[];
    if (scan != null) {
      for (final group in _groups.entries) {
        for (final app in apps) {
          for (final capability in group.value) {
            final value = app.evidence?[capability];
            if (value == null) continue;
            if (_filter == 'Changed') {
              if (!changedPackages.contains(app.packageName)) continue;
            } else if (_filter != 'All' &&
                value.toLowerCase() != _filter.toLowerCase()) {
              continue;
            }
            rows.add((group.key, app, capability, value));
          }
        }
      }
    }
    return SafeArea(
      child: RefreshIndicator(
        onRefresh: widget.controller.loadAll,
        child: ListView.builder(
        padding: const EdgeInsets.all(16),
        itemCount: rows.length + 2,
        itemBuilder: (context, index) {
          if (index > 0 && index <= rows.length) {
            final row = rows[index - 1];
            return Card(
              child: ListTile(
                title: Text('${row.$1}: ${row.$4}'),
                subtitle: Text(
                  '${row.$2.label} • ${row.$2.packageName}\n${row.$3} • checked ${DateTime.fromMillisecondsSinceEpoch(row.$2.updatedAtMs).toLocal()}',
                ),
              ),
            );
          }
          if (index == rows.length + 1) {
            return Column(
              crossAxisAlignment: CrossAxisAlignment.stretch,
              children: [
                const SizedBox(height: 12),
                OutlinedButton.icon(
                  onPressed: widget.controller.openPrivacySettings,
                  icon: const Icon(Icons.privacy_tip_outlined),
                  label: const Text('Review Android privacy settings'),
                ),
                if (scan?.skippedChecks.isNotEmpty == true) ...[
                  const SizedBox(height: 12),
                  Text('Not checked: ${scan!.skippedChecks.join('; ')}'),
                ],
              ],
            );
          }
          return Column(
            crossAxisAlignment: CrossAxisAlignment.start,
            children: [
              if (widget.onOpenLiveWatch != null) ...[
                Card(
                  child: Padding(
                    padding: const EdgeInsets.all(14),
                    child: Column(
                      crossAxisAlignment: CrossAxisAlignment.start,
                      children: [
                        Text(
                          'Live Watch',
                          style: Theme.of(context).textTheme.titleMedium
                              ?.copyWith(fontWeight: FontWeight.w600),
                        ),
                        const SizedBox(height: 4),
                        const Text(
                          'Inspect recent app activity, USB/audio hardware, camera state, and data sent.',
                        ),
                        const SizedBox(height: 10),
                        FilledButton.tonal(
                          onPressed: widget.onOpenLiveWatch,
                          child: const Text('Open Live Watch'),
                        ),
                      ],
                    ),
                  ),
                ),
                const SizedBox(height: 16),
              ],
              const Text(
                'Permission review',
                style: TextStyle(fontSize: 20, fontWeight: FontWeight.bold),
              ),
              const SizedBox(height: 8),
              Text(
                scan == null
                    ? 'No completed audit. Permission states are not assessed.'
                    : 'Last audit ${DateTime.fromMillisecondsSinceEpoch(scan.finishedAtMs ?? scan.startedAtMs).toLocal()}. Only apps visible in this device profile are included.',
              ),
              const SizedBox(height: 8),
              const Text(
                'A granted permission does not prove that an app used a sensor, read a file or sent data. Unknown means We-Secure could not verify the state.',
              ),
              const SizedBox(height: 12),
              Wrap(
                spacing: 8,
                children:
                    [
                          'All',
                          'Granted',
                          'Denied',
                          'Requested',
                          'Unknown',
                          'Enabled',
                          'Disabled',
                          'Changed',
                        ]
                        .map(
                          (filter) => Semantics(
                            toggled: _filter == filter,
                            child: FilterChip(
                              label: Text(filter),
                              selected: _filter == filter,
                              onSelected: (_) =>
                                  setState(() => _filter = filter),
                            ),
                          ),
                        )
                        .toList(),
              ),
              const SizedBox(height: 8),
              if (scan == null)
                const Text('Run a Quick Scan to start a permission review.')
              else if (rows.isEmpty)
                Text(
                  apps.isEmpty
                      ? 'No app permission evidence is available from this audit.'
                      : 'No permission evidence matches this filter. Unreported states remain unknown.',
                ),
            ],
          );
        },
      ),
      ),
    );
  }
}
