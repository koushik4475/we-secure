import 'package:material_ui/material_ui.dart';

import '../bridge/we_secure_api.g.dart';
import '../state/we_secure_controller.dart';
import '../theme/app_theme.dart';

class HistoryScreen extends StatelessWidget {
  const HistoryScreen({
    super.key,
    required this.controller,
    this.onQuickLeave,
  });

  final WeSecureController controller;
  final VoidCallback? onQuickLeave;

  @override
  Widget build(BuildContext context) {
    final theme = Theme.of(context);
    final colorScheme = theme.colorScheme;
    final history = controller.history;

    if (history.isEmpty) {
      return Center(
        child: Padding(
          padding: const EdgeInsets.all(24),
          child: Text(
            'No past scans recorded yet.',
            style: theme.textTheme.bodyMedium?.copyWith(
              color: colorScheme.onSurfaceVariant,
            ),
          ),
        ),
      );
    }

    return RefreshIndicator(
      onRefresh: controller.loadAll,
      child: ListView.separated(
        padding: const EdgeInsets.all(16),
        itemCount: history.length,
        separatorBuilder: (_, _) => const SizedBox(height: 10),
        itemBuilder: (context, index) {
          final scan = history[index];
          return _HistoryCard(scan: scan, controller: controller);
        },
      ),
    );
  }
}

class _HistoryCard extends StatelessWidget {
  const _HistoryCard({required this.scan, required this.controller});
  final WeSecureController controller;

  final ScanSummary scan;

  @override
  Widget build(BuildContext context) {
    final theme = Theme.of(context);
    final colorScheme = theme.colorScheme;
    final typeText = scan.type == ScanType.quick
        ? 'Quick Scan'
        : 'Extended Audit';
    final timestamp = _formatTimestamp(scan.finishedAtMs ?? scan.startedAtMs);

    return Card(
      child: Padding(
        padding: const EdgeInsets.all(16),
        child: Column(
          crossAxisAlignment: CrossAxisAlignment.start,
          children: [
            Wrap(
              spacing: 8,
              crossAxisAlignment: WrapCrossAlignment.center,
              children: [
                Text(
                  typeText,
                  style: theme.textTheme.titleMedium?.copyWith(
                    fontWeight: FontWeight.w600,
                  ),
                ),
                Chip(
                  label: Text(scan.status),
                  visualDensity: VisualDensity.compact,
                ),
              ],
            ),
            const SizedBox(height: 4),
            Text(
              timestamp,
              style: theme.textTheme.bodySmall?.copyWith(
                color: colorScheme.onSurfaceVariant,
              ),
            ),
            const SizedBox(height: 12),
            Wrap(
              spacing: 8,
              runSpacing: 6,
              children: [
                _SeverityCountChip(
                  severity: Severity.critical,
                  count: scan.criticalCount,
                ),
                _SeverityCountChip(
                  severity: Severity.high,
                  count: scan.highCount,
                ),
                _SeverityCountChip(
                  severity: Severity.medium,
                  count: scan.mediumCount,
                ),
                _SeverityCountChip(
                  severity: Severity.low,
                  count: scan.lowCount,
                ),
              ],
            ),
            if (scan.status == 'legacy')
              const Text(
                'Older audits used declared permissions. Run a new scan to verify grants.',
              ),
            if (scan.status == 'completed')
              TextButton.icon(
                icon: const Icon(Icons.history),
                label: const Text('View findings at scan time'),
                onPressed: () {
                  final history = controller.findingsAt(scan.id);
                  Navigator.of(context).push(
                    MaterialPageRoute<void>(
                      builder: (context) => Scaffold(
                        appBar: AppBar(title: Text(timestamp)),
                        body: FutureBuilder<List<FindingItem>>(
                          future: history,
                          builder: (context, snapshot) {
                            if (snapshot.hasError) {
                              return const Center(
                                child: Text('Could not load this audit.'),
                              );
                            }
                            final rows = snapshot.data;
                            if (rows == null) {
                              return const Center(
                                child: CircularProgressIndicator(),
                              );
                            }
                            if (rows.isEmpty) {
                              return const Center(
                                child: Text(
                                  'No findings recorded for this audit.',
                                ),
                              );
                            }
                            return ListView.builder(
                              itemCount: rows.length,
                              itemBuilder: (context, i) => ListTile(
                                title: Text(rows[i].title),
                                subtitle: Text(rows[i].evidence),
                              ),
                            );
                          },
                        ),
                      ),
                    ),
                  );
                },
              ),
            if (scan.skippedChecks.isNotEmpty) ...[
              const SizedBox(height: 12),
              Text(
                'Not checked (${scan.skippedChecks.length}):',
                style: theme.textTheme.labelMedium?.copyWith(
                  fontWeight: FontWeight.w600,
                  color: colorScheme.onSurfaceVariant,
                ),
              ),
              const SizedBox(height: 4),
              for (final check in scan.skippedChecks)
                Text(
                  '• $check',
                  style: theme.textTheme.bodySmall?.copyWith(
                    color: colorScheme.onSurfaceVariant,
                  ),
                ),
            ],
          ],
        ),
      ),
    );
  }
}

class _SeverityCountChip extends StatelessWidget {
  const _SeverityCountChip({required this.severity, required this.count});

  final Severity severity;
  final int count;

  @override
  Widget build(BuildContext context) {
    final colorScheme = Theme.of(context).colorScheme;
    final fg = severityColor(severity, colorScheme);
    final bg = severityBackgroundColor(severity, colorScheme);
    final label = severityLabel(severity);

    return Semantics(
      label: '$label: $count',
      child: Container(
        padding: const EdgeInsets.symmetric(horizontal: 8, vertical: 4),
        decoration: BoxDecoration(
          color: bg,
          borderRadius: BorderRadius.circular(8),
        ),
        child: Row(
          mainAxisSize: MainAxisSize.min,
          children: [
            Icon(severityIcon(severity), size: 14, color: fg),
            const SizedBox(width: 4),
            Text(
              '$label: $count',
              style: TextStyle(
                color: fg,
                fontSize: 12,
                fontWeight: FontWeight.w600,
              ),
            ),
          ],
        ),
      ),
    );
  }
}

String _formatTimestamp(int ms) {
  final dt = DateTime.fromMillisecondsSinceEpoch(ms).toLocal();
  final y = dt.year.toString().padLeft(4, '0');
  final m = dt.month.toString().padLeft(2, '0');
  final d = dt.day.toString().padLeft(2, '0');
  final hh = dt.hour.toString().padLeft(2, '0');
  final mm = dt.minute.toString().padLeft(2, '0');
  return '$y-$m-$d $hh:$mm';
}
