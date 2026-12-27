import 'package:material_ui/material_ui.dart';

import '../bridge/we_secure_api.g.dart';
import '../state/we_secure_controller.dart';
import '../theme/app_theme.dart';

class FindingDetailScreen extends StatelessWidget {
  const FindingDetailScreen({
    super.key,
    required this.controller,
    required this.finding,
  });

  final WeSecureController controller;
  final FindingItem finding;

  @override
  Widget build(BuildContext context) {
    final theme = Theme.of(context);
    final colorScheme = theme.colorScheme;

    return AnimatedBuilder(
      animation: controller,
      builder: (context, _) {
        final current = controller.findings.firstWhere(
          (f) => f.id == finding.id,
          orElse: () => controller.findings.firstWhere(
            (f) =>
                f.packageName == finding.packageName &&
                f.ruleId == finding.ruleId,
            orElse: () => finding,
          ),
        );
        final stale =
            controller.latestCompletedScan != null &&
            current.scanId != controller.latestCompletedScan!.id;
        if (stale) {
          return Scaffold(
            appBar: AppBar(title: const Text('Previous finding')),
            body: Padding(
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
          );
        }
        final isAcknowledged = current.status == FindingStatus.trusted;

        return Scaffold(
          appBar: AppBar(title: const Text('Finding Details')),
          body: ListView(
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
                'Observed in audit: ${DateTime.fromMillisecondsSinceEpoch(controller.latestCompletedScan?.finishedAtMs ?? controller.latestCompletedScan?.startedAtMs ?? 0).toLocal()}',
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
                      Text(current.evidence, style: theme.textTheme.bodyMedium),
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
                      final opened = await controller.openFix(current.id);
                      if (!opened && context.mounted) {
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
              if (current.canTrust && current.packageName != null) ...[
                const SizedBox(height: 12),
                if (!isAcknowledged)
                  Semantics(
                    button: true,
                    label: 'Acknowledge finding',
                    child: OutlinedButton.icon(
                      onPressed: () =>
                          controller.acknowledgeFinding(current.id),
                      icon: const Icon(Icons.check_circle_outline),
                      label: const Text('Acknowledge finding'),
                    ),
                  )
                else
                  const Text(
                    'Acknowledged for seven days. A new or changed finding still needs review.',
                  ),
                const SizedBox(height: 8),
                Text(
                  'Acknowledging this finding does not mark the app safe or remove other alerts.',
                  style: theme.textTheme.bodySmall?.copyWith(
                    color: colorScheme.onSurfaceVariant,
                  ),
                ),
              ],
              const SizedBox(height: 12),
              OutlinedButton.icon(
                onPressed: () => controller.startScan(ScanType.quick),
                icon: const Icon(Icons.refresh),
                label: const Text('Recheck with Quick Scan'),
              ),
              const Text(
                'After returning from Android Settings, recheck to verify the current state. Opening Settings alone does not resolve a finding.',
              ),
            ],
          ),
        );
      },
    );
  }
}
