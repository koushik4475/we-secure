import 'package:material_ui/material_ui.dart';

import '../bridge/we_secure_api.g.dart';
import '../state/we_secure_controller.dart';
import '../theme/app_theme.dart';
import 'live_watch_app_detail_screen.dart';

class LiveWatchScreen extends StatefulWidget {
  const LiveWatchScreen({
    super.key,
    required this.controller,
    this.onQuickLeave,
  });

  final WeSecureController controller;
  final VoidCallback? onQuickLeave;

  @override
  State<LiveWatchScreen> createState() => _LiveWatchScreenState();
}

class _LiveWatchScreenState extends State<LiveWatchScreen>
    with WidgetsBindingObserver {
  @override
  void initState() {
    super.initState();
    WidgetsBinding.instance.addObserver(this);
    WidgetsBinding.instance.addPostFrameCallback((_) {
      if (mounted) {
        widget.controller.startVisibleWatch();
      }
    });
  }

  @override
  void didChangeAppLifecycleState(AppLifecycleState state) {
    if (state == AppLifecycleState.resumed) {
      widget.controller.startVisibleWatch();
    } else if (state == AppLifecycleState.paused ||
        state == AppLifecycleState.inactive ||
        state == AppLifecycleState.hidden) {
      widget.controller.stopVisibleWatch();
    }
  }

  @override
  void dispose() {
    WidgetsBinding.instance.removeObserver(this);
    widget.controller.stopVisibleWatch();
    super.dispose();
  }

  void _openAppDetail(
    String packageName,
    String appLabel,
    String profileScope,
  ) {
    Navigator.of(context).push(
      MaterialPageRoute<void>(
        builder: (_) => LiveWatchAppDetailScreen(
          controller: widget.controller,
          packageName: packageName,
          appLabel: appLabel,
          profileScope: profileScope,
          onQuickLeave: widget.onQuickLeave,
        ),
      ),
    );
  }

  @override
  Widget build(BuildContext context) {
    final theme = Theme.of(context);
    final colorScheme = theme.colorScheme;

    return AnimatedBuilder(
      animation: widget.controller,
      builder: (context, _) {
        final coverage = widget.controller.watchCoverage;
        final isPaused = !widget.controller.isWatchVisible ||
            coverage?.status == WatchStatusCode.paused ||
            coverage?.visibleWatchRunning == false;
        final trafficSummary = widget.controller.watchTrafficSummary;
        final activityItems = widget.controller.watchActivity;
        final hardwareEvents = widget.controller.hardwareEvents;

        final initialHardware = hardwareEvents
            .where((e) => e.isInitialInventory)
            .toList();
        final hardwareChanges = hardwareEvents
            .where((e) => !e.isInitialInventory)
            .toList();

        final showUsageDisclosure = coverage != null &&
            !coverage.usageAccessGranted &&
            !widget.controller.usageAccessDisclosureDismissed;

        final cameraDisplay =
            coverage?.cameraState.toLowerCase() == 'available'
                ? 'Available'
                : 'Unavailable, reason unknown';

        final mediaOrFileApps = widget.controller.apps
            .where((app) => app.hasAllFiles || app.hasMediaAccess)
            .toList();

        final ordinaryTrafficApps = (trafficSummary?.apps ??
                const <WatchTrafficAppSummary>[])
            .where((a) => a.classification != WatchClassification.review)
            .toList();
        final reviewTrafficApps = (trafficSummary?.apps ??
                const <WatchTrafficAppSummary>[])
            .where(
              (a) =>
                  a.classification == WatchClassification.review &&
                  a.reviewState == WatchReviewState.pending,
            )
            .toList();

        return Scaffold(
          appBar: AppBar(
            title: const Text('Live Watch'),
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
            child: RefreshIndicator(
              onRefresh: widget.controller.refreshLiveWatchData,
              child: ListView(
                padding: const EdgeInsets.all(16),
                children: [
                  _CoverageCard(
                    coverage: coverage,
                    isPaused: isPaused,
                    lastRefreshAge: widget.controller.lastRefreshAge,
                    isLoading: widget.controller.isLoadingWatch,
                  ),
                  if (showUsageDisclosure) ...[
                    const SizedBox(height: 16),
                    _UsageAccessDisclosureCard(
                      onEnable: () =>
                          widget.controller.openUsageAccessSettings(),
                      onDecline: widget.controller.dismissUsageAccessDisclosure,
                    ),
                  ],
                  const SizedBox(height: 16),
                  _IncidentViewCard(
                    windowDays: widget.controller.incidentWindowDays,
                    onWindowChanged: widget.controller.setIncidentWindowDays,
                    trafficSummary: trafficSummary,
                    hasAnyHistory: activityItems.isNotEmpty ||
                        (trafficSummary?.apps.isNotEmpty ?? false),
                    onOpenPrivacyDashboard:
                        widget.controller.openPrivacyDashboard,
                    onOpenPrivacySettings:
                        widget.controller.openPrivacySettings,
                  ),
                  const SizedBox(height: 16),
                  _SectionCard(
                    title: 'Activity',
                    icon: Icons.bolt_rounded,
                    subtitle:
                        'Recent app and service events visible to this profile.',
                    child: activityItems.isEmpty
                        ? const Text(
                            'No recent app or service events recorded yet.',
                          )
                        : Column(
                            crossAxisAlignment: CrossAxisAlignment.stretch,
                            children: [
                              for (var i = 0; i < activityItems.length; i++) ...[
                                _ActivityRow(
                                  item: activityItems[i],
                                  onTapApp: activityItems[i].packageName != null
                                      ? () => _openAppDetail(
                                            activityItems[i].packageName!,
                                            activityItems[i].appLabel ??
                                                activityItems[i].packageName!,
                                            activityItems[i].profileScope,
                                          )
                                      : null,
                                ),
                                if (i < activityItems.length - 1)
                                  const Divider(height: 16),
                              ],
                              if (widget.controller.watchHasMore) ...[
                                const SizedBox(height: 12),
                                OutlinedButton(
                                  onPressed: widget
                                          .controller.isLoadingMoreWatchActivity
                                      ? null
                                      : widget.controller.loadMoreWatchActivity,
                                  child: Text(
                                    widget.controller.isLoadingMoreWatchActivity
                                        ? 'Loading...'
                                        : 'Load more',
                                  ),
                                ),
                              ],
                            ],
                          ),
                  ),
                  const SizedBox(height: 16),
                  _SectionCard(
                    title: 'Hardware',
                    icon: Icons.usb_rounded,
                    subtitle:
                        'Coarse USB and audio devices. Device-wide signals are not tied to an app.',
                    child: (initialHardware.isEmpty && hardwareChanges.isEmpty)
                        ? const Text(
                            'No USB or audio hardware events observed in this session.',
                          )
                        : Column(
                            crossAxisAlignment: CrossAxisAlignment.start,
                            children: [
                              Text(
                                'Initial inventory',
                                style: theme.textTheme.labelLarge?.copyWith(
                                  fontWeight: FontWeight.w600,
                                  color: colorScheme.primary,
                                ),
                              ),
                              const SizedBox(height: 6),
                              if (initialHardware.isEmpty)
                                const Text('No initial devices reported.')
                              else
                                for (final hw in initialHardware)
                                  _HardwareRow(event: hw),
                              const Divider(height: 20),
                              Text(
                                'Attach & detach changes',
                                style: theme.textTheme.labelLarge?.copyWith(
                                  fontWeight: FontWeight.w600,
                                  color: colorScheme.primary,
                                ),
                              ),
                              const SizedBox(height: 6),
                              if (hardwareChanges.isEmpty)
                                const Text(
                                  'No attach or detach changes since opening Live Watch.',
                                )
                              else
                                for (final hw in hardwareChanges)
                                  _HardwareRow(event: hw),
                            ],
                          ),
                  ),
                  const SizedBox(height: 16),
                  _SectionCard(
                    title: 'Files & sensors',
                    icon: Icons.perm_media_outlined,
                    subtitle:
                        'Device-wide camera availability and verified file/media permissions.',
                    child: Column(
                      crossAxisAlignment: CrossAxisAlignment.start,
                      children: [
                        Wrap(
                          spacing: 8,
                          runSpacing: 6,
                          crossAxisAlignment: WrapCrossAlignment.center,
                          children: [
                            Text(
                              'Camera:',
                              style: theme.textTheme.bodyMedium?.copyWith(
                                fontWeight: FontWeight.w600,
                              ),
                            ),
                            Text(cameraDisplay),
                          ],
                        ),
                        const SizedBox(height: 10),
                        Text(
                          'Verified media & all-files grants',
                          style: theme.textTheme.labelLarge?.copyWith(
                            fontWeight: FontWeight.w600,
                          ),
                        ),
                        const SizedBox(height: 4),
                        if (mediaOrFileApps.isEmpty)
                          const Text(
                            'No audited apps with verified All-Files or broad Media grants.',
                          )
                        else
                          for (final app in mediaOrFileApps.take(10))
                            Padding(
                              padding: const EdgeInsets.only(bottom: 4),
                              child: Text(
                                '• ${app.label} (${app.packageName}): ${[
                                  if (app.hasAllFiles) 'All-Files access',
                                  if (app.hasMediaAccess) 'Media access',
                                ].join(', ')}',
                              ),
                            ),
                        const SizedBox(height: 8),
                        Text(
                          'Special & selected-file access: Unknown (Android does not let We-Secure list individual selected photos or documents).',
                          style: theme.textTheme.bodySmall?.copyWith(
                            color: colorScheme.onSurfaceVariant,
                          ),
                        ),
                        const SizedBox(height: 12),
                        OutlinedButton(
                          onPressed: widget.controller.openPrivacyDashboard,
                          child: const Text('Open Android Privacy Dashboard'),
                        ),
                      ],
                    ),
                  ),
                  const SizedBox(height: 16),
                  _SectionCard(
                    title: 'Data sent',
                    icon: Icons.upload_rounded,
                    subtitle:
                        'Android reports byte totals only. Android does not identify what was sent.',
                    child: Column(
                      crossAxisAlignment: CrossAxisAlignment.start,
                      children: [
                        if (trafficSummary == null)
                          const Text('No network byte totals loaded yet.')
                        else ...[
                          Text(
                            'Window totals (${widget.controller.incidentWindowDays == 7 ? '7d' : '24h'}): Sent ${_formatBytes(trafficSummary.totalTxBytes)} • Received ${_formatBytes(trafficSummary.totalRxBytes)}',
                            style: theme.textTheme.bodyMedium?.copyWith(
                              fontWeight: FontWeight.w600,
                            ),
                          ),
                          const SizedBox(height: 8),
                          if (ordinaryTrafficApps.isNotEmpty) ...[
                            Text(
                              'Ordinary totals',
                              style: theme.textTheme.labelLarge?.copyWith(
                                fontWeight: FontWeight.w600,
                              ),
                            ),
                            const SizedBox(height: 4),
                            for (final app in ordinaryTrafficApps)
                              Padding(
                                padding: const EdgeInsets.only(bottom: 6),
                                child: Text(
                                  '• ${app.appLabel} (${app.networkType}): Sent ${_formatBytes(app.txBytes)} • Received ${_formatBytes(app.rxBytes)}',
                                ),
                              ),
                          ],
                          if (reviewTrafficApps.isNotEmpty) ...[
                            const SizedBox(height: 10),
                            Text(
                              'Items to review',
                              style: theme.textTheme.labelLarge?.copyWith(
                                fontWeight: FontWeight.w600,
                                color: colorScheme.error,
                              ),
                            ),
                            const SizedBox(height: 8),
                            for (final app in reviewTrafficApps)
                              _TrafficReviewCard(
                                app: app,
                                onAppInfo: () => _openAppDetail(
                                  app.packageName,
                                  app.appLabel,
                                  app.profileScope,
                                ),
                                onReviewPermissions: () =>
                                    widget.controller.openPrivacySettings(),
                                onAndroidDataUsage: () => widget.controller
                                    .openAppDataUsage(app.packageName),
                                onMarkExpected: () =>
                                    widget.controller.reviewWatchTraffic(
                                      app.packageName,
                                      app.networkType,
                                      WatchReviewAction.markExpected,
                                    ),
                                onDismiss: () =>
                                    widget.controller.reviewWatchTraffic(
                                      app.packageName,
                                      app.networkType,
                                      WatchReviewAction.dismiss,
                                    ),
                              ),
                          ],
                        ],
                      ],
                    ),
                  ),
                ],
              ),
            ),
          ),
        );
      },
    );
  }
}

class _CoverageCard extends StatelessWidget {
  const _CoverageCard({
    required this.coverage,
    required this.isPaused,
    required this.lastRefreshAge,
    required this.isLoading,
  });

  final WatchCoverage? coverage;
  final bool isPaused;
  final String lastRefreshAge;
  final bool isLoading;

  @override
  Widget build(BuildContext context) {
    final theme = Theme.of(context);
    final colorScheme = theme.colorScheme;
    final statusLabel = isPaused ? 'Paused' : 'Active';

    return Card(
      child: Padding(
        padding: const EdgeInsets.all(16),
        child: Column(
          crossAxisAlignment: CrossAxisAlignment.start,
          children: [
            SizedBox(
              width: double.infinity,
              child: Wrap(
                spacing: 8,
                runSpacing: 8,
                alignment: WrapAlignment.spaceBetween,
                crossAxisAlignment: WrapCrossAlignment.center,
                children: [
                  Text(
                    'Coverage',
                    style: theme.textTheme.titleMedium?.copyWith(
                      fontWeight: FontWeight.w600,
                    ),
                  ),
                  Container(
                    padding: const EdgeInsets.symmetric(
                      horizontal: 10,
                      vertical: 4,
                    ),
                    decoration: BoxDecoration(
                      color: isPaused
                          ? colorScheme.secondaryContainer
                          : WeSecureSemanticColors.of(context).healthyContainer,
                      borderRadius: BorderRadius.circular(8),
                    ),
                    child: Text(
                      statusLabel,
                      style: theme.textTheme.labelMedium?.copyWith(
                        fontWeight: FontWeight.w600,
                        color: isPaused
                            ? colorScheme.onSecondaryContainer
                            : WeSecureSemanticColors.of(context).healthy,
                      ),
                    ),
                  ),
                ],
              ),
            ),
            const SizedBox(height: 8),
            Text(
              'Last refresh: $lastRefreshAge',
              style: theme.textTheme.bodyMedium?.copyWith(
                color: colorScheme.onSurfaceVariant,
              ),
            ),
            if (coverage != null) ...[
              const SizedBox(height: 8),
              Wrap(
                spacing: 8,
                runSpacing: 6,
                children: [
                  _CoveragePill(
                    label: 'Usage Access',
                    available: coverage!.usageAccessGranted,
                  ),
                  _CoveragePill(
                    label: 'Network stats',
                    available: coverage!.networkStatsSupported,
                  ),
                  _CoveragePill(
                    label: 'USB/Audio',
                    available: coverage!.usbSignalSupported,
                  ),
                  _CoveragePill(
                    label: 'Camera signal',
                    available: coverage!.cameraSignalSupported,
                  ),
                ],
              ),
              if (coverage!.gapReason != null &&
                  coverage!.gapReason!.isNotEmpty) ...[
                const SizedBox(height: 10),
                Text(
                  'Unavailable / gap: ${coverage!.gapReason}',
                  style: theme.textTheme.bodySmall?.copyWith(
                    color: colorScheme.error,
                  ),
                ),
              ],
              if (coverage!.gaps.isNotEmpty) ...[
                const SizedBox(height: 6),
                for (final gap in coverage!.gaps)
                  Text(
                    '• $gap',
                    style: theme.textTheme.bodySmall?.copyWith(
                      color: colorScheme.onSurfaceVariant,
                    ),
                  ),
              ],
            ] else if (isLoading) ...[
              const SizedBox(height: 10),
              const LinearProgressIndicator(),
            ],
          ],
        ),
      ),
    );
  }
}

class _CoveragePill extends StatelessWidget {
  const _CoveragePill({required this.label, required this.available});

  final String label;
  final bool available;

  @override
  Widget build(BuildContext context) {
    final theme = Theme.of(context);
    final colorScheme = theme.colorScheme;
    final semantic = WeSecureSemanticColors.of(context);
    return Container(
      padding: const EdgeInsets.symmetric(horizontal: 8, vertical: 4),
      decoration: BoxDecoration(
        color: available
            ? semantic.healthyContainer
            : colorScheme.surfaceContainerHighest,
        borderRadius: BorderRadius.circular(8),
      ),
      child: Text(
        '$label: ${available ? 'On' : 'Limited'}',
        style: theme.textTheme.labelSmall?.copyWith(
          color: available ? semantic.healthy : colorScheme.onSurfaceVariant,
          fontWeight: FontWeight.w600,
        ),
      ),
    );
  }
}

class _UsageAccessDisclosureCard extends StatelessWidget {
  const _UsageAccessDisclosureCard({
    required this.onEnable,
    required this.onDecline,
  });

  final VoidCallback onEnable;
  final VoidCallback onDecline;

  @override
  Widget build(BuildContext context) {
    final theme = Theme.of(context);
    final colorScheme = theme.colorScheme;
    return Card(
      color: colorScheme.secondaryContainer.withValues(alpha: 0.55),
      child: Padding(
        padding: const EdgeInsets.all(16),
        child: Column(
          crossAxisAlignment: CrossAxisAlignment.start,
          children: [
            Text(
              'Optional: Allow Usage Access',
              style: theme.textTheme.titleMedium?.copyWith(
                fontWeight: FontWeight.w600,
              ),
            ),
            const SizedBox(height: 6),
            const Text(
              'Usage Access lets We-Secure read app activity history and per-app network traffic totals. Detailed activity is kept locally for up to 7 days (max 10,000 rows) and traffic summaries up to 14 days, subject to your retention setting. If you decline, hardware checks and manual audit review still work.',
            ),
            const SizedBox(height: 12),
            Wrap(
              spacing: 8,
              runSpacing: 8,
              children: [
                FilledButton(
                  onPressed: onEnable,
                  child: const Text('Open Usage Access Settings'),
                ),
                TextButton(
                  onPressed: onDecline,
                  child: const Text('Not now'),
                ),
              ],
            ),
          ],
        ),
      ),
    );
  }
}

class _IncidentViewCard extends StatelessWidget {
  const _IncidentViewCard({
    required this.windowDays,
    required this.onWindowChanged,
    required this.trafficSummary,
    required this.hasAnyHistory,
    required this.onOpenPrivacyDashboard,
    required this.onOpenPrivacySettings,
  });

  final int windowDays;
  final ValueChanged<int> onWindowChanged;
  final WatchTrafficSummary? trafficSummary;
  final bool hasAnyHistory;
  final VoidCallback onOpenPrivacyDashboard;
  final VoidCallback onOpenPrivacySettings;

  @override
  Widget build(BuildContext context) {
    final theme = Theme.of(context);
    final colorScheme = theme.colorScheme;
    final missingIntervals = trafficSummary?.missingIntervals ?? const [];

    return Card(
      child: Padding(
        padding: const EdgeInsets.all(16),
        child: Column(
          crossAxisAlignment: CrossAxisAlignment.start,
          children: [
            Text(
              'Incident view',
              style: theme.textTheme.titleMedium?.copyWith(
                fontWeight: FontWeight.w600,
              ),
            ),
            const SizedBox(height: 8),
            Wrap(
              spacing: 8,
              runSpacing: 8,
              children: [
                ChoiceChip(
                  label: const Text('24h'),
                  selected: windowDays == 1,
                  onSelected: (_) => onWindowChanged(1),
                ),
                ChoiceChip(
                  label: const Text('7d'),
                  selected: windowDays == 7,
                  onSelected: (_) => onWindowChanged(7),
                ),
              ],
            ),
            const SizedBox(height: 12),
            Container(
              width: double.infinity,
              padding: const EdgeInsets.all(12),
              decoration: BoxDecoration(
                color: colorScheme.surfaceContainerHighest.withValues(alpha: 0.6),
                borderRadius: BorderRadius.circular(10),
              ),
              child: const Text(
                'Was my data stolen? These records cannot establish theft.',
                style: TextStyle(fontWeight: FontWeight.w600),
              ),
            ),
            if (!hasAnyHistory) ...[
              const SizedBox(height: 10),
              Text(
                'History is empty for this window. Empty history does not mean your device is clean or that no activity occurred.',
                style: theme.textTheme.bodySmall?.copyWith(
                  color: colorScheme.onSurfaceVariant,
                ),
              ),
            ],
            if (missingIntervals.isNotEmpty) ...[
              const SizedBox(height: 10),
              Text(
                'Missing intervals (${missingIntervals.length})',
                style: theme.textTheme.labelLarge?.copyWith(
                  fontWeight: FontWeight.w600,
                ),
              ),
              const SizedBox(height: 4),
              for (final interval in missingIntervals)
                Container(
                  width: double.infinity,
                  margin: const EdgeInsets.only(bottom: 4),
                  padding: const EdgeInsets.symmetric(
                    horizontal: 10,
                    vertical: 6,
                  ),
                  decoration: BoxDecoration(
                    color: colorScheme.errorContainer.withValues(alpha: 0.35),
                    borderRadius: BorderRadius.circular(8),
                  ),
                  child: Text(
                    interval,
                    style: theme.textTheme.bodySmall,
                  ),
                ),
            ],
            const SizedBox(height: 12),
            Text(
              'Guided steps',
              style: theme.textTheme.labelLarge?.copyWith(
                fontWeight: FontWeight.w600,
              ),
            ),
            const SizedBox(height: 4),
            const Text('1. Check Android Privacy Dashboard for recent sensor use.'),
            const Text('2. Review account activity and recent sign-ins.'),
            const Text('3. Stop sharing sensitive albums, location, or linked devices.'),
            const Text('4. Restrict unfamiliar apps in Android settings.'),
            const SizedBox(height: 10),
            Wrap(
              spacing: 8,
              runSpacing: 8,
              children: [
                OutlinedButton(
                  onPressed: onOpenPrivacyDashboard,
                  child: const Text('Privacy Dashboard'),
                ),
                OutlinedButton(
                  onPressed: onOpenPrivacySettings,
                  child: const Text('Restrict app in Android settings'),
                ),
              ],
            ),
          ],
        ),
      ),
    );
  }
}

class _SectionCard extends StatelessWidget {
  const _SectionCard({
    required this.title,
    required this.icon,
    required this.subtitle,
    required this.child,
  });

  final String title;
  final IconData icon;
  final String subtitle;
  final Widget child;

  @override
  Widget build(BuildContext context) {
    final theme = Theme.of(context);
    final colorScheme = theme.colorScheme;
    return Card(
      child: Padding(
        padding: const EdgeInsets.all(16),
        child: Column(
          crossAxisAlignment: CrossAxisAlignment.start,
          children: [
            Row(
              crossAxisAlignment: CrossAxisAlignment.start,
              children: [
                Icon(icon, size: 20, color: colorScheme.primary),
                const SizedBox(width: 8),
                Expanded(
                  child: Text(
                    title,
                    style: theme.textTheme.titleMedium?.copyWith(
                      fontWeight: FontWeight.w600,
                    ),
                  ),
                ),
              ],
            ),
            const SizedBox(height: 4),
            Text(
              subtitle,
              style: theme.textTheme.bodySmall?.copyWith(
                color: colorScheme.onSurfaceVariant,
              ),
            ),
            const SizedBox(height: 12),
            child,
          ],
        ),
      ),
    );
  }
}

class _ActivityRow extends StatelessWidget {
  const _ActivityRow({required this.item, this.onTapApp});

  final WatchActivityItem item;
  final VoidCallback? onTapApp;

  @override
  Widget build(BuildContext context) {
    final theme = Theme.of(context);
    final colorScheme = theme.colorScheme;
    final title = item.appLabel ?? item.packageName ?? 'Device-wide event';

    return InkWell(
      onTap: onTapApp,
      borderRadius: BorderRadius.circular(8),
      child: Padding(
        padding: const EdgeInsets.symmetric(vertical: 4),
        child: Row(
          crossAxisAlignment: CrossAxisAlignment.start,
          children: [
            Expanded(
              child: Column(
                crossAxisAlignment: CrossAxisAlignment.start,
                children: [
                  Text(
                    title,
                    style: theme.textTheme.bodyMedium?.copyWith(
                      fontWeight: FontWeight.w600,
                    ),
                  ),
                  const SizedBox(height: 2),
                  Text(
                    item.summary,
                    style: theme.textTheme.bodySmall,
                  ),
                  const SizedBox(height: 2),
                  Text(
                    '${_formatTimestamp(item.observedAtMs)} • ${item.profileScope} • ${item.source}',
                    style: theme.textTheme.labelSmall?.copyWith(
                      color: colorScheme.onSurfaceVariant,
                    ),
                  ),
                ],
              ),
            ),
            if (onTapApp != null)
              const Padding(
                padding: EdgeInsets.only(left: 8, top: 4),
                child: Icon(Icons.chevron_right_rounded),
              ),
          ],
        ),
      ),
    );
  }
}

class _HardwareRow extends StatelessWidget {
  const _HardwareRow({required this.event});

  final HardwareChangeEvent event;

  @override
  Widget build(BuildContext context) {
    final theme = Theme.of(context);
    return Padding(
      padding: const EdgeInsets.only(bottom: 6),
      child: Text(
        '• ${event.coarseType} (${event.sensorType}, ${event.direction}) — ${event.connected ? 'connected' : 'disconnected'} • ${_formatTimestamp(event.timestampMs)}',
        style: theme.textTheme.bodySmall,
      ),
    );
  }
}

class _TrafficReviewCard extends StatelessWidget {
  const _TrafficReviewCard({
    required this.app,
    required this.onAppInfo,
    required this.onReviewPermissions,
    required this.onAndroidDataUsage,
    required this.onMarkExpected,
    required this.onDismiss,
  });

  final WatchTrafficAppSummary app;
  final VoidCallback onAppInfo;
  final VoidCallback onReviewPermissions;
  final VoidCallback onAndroidDataUsage;
  final VoidCallback onMarkExpected;
  final VoidCallback onDismiss;

  @override
  Widget build(BuildContext context) {
    final theme = Theme.of(context);
    final colorScheme = theme.colorScheme;
    return Container(
      width: double.infinity,
      margin: const EdgeInsets.only(bottom: 12),
      padding: const EdgeInsets.all(12),
      decoration: BoxDecoration(
        color: colorScheme.errorContainer.withValues(alpha: 0.25),
        borderRadius: BorderRadius.circular(12),
        border: Border.all(
          color: colorScheme.error.withValues(alpha: 0.3),
        ),
      ),
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          Text(
            '${app.appLabel} sent ${_formatMiB(app.txBytes)} (${app.networkType})',
            style: theme.textTheme.bodyMedium?.copyWith(
              fontWeight: FontWeight.w600,
            ),
          ),
          const SizedBox(height: 4),
          Text(
            app.explanation,
            style: theme.textTheme.bodySmall,
          ),
          const SizedBox(height: 4),
          Text(
            'Android does not identify what was sent.',
            style: theme.textTheme.bodySmall?.copyWith(
              color: colorScheme.onSurfaceVariant,
              fontStyle: FontStyle.italic,
            ),
          ),
          const SizedBox(height: 10),
          Wrap(
            spacing: 8,
            runSpacing: 8,
            children: [
              OutlinedButton(
                onPressed: onAppInfo,
                child: const Text('App info'),
              ),
              OutlinedButton(
                onPressed: onReviewPermissions,
                child: const Text('Review permissions'),
              ),
              OutlinedButton(
                onPressed: onAndroidDataUsage,
                child: const Text('Android data usage'),
              ),
              FilledButton.tonal(
                onPressed: onMarkExpected,
                child: const Text('Mark expected'),
              ),
              TextButton(
                onPressed: onDismiss,
                child: const Text('Dismiss'),
              ),
            ],
          ),
        ],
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

String _formatMiB(int bytes) {
  final mib = bytes / (1024 * 1024);
  if (mib >= 1 && (mib - mib.round()).abs() < 0.01) {
    return '${mib.round()} MiB';
  }
  return _formatBytes(bytes);
}

String _formatBytes(int bytes) {
  if (bytes < 1024) return '$bytes B';
  final kib = bytes / 1024;
  if (kib < 1024) return '${kib.toStringAsFixed(1)} KiB';
  final mib = kib / 1024;
  if (mib < 1024) return '${mib.toStringAsFixed(1)} MiB';
  final gib = mib / 1024;
  return '${gib.toStringAsFixed(2)} GiB';
}
