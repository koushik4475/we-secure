import 'package:material_ui/material_ui.dart';

import '../bridge/we_secure_api.g.dart';
import '../state/we_secure_controller.dart';
import '../theme/app_theme.dart';
import 'finding_detail_screen.dart';

class ResultsScreen extends StatefulWidget {
  const ResultsScreen({
    super.key,
    required this.controller,
    this.onQuickLeave,
  });

  final WeSecureController controller;
  final VoidCallback? onQuickLeave;

  @override
  State<ResultsScreen> createState() => _ResultsScreenState();
}

class _ResultsScreenState extends State<ResultsScreen> {
  bool _groupByApp = false;

  @override
  Widget build(BuildContext context) {
    final theme = Theme.of(context);
    final colorScheme = theme.colorScheme;
    final latestScan = widget.controller.latestScan;
    final latestCompletedScan = widget.controller.latestCompletedScan;

    // Ensure findings are ordered Critical -> High -> Medium -> Low.
    final sortedFindings = List<FindingItem>.from(widget.controller.findings)
      ..sort((a, b) => a.severity.index.compareTo(b.severity.index));

    final openFindingsCount = sortedFindings
        .where((f) => f.status == FindingStatus.open)
        .length;

    final skippedChecks =
        latestCompletedScan?.skippedChecks ?? const <String>[];

    return SafeArea(
      child: RefreshIndicator(
        onRefresh: widget.controller.loadAll,
        child: ListView(
          padding: const EdgeInsets.all(16),
          children: [
            if (latestCompletedScan != null) ...[
              Text(
                'Audit: ${DateTime.fromMillisecondsSinceEpoch(latestCompletedScan.finishedAtMs ?? latestCompletedScan.startedAtMs).toLocal()} • ${latestCompletedScan.type == ScanType.quick ? 'Quick' : 'Extended'}',
                style: theme.textTheme.bodySmall,
              ),
              const SizedBox(height: 8),
              if (skippedChecks.isNotEmpty)
                const Text(
                  'Partial coverage: some checks could not run. No finding is not a clean bill of health.',
                ),
              const SizedBox(height: 8),
            ],
            if (latestScan != null && latestScan.status != 'completed') ...[
              Card(
                color: colorScheme.errorContainer.withValues(alpha: 0.45),
                child: Padding(
                  padding: const EdgeInsets.all(14),
                  child: Column(
                    crossAxisAlignment: CrossAxisAlignment.start,
                    children: [
                      Row(
                        crossAxisAlignment: CrossAxisAlignment.start,
                        children: [
                          Icon(
                            Icons.info_outline_rounded,
                            color: colorScheme.onErrorContainer,
                          ),
                          const SizedBox(width: 10),
                          Expanded(
                            child: Text(
                              latestCompletedScan != null
                                  ? 'Last scan was ${latestScan.status} — showing results from previous completed scan'
                                  : 'Last scan was ${latestScan.status} — no completed scan yet',
                              style: theme.textTheme.bodyMedium?.copyWith(
                                color: colorScheme.onErrorContainer,
                              ),
                            ),
                          ),
                        ],
                      ),
                      const SizedBox(height: 4),
                      Align(
                        alignment: Alignment.centerRight,
                        child: TextButton(
                          style: TextButton.styleFrom(
                            foregroundColor: colorScheme.onErrorContainer,
                          ),
                          onPressed: widget.controller.isScanning
                              ? null
                              : () => widget.controller.startScan(
                                  latestScan.type,
                                ),
                          child: const Text('Retry'),
                        ),
                      ),
                    ],
                  ),
                ),
              ),
              const SizedBox(height: 12),
            ],
            if (latestCompletedScan == null)
              Card(
                child: Padding(
                  padding: const EdgeInsets.all(20),
                  child: Column(
                    crossAxisAlignment: CrossAxisAlignment.start,
                    children: [
                      Text(
                        'No scan results yet',
                        style: theme.textTheme.titleMedium?.copyWith(
                          fontWeight: FontWeight.w600,
                        ),
                      ),
                      const SizedBox(height: 8),
                      Text(
                        'Run a Quick Scan or Extended Audit from Home to inspect apps, permissions, and device settings.',
                        style: theme.textTheme.bodyMedium?.copyWith(
                          color: colorScheme.onSurfaceVariant,
                        ),
                      ),
                    ],
                  ),
                ),
              )
            else if (sortedFindings.isEmpty)
              Card(
                child: Padding(
                  padding: const EdgeInsets.all(20),
                  child: Column(
                    crossAxisAlignment: CrossAxisAlignment.start,
                    children: [
                      Text(
                        'No findings reported in latest scan',
                        style: theme.textTheme.titleMedium?.copyWith(
                          fontWeight: FontWeight.w600,
                        ),
                      ),
                      const SizedBox(height: 8),
                      Text(
                        skippedChecks.isEmpty
                            ? 'No checked indicators matched in the latest scan. Remember: We-Secure cannot catch all spyware or block exploits.'
                            : 'No checked indicators matched, but ${skippedChecks.length} check(s) could not run. Review the "Not checked" section below.',
                        style: theme.textTheme.bodyMedium?.copyWith(
                          color: colorScheme.onSurfaceVariant,
                        ),
                      ),
                    ],
                  ),
                ),
              )
            else ...[
              if (openFindingsCount == 0) ...[
                Card(
                  color: colorScheme.secondaryContainer.withValues(alpha: 0.45),
                  child: Padding(
                    padding: const EdgeInsets.all(14),
                    child: Column(
                      crossAxisAlignment: CrossAxisAlignment.start,
                      children: [
                        Text(
                          'No open findings',
                          style: theme.textTheme.titleSmall?.copyWith(
                            fontWeight: FontWeight.w600,
                            color: colorScheme.onSecondaryContainer,
                          ),
                        ),
                        const SizedBox(height: 4),
                        Text(
                          'All ${sortedFindings.length} recorded finding(s) below are currently acknowledged or resolved.',
                          style: theme.textTheme.bodySmall?.copyWith(
                            color: colorScheme.onSecondaryContainer,
                          ),
                        ),
                      ],
                    ),
                  ),
                ),
                const SizedBox(height: 12),
              ],
              SizedBox(
                width: double.infinity,
                child: Wrap(
                  spacing: 8,
                  runSpacing: 8,
                  alignment: WrapAlignment.spaceBetween,
                  crossAxisAlignment: WrapCrossAlignment.center,
                  children: [
                    Text(
                      'Findings (${sortedFindings.length})',
                      style: theme.textTheme.titleMedium?.copyWith(
                        fontWeight: FontWeight.w600,
                      ),
                    ),
                    Semantics(
                      button: true,
                      toggled: _groupByApp,
                      label: 'Group findings by app',
                      child: FilterChip(
                        label: const Text('Group by app'),
                        selected: _groupByApp,
                        onSelected: (value) {
                          setState(() => _groupByApp = value);
                        },
                      ),
                    ),
                  ],
                ),
              ),
              const SizedBox(height: 10),
              if (!_groupByApp)
                for (final finding in sortedFindings) ...[
                  _FindingCard(
                    finding: finding,
                    onTap: () => _openDetail(context, finding),
                  ),
                  const SizedBox(height: 10),
                ]
              else
                for (final group in _groupFindings(sortedFindings)) ...[
                  Padding(
                    padding: const EdgeInsets.only(top: 6, bottom: 6),
                    child: Text(
                      '${group.label} (${group.findings.length})',
                      style: theme.textTheme.titleSmall?.copyWith(
                        fontWeight: FontWeight.w600,
                        color: colorScheme.primary,
                      ),
                    ),
                  ),
                  for (final finding in group.findings) ...[
                    _FindingCard(
                      finding: finding,
                      onTap: () => _openDetail(context, finding),
                    ),
                    const SizedBox(height: 10),
                  ],
                ],
            ],
            const SizedBox(height: 18),
            _NotCheckedSection(skippedChecks: skippedChecks),
          ],
        ),
      ),
    );
  }

  void _openDetail(BuildContext context, FindingItem finding) {
    Navigator.of(context).push(
      MaterialPageRoute<void>(
        builder: (_) => FindingDetailScreen(
          controller: widget.controller,
          finding: finding,
          onQuickLeave: widget.onQuickLeave,
        ),
      ),
    );
  }

  List<_FindingGroup> _groupFindings(List<FindingItem> findings) {
    final grouped = <String, List<FindingItem>>{};
    final labels = <String, String>{};
    for (final f in findings) {
      final key = f.packageName ?? f.target;
      grouped.putIfAbsent(key, () => <FindingItem>[]).add(f);
      labels.putIfAbsent(key, () => f.target);
    }
    return grouped.entries
        .map((e) => _FindingGroup(label: labels[e.key]!, findings: e.value))
        .toList();
  }
}

class _FindingGroup {
  const _FindingGroup({required this.label, required this.findings});

  final String label;
  final List<FindingItem> findings;
}

class _FindingCard extends StatelessWidget {
  const _FindingCard({required this.finding, required this.onTap});

  final FindingItem finding;
  final VoidCallback onTap;

  @override
  Widget build(BuildContext context) {
    final theme = Theme.of(context);
    final colorScheme = theme.colorScheme;

    return Semantics(
      button: true,
      label:
          '${severityLabel(finding.severity)} ${confidenceLabel(finding.confidence)} finding: ${finding.title}, target ${finding.target}',
      child: Card(
        child: InkWell(
          onTap: onTap,
          borderRadius: BorderRadius.circular(16),
          child: Padding(
            padding: const EdgeInsets.all(16),
            child: Column(
              crossAxisAlignment: CrossAxisAlignment.start,
              children: [
                Wrap(
                  spacing: 8,
                  runSpacing: 6,
                  crossAxisAlignment: WrapCrossAlignment.center,
                  children: [
                    SeverityBadge(severity: finding.severity, compact: true),
                    ConfidenceBadge(
                      confidence: finding.confidence,
                      compact: true,
                    ),
                    if (finding.status != FindingStatus.open)
                      Chip(
                        label: Text(
                          finding.status == FindingStatus.trusted
                              ? 'Acknowledged'
                              : 'Resolved',
                          style: theme.textTheme.labelSmall,
                        ),
                        visualDensity: VisualDensity.compact,
                        padding: EdgeInsets.zero,
                      ),
                  ],
                ),
                const SizedBox(height: 10),
                Text(
                  finding.title,
                  style: theme.textTheme.titleMedium?.copyWith(
                    fontWeight: FontWeight.w600,
                  ),
                ),
                const SizedBox(height: 4),
                Text(
                  finding.target,
                  style: theme.textTheme.bodyMedium?.copyWith(
                    color: colorScheme.onSurfaceVariant,
                  ),
                ),
              ],
            ),
          ),
        ),
      ),
    );
  }
}

class _NotCheckedSection extends StatelessWidget {
  const _NotCheckedSection({required this.skippedChecks});

  final List<String> skippedChecks;

  @override
  Widget build(BuildContext context) {
    final theme = Theme.of(context);
    final colorScheme = theme.colorScheme;

    return Card(
      color: colorScheme.surfaceContainerHighest.withValues(alpha: 0.45),
      child: Padding(
        padding: const EdgeInsets.all(18),
        child: Column(
          crossAxisAlignment: CrossAxisAlignment.start,
          children: [
            Row(
              children: [
                Icon(
                  Icons.rule_folder_outlined,
                  color: colorScheme.onSurfaceVariant,
                ),
                const SizedBox(width: 8),
                Expanded(
                  child: Text(
                    'Not checked',
                    style: theme.textTheme.titleMedium?.copyWith(
                      fontWeight: FontWeight.w600,
                    ),
                  ),
                ),
              ],
            ),
            const SizedBox(height: 8),
            if (skippedChecks.isEmpty)
              Text(
                'No skipped checks recorded for the latest scan.',
                style: theme.textTheme.bodyMedium?.copyWith(
                  color: colorScheme.onSurfaceVariant,
                ),
              )
            else ...[
              Text(
                'These checks could not run and are NOT marked as passed:',
                style: theme.textTheme.bodySmall?.copyWith(
                  color: colorScheme.onSurfaceVariant,
                ),
              ),
              const SizedBox(height: 10),
              for (final entry in skippedChecks)
                Padding(
                  padding: const EdgeInsets.only(bottom: 8),
                  child: Row(
                    crossAxisAlignment: CrossAxisAlignment.start,
                    children: [
                      Icon(
                        Icons.remove_circle_outline_rounded,
                        size: 18,
                        color: colorScheme.onSurfaceVariant,
                      ),
                      const SizedBox(width: 8),
                      Expanded(
                        child: Text(entry, style: theme.textTheme.bodyMedium),
                      ),
                    ],
                  ),
                ),
            ],
          ],
        ),
      ),
    );
  }
}
