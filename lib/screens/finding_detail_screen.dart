import 'package:material_ui/material_ui.dart';

import '../bridge/we_secure_api.g.dart';
import '../state/we_secure_controller.dart';
import '../theme/app_theme.dart';

class FindingDetailScreen extends StatefulWidget {
  const FindingDetailScreen({
    super.key,
    required this.controller,
    required this.finding,
    this.onQuickLeave,
  });

  final WeSecureController controller;
  final FindingItem finding;
  final VoidCallback? onQuickLeave;

  @override
  State<FindingDetailScreen> createState() => _FindingDetailScreenState();
}

class _FindingDetailScreenState extends State<FindingDetailScreen> {
  static const _durations = <(String, int)>[
    ('24 hours', 24),
    ('7 days', 168),
    ('Until next update', -1),
  ];

  int _selectedHours = 168;
  bool _isRechecking = false;
  bool _fixSettingsUnavailable = false;
  RecheckResult? _recheckResult;

  String _recheckStateLabel(String state) {
    switch (state) {
      case 'resolved':
        return 'Verified resolved';
      case 'still_enabled':
        return 'Still enabled';
      case 'unable_to_verify':
        return 'Unable to verify';
      case 'app_removed':
        return 'App removed';
      default:
        return 'Unable to verify';
    }
  }

  Future<void> _handleRecheck(FindingItem current) async {
    if (_isRechecking) return;
    setState(() => _isRechecking = true);
    final result = await widget.controller.recheckFinding(current.id);
    if (!mounted) return;
    setState(() {
      _isRechecking = false;
      _recheckResult = result;
    });
  }

  @override
  Widget build(BuildContext context) {
    final theme = Theme.of(context);
    final colorScheme = theme.colorScheme;

    return AnimatedBuilder(
      animation: widget.controller,
      builder: (context, _) {
        final current = widget.controller.findings.firstWhere(
          (f) => f.id == widget.finding.id,
          orElse: () => widget.controller.findings.firstWhere(
            (f) =>
                f.packageName == widget.finding.packageName &&
                f.ruleId == widget.finding.ruleId,
            orElse: () => widget.finding,
          ),
        );
        final stale =
            widget.controller.latestCompletedScan != null &&
            current.scanId != widget.controller.latestCompletedScan!.id;
        if (stale) {
          return Scaffold(
            appBar: AppBar(
              title: const Text('Previous finding'),
              actions: [
                if (widget.onQuickLeave != null)
                  Semantics(
                    button: true,
                    label: 'Quick Leave',
                    child: IconButton(
                      onPressed: widget.onQuickLeave,
                      tooltip: 'Quick Leave',
                      icon: const Icon(Icons.exit_to_app_rounded),
                    ),
                  ),
              ],
            ),
            body: SafeArea(
              child: Padding(
                padding: const EdgeInsets.all(16),
                child: Column(
                  crossAxisAlignment: CrossAxisAlignment.start,
                  children: [
                    const Text('Previous finding — review latest results'),
                    const SizedBox(height: 12),
                    const Text(
                      'This observation is not in the latest completed audit. Its current state is unknown here.',
                    ),
                    TextButton(
                      onPressed: () => Navigator.of(context).pop(),
                      child: const Text('Close'),
                    ),
                  ],
                ),
              ),
            ),
          );
        }
        final isAcknowledged = current.status == FindingStatus.trusted;
        final manualSteps = current.manualFixSteps;
        final showManualFallback =
            (!current.hasFixAction || _fixSettingsUnavailable) &&
            manualSteps != null &&
            manualSteps.isNotEmpty;

        return Scaffold(
          appBar: AppBar(
            title: const Text('Finding Details'),
            actions: [
              if (widget.onQuickLeave != null)
                Semantics(
                  button: true,
                  label: 'Quick Leave',
                  child: IconButton(
                    onPressed: widget.onQuickLeave,
                    tooltip: 'Quick Leave',
                    icon: const Icon(Icons.exit_to_app_rounded),
                  ),
                ),
            ],
          ),
          body: SafeArea(
            child: ListView(
              padding: const EdgeInsets.all(16),
              children: [
                Wrap(
                  spacing: 8,
                  runSpacing: 8,
                  children: [
                    SeverityBadge(severity: current.severity),
                    ConfidenceBadge(confidence: current.confidence),
                  ],
                ),
                const SizedBox(height: 14),
                Text(
                  current.title,
                  style: theme.textTheme.headlineSmall?.copyWith(
                    fontWeight: FontWeight.bold,
                  ),
                ),
                const SizedBox(height: 6),
                Text(
                  'Target: ${current.target}',
                  style: theme.textTheme.bodyMedium?.copyWith(
                    color: colorScheme.onSurfaceVariant,
                  ),
                ),
                if (current.packageName != null &&
                    current.packageName!.isNotEmpty) ...[
                  const SizedBox(height: 2),
                  Text(
                    'Package: ${current.packageName}',
                    style: theme.textTheme.bodySmall?.copyWith(
                      color: colorScheme.onSurfaceVariant,
                    ),
                  ),
                ],
                const SizedBox(height: 16),
                Text(
                  'Observed in audit: ${DateTime.fromMillisecondsSinceEpoch(widget.controller.latestCompletedScan?.finishedAtMs ?? widget.controller.latestCompletedScan?.startedAtMs ?? 0).toLocal()}',
                  style: theme.textTheme.bodySmall,
                ),
                const Text(
                  'A permission or enabled service does not prove use or surveillance. Only the state reported at audit time is known.',
                ),
                const SizedBox(height: 12),
                Card(
                  child: Padding(
                    padding: const EdgeInsets.all(16),
                    child: Column(
                      crossAxisAlignment: CrossAxisAlignment.start,
                      children: [
                        Text(
                          'Evidence',
                          style: theme.textTheme.titleMedium?.copyWith(
                            fontWeight: FontWeight.w600,
                          ),
                        ),
                        const SizedBox(height: 8),
                        Text(
                          current.evidence,
                          style: theme.textTheme.bodyMedium,
                        ),
                      ],
                    ),
                  ),
                ),
                const SizedBox(height: 16),
                Card(
                  color: colorScheme.tertiaryContainer.withValues(alpha: 0.45),
                  child: Padding(
                    padding: const EdgeInsets.all(16),
                    child: Row(
                      crossAxisAlignment: CrossAxisAlignment.start,
                      children: [
                        Icon(
                          Icons.support_agent_rounded,
                          color: colorScheme.onTertiaryContainer,
                        ),
                        const SizedBox(width: 12),
                        Expanded(
                          child: Column(
                            crossAxisAlignment: CrossAxisAlignment.start,
                            children: [
                              Text(
                                'Safety notice',
                                style: theme.textTheme.titleSmall?.copyWith(
                                  fontWeight: FontWeight.w700,
                                  color: colorScheme.onTertiaryContainer,
                                ),
                              ),
                              const SizedBox(height: 6),
                              Text(
                                'If a partner or family member may be watching your device, removing or disabling spyware can alert them. Consider getting help from a trusted person or local support service before acting.',
                                style: theme.textTheme.bodyMedium?.copyWith(
                                  color: colorScheme.onTertiaryContainer,
                                ),
                              ),
                            ],
                          ),
                        ),
                      ],
                    ),
                  ),
                ),
                const SizedBox(height: 20),
                if (current.hasFixAction)
                  Semantics(
                    button: true,
                    label: 'Review in Settings',
                    child: FilledButton.icon(
                      onPressed: () async {
                        final opened = await widget.controller.openFix(
                          current.id,
                        );
                        if (!opened && context.mounted) {
                          setState(() => _fixSettingsUnavailable = true);
                          ScaffoldMessenger.of(context).showSnackBar(
                            const SnackBar(
                              content: Text(
                                'Could not open the system settings page.',
                              ),
                            ),
                          );
                        }
                      },
                      icon: const Icon(Icons.settings_outlined),
                      label: const Text('Review in Settings'),
                    ),
                  )
                else
                  Card(
                    child: Padding(
                      padding: const EdgeInsets.all(14),
                      child: Row(
                        children: [
                          Icon(
                            Icons.info_outline_rounded,
                            color: colorScheme.onSurfaceVariant,
                          ),
                          const SizedBox(width: 10),
                          const Expanded(
                            child: Text(
                              'No automatic settings page is available for this finding.',
                            ),
                          ),
                        ],
                      ),
                    ),
                  ),
                if (showManualFallback) ...[
                  const SizedBox(height: 12),
                  Card(
                    child: Padding(
                      padding: const EdgeInsets.all(14),
                      child: Column(
                        crossAxisAlignment: CrossAxisAlignment.start,
                        children: [
                          Text(
                            'Manual steps',
                            style: theme.textTheme.titleSmall?.copyWith(
                              fontWeight: FontWeight.w600,
                            ),
                          ),
                          const SizedBox(height: 6),
                          Text(manualSteps, style: theme.textTheme.bodyMedium),
                        ],
                      ),
                    ),
                  ),
                ],
                if (current.canTrust && current.packageName != null) ...[
                  const SizedBox(height: 16),
                  if (!isAcknowledged) ...[
                    Text(
                      'Acknowledgement duration',
                      style: theme.textTheme.labelLarge?.copyWith(
                        fontWeight: FontWeight.w600,
                      ),
                    ),
                    const SizedBox(height: 8),
                    Wrap(
                      spacing: 8,
                      runSpacing: 8,
                      children: [
                        for (final option in _durations)
                          Semantics(
                            button: true,
                            toggled: _selectedHours == option.$2,
                            label: 'Acknowledge for ${option.$1}',
                            child: ChoiceChip(
                              label: Text(option.$1),
                              selected: _selectedHours == option.$2,
                              onSelected: (_) {
                                setState(() => _selectedHours = option.$2);
                              },
                            ),
                          ),
                      ],
                    ),
                    const SizedBox(height: 10),
                    Semantics(
                      button: true,
                      label: 'Acknowledge finding',
                      child: OutlinedButton.icon(
                        onPressed: () => widget.controller
                            .acknowledgeFindingForHours(
                              current.id,
                              _selectedHours,
                            ),
                        icon: const Icon(Icons.check_circle_outline),
                        label: const Text('Acknowledge finding'),
                      ),
                    ),
                  ] else ...[
                    const Text(
                      'This finding is currently acknowledged. A new or changed finding still needs review.',
                    ),
                    const SizedBox(height: 8),
                    Semantics(
                      button: true,
                      label: 'Undo acknowledgement',
                      child: OutlinedButton.icon(
                        onPressed: () =>
                            widget.controller.unacknowledgeFinding(current.id),
                        icon: const Icon(Icons.undo_rounded),
                        label: const Text('Undo acknowledgement'),
                      ),
                    ),
                  ],
                  const SizedBox(height: 8),
                  Text(
                    'Acknowledging this finding does not mark the app safe or remove other alerts.',
                    style: theme.textTheme.bodySmall?.copyWith(
                      color: colorScheme.onSurfaceVariant,
                    ),
                  ),
                ],
                const SizedBox(height: 16),
                Semantics(
                  button: true,
                  label: 'Recheck this finding',
                  child: OutlinedButton.icon(
                    onPressed: _isRechecking
                        ? null
                        : () => _handleRecheck(current),
                    icon: _isRechecking
                        ? const SizedBox(
                            width: 16,
                            height: 16,
                            child: CircularProgressIndicator(strokeWidth: 2),
                          )
                        : const Icon(Icons.refresh),
                    label: const Text('Recheck'),
                  ),
                ),
                if (_recheckResult != null) ...[
                  const SizedBox(height: 10),
                  Card(
                    color: colorScheme.secondaryContainer.withValues(
                      alpha: 0.45,
                    ),
                    child: Padding(
                      padding: const EdgeInsets.all(14),
                      child: Column(
                        crossAxisAlignment: CrossAxisAlignment.start,
                        children: [
                          Text(
                            _recheckStateLabel(_recheckResult!.state),
                            style: theme.textTheme.titleSmall?.copyWith(
                              fontWeight: FontWeight.w700,
                              color: colorScheme.onSecondaryContainer,
                            ),
                          ),
                          if (_recheckResult!.message.isNotEmpty) ...[
                            const SizedBox(height: 4),
                            Text(
                              _recheckResult!.message,
                              style: theme.textTheme.bodySmall?.copyWith(
                                color: colorScheme.onSecondaryContainer,
                              ),
                            ),
                          ],
                        ],
                      ),
                    ),
                  ),
                ],
                const SizedBox(height: 8),
                const Text(
                  'After returning from Android Settings, recheck to verify the current state. Opening Settings alone does not resolve a finding.',
                ),
              ],
            ),
          ),
        );
      },
    );
  }
}
