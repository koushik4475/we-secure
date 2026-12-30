import 'package:material_ui/material_ui.dart';

import '../bridge/we_secure_api.g.dart';
import '../state/we_secure_controller.dart';
import '../theme/app_theme.dart';

class HomeScreen extends StatelessWidget {
  const HomeScreen({
    super.key,
    required this.controller,
    required this.onOpenResults,
    this.onOpenLiveWatch,
  });

  final WeSecureController controller;
  final VoidCallback onOpenResults;
  final VoidCallback? onOpenLiveWatch;

  @override
  Widget build(BuildContext context) {
    final theme = Theme.of(context);
    final colorScheme = theme.colorScheme;
    final latestScan = controller.latestScan;
    final latestCompletedScan = controller.latestCompletedScan;
    final watchStatus = controller.watchStatus;
    final updateInfo = controller.updateInfo;
    final updateProgress = controller.updateInstallProgress;
    final isInstallingUpdate = controller.isInstallingUpdate;

    final openFindings = controller.findings
        .where((f) => f.status == FindingStatus.open)
        .toList();

    final counts = <Severity, int>{
      Severity.critical: openFindings
          .where((f) => f.severity == Severity.critical)
          .length,
      Severity.high: openFindings
          .where((f) => f.severity == Severity.high)
          .length,
      Severity.medium: openFindings
          .where((f) => f.severity == Severity.medium)
          .length,
      Severity.low: openFindings
          .where((f) => f.severity == Severity.low)
          .length,
    };

    return SafeArea(
      child: RefreshIndicator(
        onRefresh: controller.loadAll,
        child: ListView(
          padding: const EdgeInsets.all(16),
          children: [
            if (updateInfo != null && updateInfo.updateAvailable) ...[
              _UpdateBannerCard(
                updateInfo: updateInfo,
                updateProgress: updateProgress,
                isInstallingUpdate: isInstallingUpdate,
                onStartUpdate: controller.startOneTapUpdate,
                onCancelUpdate: controller.cancelOneTapUpdate,
                onAllowInstalls: controller.openInstallUnknownAppsSettings,
                onOpenReleasePage: controller.openUpdateReleasePage,
              ),
              const SizedBox(height: 16),
            ],
            Card(
              child: Padding(
                padding: const EdgeInsets.all(18),
                child: Column(
                  crossAxisAlignment: CrossAxisAlignment.start,
                  children: [
                    Row(
                      children: [
                        Icon(
                          Icons.schedule_rounded,
                          size: 20,
                          color: colorScheme.primary,
                        ),
                        const SizedBox(width: 8),
                        Expanded(
                          child: Text(
                            'Latest Scan',
                            style: theme.textTheme.titleMedium?.copyWith(
                              fontWeight: FontWeight.w600,
                            ),
                          ),
                        ),
                      ],
                    ),
                    const SizedBox(height: 8),
                    Text(
                      latestCompletedScan == null
                          ? 'No completed scan yet'
                          : '${latestCompletedScan.type == ScanType.quick ? 'Quick Scan' : 'Extended Audit'} • ${_formatTimestamp(latestCompletedScan.finishedAtMs ?? latestCompletedScan.startedAtMs)}',
                      style: theme.textTheme.bodyMedium?.copyWith(
                        color: colorScheme.onSurfaceVariant,
                      ),
                    ),
                    if (latestScan != null &&
                        latestScan.status != 'completed') ...[
                      const SizedBox(height: 10),
                      Container(
                        padding: const EdgeInsets.symmetric(
                          horizontal: 10,
                          vertical: 8,
                        ),
                        decoration: BoxDecoration(
                          color: colorScheme.errorContainer.withValues(
                            alpha: 0.45,
                          ),
                          borderRadius: BorderRadius.circular(8),
                        ),
                        child: Column(
                          crossAxisAlignment: CrossAxisAlignment.start,
                          children: [
                            Row(
                              crossAxisAlignment: CrossAxisAlignment.start,
                              children: [
                                Icon(
                                  Icons.info_outline_rounded,
                                  size: 18,
                                  color: colorScheme.onErrorContainer,
                                ),
                                const SizedBox(width: 8),
                                Expanded(
                                  child: Text(
                                    latestCompletedScan != null
                                        ? 'Last scan was ${latestScan.status} — showing results from previous completed scan'
                                        : 'Last scan was ${latestScan.status} — no completed scan yet',
                                    style: theme.textTheme.bodySmall?.copyWith(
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
                                onPressed: controller.isScanning
                                    ? null
                                    : () =>
                                        controller.startScan(latestScan.type),
                                child: const Text('Retry'),
                              ),
                            ),
                          ],
                        ),
                      ),
                    ],
                    if (latestCompletedScan != null &&
                        latestCompletedScan.skippedChecks.isNotEmpty) ...[
                      const SizedBox(height: 10),
                      Semantics(
                        button: true,
                        label:
                            '${latestCompletedScan.skippedChecks.length} checks were not checked',
                        child: InkWell(
                          onTap: onOpenResults,
                          borderRadius: BorderRadius.circular(8),
                          child: ConstrainedBox(
                            constraints: const BoxConstraints(minHeight: 48),
                            child: Container(
                              padding: const EdgeInsets.symmetric(
                                horizontal: 10,
                                vertical: 8,
                              ),
                              decoration: BoxDecoration(
                                color: colorScheme.secondaryContainer
                                    .withValues(alpha: 0.5),
                                borderRadius: BorderRadius.circular(8),
                              ),
                              child: Row(
                                children: [
                                  Icon(
                                    Icons.help_outline_rounded,
                                    size: 18,
                                    color: colorScheme.onSecondaryContainer,
                                  ),
                                  const SizedBox(width: 8),
                                  Expanded(
                                    child: Text(
                                      '${latestCompletedScan.skippedChecks.length} check(s) could not run (Not checked). Tap Results to review.',
                                      style: theme.textTheme.bodySmall
                                          ?.copyWith(
                                            color: colorScheme
                                                .onSecondaryContainer,
                                          ),
                                    ),
                                  ),
                                ],
                              ),
                            ),
                          ),
                        ),
                      ),
                    ],
                    const SizedBox(height: 16),
                    LayoutBuilder(
                      builder: (context, constraints) {
                        final textScale = MediaQuery.textScalerOf(
                          context,
                        ).scale(1.0);
                        final stackButtons =
                            constraints.maxWidth < 300 || textScale >= 1.5;

                        final quickButton = Semantics(
                          button: true,
                          label: 'Start Quick Scan',
                          child: FilledButton.icon(
                            onPressed: controller.isScanning
                                ? null
                                : () => controller.startScan(ScanType.quick),
                            icon: const Icon(Icons.bolt_rounded),
                            label: const Text('Quick Scan'),
                          ),
                        );

                        final extendedButton = Semantics(
                          button: true,
                          label: 'Start Extended Audit',
                          child: OutlinedButton.icon(
                            onPressed: controller.isScanning
                                ? null
                                : () => controller.startScan(ScanType.complete),
                            icon: const Icon(Icons.manage_search_rounded),
                            label: const Text('Extended Audit'),
                          ),
                        );

                        if (stackButtons) {
                          return Column(
                            crossAxisAlignment: CrossAxisAlignment.stretch,
                            children: [
                              quickButton,
                              const SizedBox(height: 10),
                              extendedButton,
                            ],
                          );
                        }

                        return Row(
                          children: [
                            Expanded(child: quickButton),
                            const SizedBox(width: 12),
                            Expanded(child: extendedButton),
                          ],
                        );
                      },
                    ),
                  ],
                ),
              ),
            ),
            const SizedBox(height: 16),
            Card(
              child: Padding(
                padding: const EdgeInsets.all(18),
                child: Column(
                  crossAxisAlignment: CrossAxisAlignment.start,
                  children: [
                    SizedBox(
                      width: double.infinity,
                      child: Wrap(
                        spacing: 8,
                        runSpacing: 4,
                        alignment: WrapAlignment.spaceBetween,
                        crossAxisAlignment: WrapCrossAlignment.center,
                        children: [
                          Text(
                            'Open Findings Summary',
                            style: theme.textTheme.titleMedium?.copyWith(
                              fontWeight: FontWeight.w600,
                            ),
                          ),
                          TextButton(
                            onPressed: onOpenResults,
                            child: const Text('View Results'),
                          ),
                        ],
                      ),
                    ),
                    const SizedBox(height: 12),
                    LayoutBuilder(
                      builder: (context, constraints) {
                        final textScale = MediaQuery.textScalerOf(
                          context,
                        ).scale(1.0);
                        final singleColumn =
                            constraints.maxWidth < 220 ||
                            (constraints.maxWidth < 290 && textScale >= 1.5);

                        Widget buildTile(Severity severity) {
                          final count = counts[severity] ?? 0;
                          return _SeveritySummaryTile(
                            severity: severity,
                            count: count,
                            onTap: onOpenResults,
                          );
                        }

                        if (singleColumn) {
                          return Column(
                            crossAxisAlignment: CrossAxisAlignment.stretch,
                            children: [
                              for (var i = 0; i < Severity.values.length; i++) ...[
                                buildTile(Severity.values[i]),
                                if (i < Severity.values.length - 1)
                                  const SizedBox(height: 10),
                              ],
                            ],
                          );
                        }

                        return Column(
                          children: [
                            IntrinsicHeight(
                              child: Row(
                                crossAxisAlignment: CrossAxisAlignment.stretch,
                                children: [
                                  Expanded(child: buildTile(Severity.critical)),
                                  const SizedBox(width: 10),
                                  Expanded(child: buildTile(Severity.high)),
                                ],
                              ),
                            ),
                            const SizedBox(height: 10),
                            IntrinsicHeight(
                              child: Row(
                                crossAxisAlignment: CrossAxisAlignment.stretch,
                                children: [
                                  Expanded(child: buildTile(Severity.medium)),
                                  const SizedBox(width: 10),
                                  Expanded(child: buildTile(Severity.low)),
                                ],
                              ),
                            ),
                          ],
                        );
                      },
                    ),
                  ],
                ),
              ),
            ),
            const SizedBox(height: 16),
            _LiveWatchShortcutCard(
              controller: controller,
              onOpenLiveWatch: onOpenLiveWatch,
            ),
            const SizedBox(height: 16),
            Card(
              child: Padding(
                padding: const EdgeInsets.all(18),
                child: Row(
                  crossAxisAlignment: CrossAxisAlignment.start,
                  children: [
                    Container(
                      padding: const EdgeInsets.all(10),
                      decoration: BoxDecoration(
                        color: watchStatus?.scheduled == true
                            ? WeSecureSemanticColors.of(context)
                                .healthyContainer
                            : colorScheme.primaryContainer,
                        borderRadius: BorderRadius.circular(12),
                      ),
                      child: Icon(
                        watchStatus?.scheduled == true
                            ? Icons.visibility_rounded
                            : Icons.visibility_off_outlined,
                        color: watchStatus?.scheduled == true
                            ? WeSecureSemanticColors.of(context).healthy
                            : colorScheme.onPrimaryContainer,
                      ),
                    ),
                    const SizedBox(width: 14),
                    Expanded(
                      child: Column(
                        crossAxisAlignment: CrossAxisAlignment.start,
                        children: [
                          Text(
                            'Guardian',
                            style: theme.textTheme.titleMedium?.copyWith(
                              fontWeight: FontWeight.w600,
                            ),
                          ),
                          const SizedBox(height: 4),
                          Text(
                            watchStatus?.running == true
                                ? 'Checking now'
                                : watchStatus?.scheduled == true
                                ? '${watchStatus?.statusText}. Android may delay checks.'
                                : watchStatus?.enabled == true
                                ? 'Requested, but scheduling is unverified.'
                                : 'Off. Opt in from Settings after a manual audit.',
                            style: theme.textTheme.bodyMedium?.copyWith(
                              color: colorScheme.onSurfaceVariant,
                            ),
                          ),
                        ],
                      ),
                    ),
                  ],
                ),
              ),
            ),
          ],
        ),
      ),
    );
  }
}

class _LiveWatchShortcutCard extends StatelessWidget {
  const _LiveWatchShortcutCard({
    required this.controller,
    required this.onOpenLiveWatch,
  });

  final WeSecureController controller;
  final VoidCallback? onOpenLiveWatch;

  @override
  Widget build(BuildContext context) {
    final theme = Theme.of(context);
    final colorScheme = theme.colorScheme;
    final coverage = controller.watchCoverage;
    final isPaused = !controller.isWatchVisible ||
        coverage?.status == WatchStatusCode.paused ||
        coverage?.visibleWatchRunning == false;
    final statusBadge = isPaused ? 'Paused' : 'Active';

    final coverageSummary = coverage == null
        ? 'View recent app activity, USB/audio hardware, and traffic totals.'
        : 'Usage Access: ${coverage.usageAccessGranted ? 'Granted' : 'Off'} • Last refresh: ${controller.lastRefreshAge}';

    return Card(
      child: InkWell(
        onTap: onOpenLiveWatch,
        borderRadius: BorderRadius.circular(16),
        child: Padding(
          padding: const EdgeInsets.all(18),
          child: Column(
            crossAxisAlignment: CrossAxisAlignment.start,
            children: [
              SizedBox(
                width: double.infinity,
                child: Wrap(
                  spacing: 8,
                  runSpacing: 6,
                  alignment: WrapAlignment.spaceBetween,
                  crossAxisAlignment: WrapCrossAlignment.center,
                  children: [
                    Row(
                      mainAxisSize: MainAxisSize.min,
                      children: [
                        Icon(
                          Icons.monitor_heart_outlined,
                          size: 20,
                          color: colorScheme.primary,
                        ),
                        const SizedBox(width: 8),
                        Flexible(
                          child: Text(
                            'Live Watch',
                            style: theme.textTheme.titleMedium?.copyWith(
                              fontWeight: FontWeight.w600,
                            ),
                          ),
                        ),
                      ],
                    ),
                    Container(
                      padding: const EdgeInsets.symmetric(
                        horizontal: 8,
                        vertical: 3,
                      ),
                      decoration: BoxDecoration(
                        color: isPaused
                            ? colorScheme.secondaryContainer
                            : WeSecureSemanticColors.of(context)
                                .healthyContainer,
                        borderRadius: BorderRadius.circular(8),
                      ),
                      child: Text(
                        statusBadge,
                        style: theme.textTheme.labelSmall?.copyWith(
                          color: isPaused
                              ? colorScheme.onSecondaryContainer
                              : WeSecureSemanticColors.of(context).healthy,
                          fontWeight: FontWeight.w600,
                        ),
                      ),
                    ),
                  ],
                ),
              ),
              const SizedBox(height: 6),
              Text(
                coverageSummary,
                style: theme.textTheme.bodyMedium?.copyWith(
                  color: colorScheme.onSurfaceVariant,
                ),
              ),
              const SizedBox(height: 10),
              Align(
                alignment: Alignment.centerRight,
                child: FilledButton.tonal(
                  onPressed: onOpenLiveWatch,
                  child: const Text(
                    'Open Live Watch',
                    textAlign: TextAlign.center,
                  ),
                ),
              ),
            ],
          ),
        ),
      ),
    );
  }
}

class _UpdateBannerCard extends StatelessWidget {
  const _UpdateBannerCard({
    required this.updateInfo,
    required this.updateProgress,
    required this.isInstallingUpdate,
    required this.onStartUpdate,
    required this.onCancelUpdate,
    required this.onAllowInstalls,
    required this.onOpenReleasePage,
  });

  final AppUpdateInfo updateInfo;
  final UpdateInstallProgress? updateProgress;
  final bool isInstallingUpdate;
  final VoidCallback onStartUpdate;
  final VoidCallback onCancelUpdate;
  final VoidCallback onAllowInstalls;
  final VoidCallback onOpenReleasePage;

  @override
  Widget build(BuildContext context) {
    final theme = Theme.of(context);
    final colorScheme = theme.colorScheme;
    final hasReleaseUrl =
        updateInfo.releaseUrl != null && updateInfo.releaseUrl!.isNotEmpty;
    final needsPermission = updateProgress?.needsInstallPermission == true;
    final progressValue = (updateProgress?.progress ?? 0.0).clamp(0.0, 1.0);

    return Card(
      color: colorScheme.surfaceContainerHigh,
      shape: RoundedRectangleBorder(
        borderRadius: BorderRadius.circular(16),
        side: BorderSide(
          color: colorScheme.primary.withValues(alpha: 0.45),
        ),
      ),
      child: Padding(
        padding: const EdgeInsets.all(16),
        child: Column(
          crossAxisAlignment: CrossAxisAlignment.start,
          children: [
            Row(
              crossAxisAlignment: CrossAxisAlignment.start,
              children: [
                Icon(
                  Icons.system_update_rounded,
                  color: colorScheme.primary,
                ),
                const SizedBox(width: 12),
                Expanded(
                  child: Column(
                    crossAxisAlignment: CrossAxisAlignment.start,
                    children: [
                      Text(
                        'Update available (${updateInfo.latestVersion ?? 'New release'})',
                        style: theme.textTheme.titleMedium?.copyWith(
                          fontWeight: FontWeight.w600,
                          color: colorScheme.onSurface,
                        ),
                      ),
                      const SizedBox(height: 4),
                      Text(
                        'Installed: ${updateInfo.currentVersion}. Download the latest signed APK from GitHub Releases.',
                        style: theme.textTheme.bodyMedium?.copyWith(
                          color: colorScheme.onSurfaceVariant,
                        ),
                      ),
                    ],
                  ),
                ),
              ],
            ),
            if (isInstallingUpdate) ...[
              const SizedBox(height: 12),
              ClipRRect(
                borderRadius: BorderRadius.circular(6),
                child: LinearProgressIndicator(
                  value: progressValue > 0 ? progressValue : null,
                  minHeight: 8,
                ),
              ),
              const SizedBox(height: 6),
              Text(
                updateProgress?.message.isNotEmpty == true
                    ? updateProgress!.message
                    : 'Downloading and verifying update...',
                style: theme.textTheme.bodySmall?.copyWith(
                  color: colorScheme.onSurfaceVariant,
                ),
              ),
            ] else if (needsPermission) ...[
              const SizedBox(height: 10),
              Text(
                'Allow We-Secure to install app updates in Android Settings, then try again.',
                style: theme.textTheme.bodySmall?.copyWith(
                  color: colorScheme.onSurface,
                  fontWeight: FontWeight.w600,
                ),
              ),
            ],
            const SizedBox(height: 12),
            SizedBox(
              width: double.infinity,
              child: Wrap(
                spacing: 8,
                runSpacing: 8,
                alignment: WrapAlignment.end,
                children: [
                  if (hasReleaseUrl)
                    TextButton(
                      onPressed: onOpenReleasePage,
                      child: const Text('Release page'),
                    ),
                  if (isInstallingUpdate)
                    OutlinedButton(
                      onPressed: onCancelUpdate,
                      child: const Text('Cancel'),
                    )
                  else if (needsPermission)
                    FilledButton(
                      onPressed: onAllowInstalls,
                      child: const Text('Allow installs'),
                    )
                  else
                    FilledButton(
                      onPressed: onStartUpdate,
                      child: const Text('Update & Install'),
                    ),
                ],
              ),
            ),
          ],
        ),
      ),
    );
  }
}

class _SeveritySummaryTile extends StatelessWidget {
  const _SeveritySummaryTile({
    required this.severity,
    required this.count,
    required this.onTap,
  });

  final Severity severity;
  final int count;
  final VoidCallback onTap;

  @override
  Widget build(BuildContext context) {
    final theme = Theme.of(context);
    final colorScheme = theme.colorScheme;
    final fg = severityColor(severity, colorScheme);
    final bg = severityBackgroundColor(severity, colorScheme);
    final label = severityLabel(severity);

    return Semantics(
      button: true,
      label: '$label severity: $count open findings',
      child: InkWell(
        onTap: onTap,
        borderRadius: BorderRadius.circular(12),
        child: ConstrainedBox(
          constraints: const BoxConstraints(minHeight: 48),
          child: Container(
            padding: const EdgeInsets.symmetric(horizontal: 12, vertical: 10),
            decoration: BoxDecoration(
              color: bg,
              borderRadius: BorderRadius.circular(12),
              border: Border.all(color: fg.withValues(alpha: 0.3)),
            ),
            child: Row(
              children: [
                Icon(severityIcon(severity), color: fg),
                const SizedBox(width: 10),
                Expanded(
                  child: Column(
                    crossAxisAlignment: CrossAxisAlignment.start,
                    mainAxisAlignment: MainAxisAlignment.center,
                    children: [
                      Text(
                        label,
                        style: theme.textTheme.labelMedium?.copyWith(
                          color: fg,
                          fontWeight: FontWeight.w600,
                        ),
                      ),
                      Text(
                        '$count',
                        style: theme.textTheme.titleMedium?.copyWith(
                          fontWeight: FontWeight.bold,
                        ),
                      ),
                    ],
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

String _formatTimestamp(int ms) {
  final dt = DateTime.fromMillisecondsSinceEpoch(ms).toLocal();
  final y = dt.year.toString().padLeft(4, '0');
  final m = dt.month.toString().padLeft(2, '0');
  final d = dt.day.toString().padLeft(2, '0');
  final hh = dt.hour.toString().padLeft(2, '0');
  final mm = dt.minute.toString().padLeft(2, '0');
  return '$y-$m-$d $hh:$mm';
}
