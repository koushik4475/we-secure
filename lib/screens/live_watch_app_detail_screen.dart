import 'package:material_ui/material_ui.dart';

import '../bridge/we_secure_api.g.dart';
import '../state/we_secure_controller.dart';

class LiveWatchAppDetailScreen extends StatefulWidget {
  const LiveWatchAppDetailScreen({
    super.key,
    required this.controller,
    required this.packageName,
    required this.appLabel,
    required this.profileScope,
    this.onQuickLeave,
  });

  final WeSecureController controller;
  final String packageName;
  final String appLabel;
  final String profileScope;
  final VoidCallback? onQuickLeave;

  @override
  State<LiveWatchAppDetailScreen> createState() =>
      _LiveWatchAppDetailScreenState();
}

class _LiveWatchAppDetailScreenState extends State<LiveWatchAppDetailScreen> {
  List<WatchActivityItem> _fetchedActivity = const [];
  bool _loadingActivity = false;

  @override
  void initState() {
    super.initState();
    _loadPackageActivity();
  }

  Future<void> _loadPackageActivity() async {
    setState(() => _loadingActivity = true);
    final items = await widget.controller.getAppWatchActivity(
      widget.packageName,
    );
    if (!mounted) return;
    setState(() {
      _fetchedActivity = items;
      _loadingActivity = false;
    });
  }

  @override
  Widget build(BuildContext context) {
    final theme = Theme.of(context);
    final colorScheme = theme.colorScheme;

    return AnimatedBuilder(
      animation: widget.controller,
      builder: (context, _) {
        final cachedAppEvents = widget.controller.watchActivity
            .where((item) => item.packageName == widget.packageName)
            .toList();
        final seenIds = <String>{};
        final appEvents = <WatchActivityItem>[];
        for (final item in [..._fetchedActivity, ...cachedAppEvents]) {
          if (seenIds.add(item.id)) {
            appEvents.add(item);
          }
        }
        appEvents.sort((a, b) => b.observedAtMs.compareTo(a.observedAtMs));

        AuditedApp? auditedApp;
        for (final app in widget.controller.apps) {
          if (app.packageName == widget.packageName) {
            auditedApp = app;
            break;
          }
        }

        final trafficEntries = (widget.controller.watchTrafficSummary?.apps ??
                const <WatchTrafficAppSummary>[])
            .where((t) => t.packageName == widget.packageName)
            .toList();

        final deviceWideItems = widget.controller.watchActivity
            .where(
              (item) => item.packageName == null || item.category == 'hardware',
            )
            .toList();
        final hardwareEvents = widget.controller.hardwareEvents;

        return Scaffold(
          appBar: AppBar(
            title: Text(
              widget.appLabel,
              overflow: TextOverflow.ellipsis,
            ),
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
                Card(
                  child: Padding(
                    padding: const EdgeInsets.all(16),
                    child: Column(
                      crossAxisAlignment: CrossAxisAlignment.start,
                      children: [
                        Text(
                          widget.appLabel,
                          style: theme.textTheme.titleLarge?.copyWith(
                            fontWeight: FontWeight.bold,
                          ),
                        ),
                        const SizedBox(height: 4),
                        Text(
                          widget.packageName,
                          style: theme.textTheme.bodyMedium?.copyWith(
                            color: colorScheme.onSurfaceVariant,
                          ),
                        ),
                        const SizedBox(height: 8),
                        Wrap(
                          spacing: 8,
                          runSpacing: 8,
                          children: [
                            Chip(
                              label: Text('Profile: ${widget.profileScope}'),
                              visualDensity: VisualDensity.compact,
                            ),
                            if (auditedApp != null)
                              Chip(
                                label: Text(
                                  auditedApp.isKnownStore
                                      ? 'Known store'
                                      : 'Outside known stores',
                                ),
                                visualDensity: VisualDensity.compact,
                              ),
                          ],
                        ),
                      ],
                    ),
                  ),
                ),
                const SizedBox(height: 16),
                _TimelineSectionCard(
                  title: 'Android events',
                  subtitle:
                      'Timestamped foreground, service, or file events recorded for this package.',
                  icon: Icons.timeline_rounded,
                  child: _loadingActivity && appEvents.isEmpty
                      ? const Padding(
                          padding: EdgeInsets.symmetric(vertical: 8),
                          child: LinearProgressIndicator(),
                        )
                      : appEvents.isEmpty
                      ? const Text(
                          'No Android events recorded for this app in the current window.',
                        )
                      : Column(
                          crossAxisAlignment: CrossAxisAlignment.start,
                          children: [
                            for (var i = 0; i < appEvents.length; i++) ...[
                              _EventTimelineRow(
                                timestampMs: appEvents[i].observedAtMs,
                                title: appEvents[i].summary,
                                detail:
                                    '${appEvents[i].category} • ${appEvents[i].signalType} • ${appEvents[i].source}',
                              ),
                              if (i < appEvents.length - 1)
                                const Divider(height: 16),
                            ],
                          ],
                        ),
                ),
                const SizedBox(height: 16),
                _TimelineSectionCard(
                  title: 'Verified permissions',
                  subtitle:
                      'From the latest completed audit. Granted permissions do not prove sensor or data use.',
                  icon: Icons.verified_user_outlined,
                  child: auditedApp == null
                      ? const Text(
                          'No audited app record yet. Run a scan to inspect verified permissions.',
                        )
                      : _VerifiedPermissionsBody(app: auditedApp),
                ),
                const SizedBox(height: 16),
                _TimelineSectionCard(
                  title: 'Traffic totals',
                  subtitle:
                      'Byte totals from Android network stats. Android does not identify what was sent.',
                  icon: Icons.data_usage_rounded,
                  child: trafficEntries.isEmpty
                      ? Column(
                          crossAxisAlignment: CrossAxisAlignment.start,
                          children: [
                            const Text(
                              'No traffic totals recorded for this app in the selected window.',
                            ),
                            const SizedBox(height: 8),
                            OutlinedButton(
                              onPressed: () => widget.controller
                                  .openAppDataUsage(widget.packageName),
                              child: const Text('Android data usage'),
                            ),
                          ],
                        )
                      : Column(
                          crossAxisAlignment: CrossAxisAlignment.start,
                          children: [
                            for (var i = 0; i < trafficEntries.length; i++) ...[
                              _TrafficEntryRow(entry: trafficEntries[i]),
                              if (i < trafficEntries.length - 1)
                                const Divider(height: 16),
                            ],
                            const SizedBox(height: 8),
                            OutlinedButton(
                              onPressed: () => widget.controller
                                  .openAppDataUsage(widget.packageName),
                              child: const Text('Android data usage'),
                            ),
                          ],
                        ),
                ),
                const SizedBox(height: 16),
                _TimelineSectionCard(
                  title: 'Device-wide changes',
                  subtitle:
                      'Device-wide hardware or sensor changes are never attributed to a specific app.',
                  icon: Icons.devices_other_rounded,
                  child: (hardwareEvents.isEmpty && deviceWideItems.isEmpty)
                      ? const Text('No device-wide hardware changes recorded.')
                      : Column(
                          crossAxisAlignment: CrossAxisAlignment.start,
                          children: [
                            for (final hw in hardwareEvents.take(10)) ...[
                              _EventTimelineRow(
                                timestampMs: hw.timestampMs,
                                title:
                                    '${hw.coarseType} (${hw.connected ? 'connected' : 'disconnected'})',
                                detail:
                                    'Device-wide ${hw.sensorType} • ${hw.isInitialInventory ? 'Initial inventory' : 'Change'}',
                              ),
                              const Divider(height: 16),
                            ],
                            for (var i = 0; i < deviceWideItems.length && i < 10; i++) ...[
                              _EventTimelineRow(
                                timestampMs: deviceWideItems[i].observedAtMs,
                                title: deviceWideItems[i].summary,
                                detail:
                                    'Device-wide • ${deviceWideItems[i].source}',
                              ),
                              if (i < deviceWideItems.length - 1 && i < 9)
                                const Divider(height: 16),
                            ],
                          ],
                        ),
                ),
              ],
            ),
          ),
        );
      },
    );
  }
}

class _TimelineSectionCard extends StatelessWidget {
  const _TimelineSectionCard({
    required this.title,
    required this.subtitle,
    required this.icon,
    required this.child,
  });

  final String title;
  final String subtitle;
  final IconData icon;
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

class _EventTimelineRow extends StatelessWidget {
  const _EventTimelineRow({
    required this.timestampMs,
    required this.title,
    required this.detail,
  });

  final int timestampMs;
  final String title;
  final String detail;

  @override
  Widget build(BuildContext context) {
    final theme = Theme.of(context);
    final colorScheme = theme.colorScheme;
    return Column(
      crossAxisAlignment: CrossAxisAlignment.start,
      children: [
        Text(
          _formatDetailTimestamp(timestampMs),
          style: theme.textTheme.labelSmall?.copyWith(
            color: colorScheme.primary,
            fontWeight: FontWeight.w600,
          ),
        ),
        const SizedBox(height: 2),
        Text(
          title,
          style: theme.textTheme.bodyMedium?.copyWith(
            fontWeight: FontWeight.w500,
          ),
        ),
        const SizedBox(height: 2),
        Text(
          detail,
          style: theme.textTheme.bodySmall?.copyWith(
            color: colorScheme.onSurfaceVariant,
          ),
        ),
      ],
    );
  }
}

class _VerifiedPermissionsBody extends StatelessWidget {
  const _VerifiedPermissionsBody({required this.app});

  final AuditedApp app;

  @override
  Widget build(BuildContext context) {
    final granted = <String>[
      if (app.hasAccessibility) 'Accessibility',
      if (app.hasNotificationAccess) 'Notification Access',
      if (app.isDeviceAdmin) 'Device Admin',
      if (app.hasOverlay) 'Display Over Apps',
      if (app.hasAllFiles) 'All Files Access',
      if (app.hasCamera) 'Camera',
      if (app.hasMic) 'Microphone',
      if (app.hasLocation) 'Location',
      if (app.hasBackgroundLocation) 'Background Location',
      if (app.hasMediaAccess) 'Media Access',
      if (app.hasSmsAccess) 'SMS Access',
    ];

    if (granted.isEmpty) {
      return Text(
        'No sensitive permissions recorded as granted at ${_formatDetailTimestamp(app.updatedAtMs)}.',
      );
    }

    return Column(
      crossAxisAlignment: CrossAxisAlignment.start,
      children: [
        Text(
          'Audited ${_formatDetailTimestamp(app.updatedAtMs)}',
          style: Theme.of(context).textTheme.labelSmall,
        ),
        const SizedBox(height: 8),
        Wrap(
          spacing: 8,
          runSpacing: 8,
          children: granted
              .map(
                (perm) => Chip(
                  label: Text(perm),
                  visualDensity: VisualDensity.compact,
                ),
              )
              .toList(),
        ),
      ],
    );
  }
}

class _TrafficEntryRow extends StatelessWidget {
  const _TrafficEntryRow({required this.entry});

  final WatchTrafficAppSummary entry;

  @override
  Widget build(BuildContext context) {
    final theme = Theme.of(context);
    final colorScheme = theme.colorScheme;
    return Column(
      crossAxisAlignment: CrossAxisAlignment.start,
      children: [
        Text(
          '${entry.networkType} • Sent ${_formatBytes(entry.txBytes)} • Received ${_formatBytes(entry.rxBytes)}',
          style: theme.textTheme.bodyMedium?.copyWith(
            fontWeight: FontWeight.w600,
          ),
        ),
        const SizedBox(height: 2),
        Text(
          'Observed ${_formatDetailTimestamp(entry.observedAtMs)} • ${entry.explanation}',
          style: theme.textTheme.bodySmall?.copyWith(
            color: colorScheme.onSurfaceVariant,
          ),
        ),
      ],
    );
  }
}

String _formatDetailTimestamp(int ms) {
  final dt = DateTime.fromMillisecondsSinceEpoch(ms).toLocal();
  final y = dt.year.toString().padLeft(4, '0');
  final m = dt.month.toString().padLeft(2, '0');
  final d = dt.day.toString().padLeft(2, '0');
  final hh = dt.hour.toString().padLeft(2, '0');
  final mm = dt.minute.toString().padLeft(2, '0');
  return '$y-$m-$d $hh:$mm';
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
