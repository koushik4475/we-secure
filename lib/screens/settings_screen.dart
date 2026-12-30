import 'package:material_ui/material_ui.dart';

import '../bridge/we_secure_api.g.dart';
import '../state/we_secure_controller.dart';
import '../theme/app_theme.dart';
import 'history_screen.dart';

class SettingsScreen extends StatelessWidget {
  const SettingsScreen({
    super.key,
    required this.controller,
    this.onQuickLeave,
  });

  final WeSecureController controller;
  final VoidCallback? onQuickLeave;

  static const _retentionOptions = [7, 30, 90];

  @override
  Widget build(BuildContext context) {
    final theme = Theme.of(context);
    final colorScheme = theme.colorScheme;
    final watch = controller.watchStatus;
    final perms = controller.permissionStatus;
    final updateInfo = controller.updateInfo;
    final updateProgress = controller.updateInstallProgress;
    final isCheckingForUpdate = controller.isCheckingForUpdate;
    final isInstallingUpdate = controller.isInstallingUpdate;

    final acknowledgedFindings = controller.findings
        .where((f) => f.status == FindingStatus.trusted)
        .toList();

    final hasBaseline = controller.latestCompletedScan != null;
    final currentRetention = _retentionOptions.contains(
      controller.dataRetentionDays,
    )
        ? controller.dataRetentionDays
        : 30;

    return SafeArea(
      child: ListView(
        padding: const EdgeInsets.all(16),
        children: [
          Card(
            child: Semantics(
              toggled: watch?.enabled ?? false,
              label: 'Guardian scheduled checks switch',
              child: SwitchListTile(
                title: const Text('Guardian scheduled checks'),
                subtitle: Text(
                  !hasBaseline
                      ? 'Complete a manual audit before opting in.'
                      : watch?.running == true
                      ? 'Checking now'
                      : watch?.scheduled == true
                      ? '${watch?.statusText}. Android may delay checks.'
                      : watch?.enabled == true
                      ? 'Requested, but scheduling is unverified.'
                      : 'Off. Manual scans remain available.',
                ),
                value: watch?.enabled ?? false,
                onChanged: (watch?.supportedInBuild ?? false) && hasBaseline
                    ? (value) async {
                        if (value) {
                          final accepted = await showDialog<bool>(
                            context: context,
                            builder: (ctx) => AlertDialog(
                              title: const Text('Enable Guardian?'),
                              content: const Text(
                                'Guardian checks verified permission gains and app changes about every 6 hours when Android allows. Timing can be delayed by battery settings, Doze or force-stop. Notifications are optional; lock-screen alerts use discreet text. You can turn Guardian off here at any time.',
                              ),
                              actions: [
                                TextButton(
                                  onPressed: () => Navigator.pop(ctx, false),
                                  child: const Text('Cancel'),
                                ),
                                FilledButton(
                                  onPressed: () => Navigator.pop(ctx, true),
                                  child: const Text('Enable'),
                                ),
                              ],
                            ),
                          );
                          if (accepted != true) return;
                        }
                        await controller.setWatch(value);
                      }
                    : null,
              ),
            ),
          ),
          if (watch != null) ...[
            const SizedBox(height: 8),
            Card(
              child: Padding(
                padding: const EdgeInsets.all(16),
                child: Text(
                  'Notifications: ${watch.canNotify == true ? 'available' : 'system alerts off or unverified'}. Last successful check: ${watch.lastSuccessMs == null ? 'none' : DateTime.fromMillisecondsSinceEpoch(watch.lastSuccessMs!).toLocal()}. ${watch.lastError == null ? '' : 'Last check did not finish cleanly.'} In-app findings remain available.',
                ),
              ),
            ),
          ],
          const SizedBox(height: 16),
          Card(
            child: Column(
              children: [
                Semantics(
                  toggled: controller.screenShieldEnabled,
                  label: 'Screen Shield switch',
                  child: SwitchListTile(
                    title: const Text('Screen Shield'),
                    subtitle: const Text(
                      'Blocks screenshots and screen mirroring (turn off when using Screen Bridge).',
                    ),
                    value: controller.screenShieldEnabled,
                    onChanged: controller.setScreenShieldEnabled,
                  ),
                ),
                const Divider(height: 1),
                Semantics(
                  toggled: controller.discreetNotificationsEnabled,
                  label: 'Discreet notifications switch',
                  child: SwitchListTile(
                    title: const Text('Discreet notifications'),
                    subtitle: const Text(
                      'Use generic wording on lock-screen and background alerts.',
                    ),
                    value: controller.discreetNotificationsEnabled,
                    onChanged: controller.setDiscreetNotificationsEnabled,
                  ),
                ),
                const Divider(height: 1),
                Semantics(
                  toggled:
                      controller.watchCoverage?.backgroundSummariesEnabled ??
                      false,
                  label: 'Live Watch background summaries switch',
                  child: SwitchListTile(
                    title: const Text('Live Watch background summaries'),
                    subtitle: const Text(
                      'Record periodic local activity and traffic summaries while Live Watch is closed.',
                    ),
                    value:
                        controller.watchCoverage?.backgroundSummariesEnabled ??
                        false,
                    onChanged: controller.setBackgroundWatchSummaries,
                  ),
                ),
                const Divider(height: 1),
                Padding(
                  padding: const EdgeInsets.symmetric(
                    horizontal: 16,
                    vertical: 12,
                  ),
                  child: SizedBox(
                    width: double.infinity,
                    child: Wrap(
                      spacing: 12,
                      runSpacing: 8,
                      alignment: WrapAlignment.spaceBetween,
                      crossAxisAlignment: WrapCrossAlignment.center,
                      children: [
                        Column(
                          crossAxisAlignment: CrossAxisAlignment.start,
                          children: [
                            Text(
                              'Data retention',
                              style: theme.textTheme.bodyLarge,
                            ),
                            Text(
                              'How long scan history is kept on device.',
                              style: theme.textTheme.bodySmall?.copyWith(
                                color: colorScheme.onSurfaceVariant,
                              ),
                            ),
                          ],
                        ),
                        DropdownButton<int>(
                          value: currentRetention,
                          onChanged: (days) {
                            if (days != null) {
                              controller.setDataRetentionDays(days);
                            }
                          },
                          items: _retentionOptions
                              .map(
                                (days) => DropdownMenuItem<int>(
                                  value: days,
                                  child: Text('$days days'),
                                ),
                              )
                              .toList(),
                        ),
                      ],
                    ),
                  ),
                ),
              ],
            ),
          ),
          const SizedBox(height: 16),
          Card(
            child: Padding(
              padding: const EdgeInsets.all(16),
              child: Column(
                crossAxisAlignment: CrossAxisAlignment.start,
                children: [
                  Text(
                    'Appearance',
                    style: theme.textTheme.titleMedium?.copyWith(
                      fontWeight: FontWeight.w600,
                    ),
                  ),
                  const SizedBox(height: 10),
                  Wrap(
                    spacing: 8,
                    runSpacing: 8,
                    children: [
                      ChoiceChip(
                        label: const Text('Obsidian Dark'),
                        selected: controller.themeMode == ThemeMode.dark,
                        onSelected: (_) =>
                            controller.setThemeMode(ThemeMode.dark),
                      ),
                      ChoiceChip(
                        label: const Text('Follow System'),
                        selected: controller.themeMode == ThemeMode.system,
                        onSelected: (_) =>
                            controller.setThemeMode(ThemeMode.system),
                      ),
                      ChoiceChip(
                        label: const Text('Light'),
                        selected: controller.themeMode == ThemeMode.light,
                        onSelected: (_) =>
                            controller.setThemeMode(ThemeMode.light),
                      ),
                    ],
                  ),
                ],
              ),
            ),
          ),
          const SizedBox(height: 16),
          Card(
            child: Padding(
              padding: const EdgeInsets.all(16),
              child: Column(
                crossAxisAlignment: CrossAxisAlignment.start,
                children: [
                  Text(
                    'Permission Status',
                    style: theme.textTheme.titleMedium?.copyWith(
                      fontWeight: FontWeight.w600,
                    ),
                  ),
                  const SizedBox(height: 10),
                  if (perms == null)
                    Text(
                      'Permission summary unavailable.',
                      style: theme.textTheme.bodyMedium?.copyWith(
                        color: colorScheme.onSurfaceVariant,
                      ),
                    )
                  else ...[
                    _PermissionRow(
                      label: 'Installed apps visibility (Query All Packages)',
                      granted: perms.queryAllPackagesGranted,
                    ),
                    _PermissionRow(
                      label: 'Notifications',
                      granted: perms.notificationsGranted,
                    ),
                    _PermissionRow(
                      label: 'Usage access',
                      granted: perms.usageAccessGranted,
                    ),
                    _PermissionRow(
                      label: 'All-files access',
                      granted: perms.allFilesAccessGranted,
                    ),
                  ],
                ],
              ),
            ),
          ),
          const SizedBox(height: 16),
          Card(
            child: Padding(
              padding: const EdgeInsets.all(16),
              child: Column(
                crossAxisAlignment: CrossAxisAlignment.start,
                children: [
                  Text(
                    'Legacy trusted apps',
                    style: theme.textTheme.titleMedium?.copyWith(
                      fontWeight: FontWeight.w600,
                    ),
                  ),
                  const SizedBox(height: 10),
                  if (controller.trustedApps.isEmpty)
                    Text(
                      'No legacy trusted apps.',
                      style: theme.textTheme.bodyMedium?.copyWith(
                        color: colorScheme.onSurfaceVariant,
                      ),
                    )
                  else
                    for (final app in controller.trustedApps)
                      ListTile(
                        contentPadding: EdgeInsets.zero,
                        title: Text(app.label),
                        subtitle: Text(app.packageName),
                        trailing: Semantics(
                          button: true,
                          label: 'Untrust ${app.label}',
                          child: TextButton(
                            onPressed: () =>
                                controller.untrustApp(app.packageName),
                            child: const Text('Untrust'),
                          ),
                        ),
                      ),
                  const Divider(height: 24),
                  Text(
                    'Acknowledged findings',
                    style: theme.textTheme.titleMedium?.copyWith(
                      fontWeight: FontWeight.w600,
                    ),
                  ),
                  const SizedBox(height: 8),
                  if (acknowledgedFindings.isEmpty)
                    Text(
                      'No acknowledged findings.',
                      style: theme.textTheme.bodyMedium?.copyWith(
                        color: colorScheme.onSurfaceVariant,
                      ),
                    )
                  else
                    for (final finding in acknowledgedFindings)
                      ListTile(
                        contentPadding: EdgeInsets.zero,
                        title: Text(finding.title),
                        subtitle: Text(finding.target),
                        trailing: Semantics(
                          button: true,
                          label: 'Undo acknowledgement for ${finding.title}',
                          child: TextButton(
                            onPressed: () =>
                                controller.unacknowledgeFinding(finding.id),
                            child: const Text('Unacknowledge'),
                          ),
                        ),
                      ),
                ],
              ),
            ),
          ),
          const SizedBox(height: 16),
          Card(
            child: Column(
              children: [
                ListTile(
                  leading: const Icon(Icons.history),
                  title: const Text('Scan history'),
                  trailing: const Icon(Icons.chevron_right),
                  onTap: () => Navigator.of(context).push(
                    MaterialPageRoute<void>(
                      builder: (_) => Scaffold(
                        appBar: AppBar(
                          title: const Text('Scan History'),
                          actions: [
                            if (onQuickLeave != null)
                              Semantics(
                                button: true,
                                label: 'Quick Leave',
                                child: IconButton(
                                  onPressed: onQuickLeave,
                                  tooltip: 'Quick Leave',
                                  icon: const Icon(Icons.exit_to_app_rounded),
                                ),
                              ),
                          ],
                        ),
                        body: HistoryScreen(
                          controller: controller,
                          onQuickLeave: onQuickLeave,
                        ),
                      ),
                    ),
                  ),
                ),
                const Divider(height: 1),
                Semantics(
                  button: true,
                  label: 'View Privacy Policy',
                  child: ListTile(
                    leading: const Icon(Icons.privacy_tip_outlined),
                    title: const Text('Privacy Policy'),
                    subtitle: const Text('Local-first design & data handling'),
                    trailing: const Icon(Icons.chevron_right_rounded),
                    onTap: () => _showPrivacyPolicy(context),
                  ),
                ),
                const Divider(height: 1),
                Semantics(
                  button: true,
                  label: 'Clear Live Watch history',
                  child: ListTile(
                    leading: const Icon(Icons.history_toggle_off_rounded),
                    title: const Text('Clear Live Watch history'),
                    subtitle: const Text(
                      'Erases locally stored Live Watch activity and traffic summaries.',
                    ),
                    onTap: () => _confirmDeleteWatchHistory(context),
                  ),
                ),
                const Divider(height: 1),
                Semantics(
                  button: true,
                  label: 'Delete all app data',
                  child: ListTile(
                    leading: Icon(
                      Icons.delete_forever_outlined,
                      color: colorScheme.error,
                    ),
                    title: Text(
                      'Delete all app data',
                      style: TextStyle(
                        color: colorScheme.error,
                        fontWeight: FontWeight.w600,
                      ),
                    ),
                    subtitle: const Text(
                      'Removes scan history, findings, and trusted app records stored by We-Secure.',
                    ),
                    onTap: () => _confirmDeleteAllData(context),
                  ),
                ),
              ],
            ),
          ),
          const SizedBox(height: 16),
          Card(
            child: Padding(
              padding: const EdgeInsets.all(16),
              child: Column(
                crossAxisAlignment: CrossAxisAlignment.start,
                children: [
                  Text(
                    'Scope & Limitations',
                    style: theme.textTheme.titleMedium?.copyWith(
                      fontWeight: FontWeight.w600,
                    ),
                  ),
                  const SizedBox(height: 8),
                  Text(
                    'We-Secure audits app permissions and observable device signals locally. It cannot detect all malware or system-level threats, does not inspect personal file contents, and marks unavailable OS checks as Not checked.',
                    style: theme.textTheme.bodyMedium?.copyWith(
                      color: colorScheme.onSurfaceVariant,
                    ),
                  ),
                  const SizedBox(height: 8),
                  Align(
                    alignment: Alignment.centerLeft,
                    child: TextButton(
                      onPressed: () => _showPrivacyPolicy(context),
                      child: const Text('View Privacy Policy'),
                    ),
                  ),
                ],
              ),
            ),
          ),
          const SizedBox(height: 16),
          Card(
            child: Padding(
              padding: const EdgeInsets.all(16),
              child: Column(
                crossAxisAlignment: CrossAxisAlignment.start,
                children: [
                  Text(
                    'App updates',
                    style: theme.textTheme.titleMedium?.copyWith(
                      fontWeight: FontWeight.w600,
                    ),
                  ),
                  const SizedBox(height: 8),
                  Text(
                    'Current version: ${updateInfo?.currentVersion ?? 'Unknown'}',
                    style: theme.textTheme.bodyMedium,
                  ),
                  const SizedBox(height: 4),
                  Text(
                    _updateStatusText(updateInfo),
                    style: theme.textTheme.bodyMedium?.copyWith(
                      color: updateInfo?.updateAvailable == true
                          ? colorScheme.primary
                          : colorScheme.onSurfaceVariant,
                      fontWeight: updateInfo?.updateAvailable == true
                          ? FontWeight.w600
                          : null,
                    ),
                  ),
                  if (isInstallingUpdate) ...[
                    const SizedBox(height: 12),
                    ClipRRect(
                      borderRadius: BorderRadius.circular(6),
                      child: LinearProgressIndicator(
                        value: (updateProgress?.progress ?? 0.0) > 0
                            ? (updateProgress!.progress).clamp(0.0, 1.0)
                            : null,
                        minHeight: 8,
                      ),
                    ),
                    const SizedBox(height: 6),
                    Text(
                      updateProgress?.message.isNotEmpty == true
                          ? updateProgress!.message
                          : 'Downloading and verifying update...',
                      style: theme.textTheme.bodySmall,
                    ),
                  ],
                  const SizedBox(height: 12),
                  Wrap(
                    spacing: 12,
                    runSpacing: 8,
                    children: [
                      FilledButton.tonalIcon(
                        onPressed: isCheckingForUpdate || isInstallingUpdate
                            ? null
                            : () => controller.checkForUpdate(force: true),
                        icon: isCheckingForUpdate
                            ? const SizedBox(
                                width: 16,
                                height: 16,
                                child: CircularProgressIndicator(
                                  strokeWidth: 2,
                                ),
                              )
                            : const Icon(Icons.refresh_rounded),
                        label: const Text('Check for updates'),
                      ),
                      if (updateInfo?.updateAvailable == true) ...[
                        if (isInstallingUpdate)
                          OutlinedButton(
                            onPressed: controller.cancelOneTapUpdate,
                            child: const Text('Cancel'),
                          )
                        else if (updateProgress?.needsInstallPermission == true)
                          FilledButton(
                            onPressed:
                                controller.openInstallUnknownAppsSettings,
                            child: const Text('Allow installs'),
                          )
                        else
                          FilledButton(
                            onPressed: controller.startOneTapUpdate,
                            child: const Text('Update & Install'),
                          ),
                        if (updateInfo?.releaseUrl != null &&
                            updateInfo!.releaseUrl!.isNotEmpty)
                          TextButton(
                            onPressed: controller.openUpdateReleasePage,
                            child: const Text('Release page'),
                          ),
                      ],
                    ],
                  ),
                ],
              ),
            ),
          ),
        ],
      ),
    );
  }

  String _updateStatusText(AppUpdateInfo? updateInfo) {
    if (updateInfo == null) {
      return 'Not checked yet.';
    }
    final error = updateInfo.error;
    if (error != null && error.isNotEmpty) {
      final lower = error.toLowerCase();
      if (lower.contains('rate') ||
          lower.contains('403') ||
          lower.contains('429')) {
        return 'Update check rate limited by GitHub. Please wait and try again later.';
      }
      return 'Could not check for updates. Check your connection and tap "Check for updates" to retry.';
    }
    if (updateInfo.updateAvailable) {
      return 'Update available: ${updateInfo.latestVersion ?? 'New release'}';
    }
    return 'You are on the latest version';
  }

  Future<void> _confirmDeleteWatchHistory(BuildContext context) async {
    final confirmed = await showDialog<bool>(
      context: context,
      builder: (ctx) => AlertDialog(
        title: const Text('Clear Live Watch history?'),
        content: const Text(
          'This will erase locally stored Live Watch activity, hardware, and traffic summaries. Scan history and findings are kept.',
        ),
        actions: [
          TextButton(
            onPressed: () => Navigator.of(ctx).pop(false),
            child: const Text('Cancel'),
          ),
          FilledButton(
            onPressed: () => Navigator.of(ctx).pop(true),
            child: const Text('Clear'),
          ),
        ],
      ),
    );

    if (confirmed == true) {
      await controller.deleteWatchHistory();
      if (context.mounted) {
        ScaffoldMessenger.of(context).showSnackBar(
          const SnackBar(content: Text('Live Watch history cleared.')),
        );
      }
    }
  }

  Future<void> _confirmDeleteAllData(BuildContext context) async {
    final confirmed = await showDialog<bool>(
      context: context,
      builder: (ctx) => AlertDialog(
        title: const Text('Delete all app data?'),
        content: const Text(
          'This will permanently erase all scan history, findings, and trusted apps stored by We-Secure on this device. This action cannot be undone.',
        ),
        actions: [
          TextButton(
            onPressed: () => Navigator.of(ctx).pop(false),
            child: const Text('Cancel'),
          ),
          FilledButton(
            onPressed: () => Navigator.of(ctx).pop(true),
            child: const Text('Delete'),
          ),
        ],
      ),
    );

    if (confirmed == true) {
      await controller.deleteAllData();
      if (context.mounted) {
        ScaffoldMessenger.of(context).showSnackBar(
          const SnackBar(content: Text('All We-Secure app data deleted.')),
        );
      }
    }
  }

  Future<void> _showPrivacyPolicy(BuildContext context) async {
    await showDialog<void>(
      context: context,
      builder: (ctx) => AlertDialog(
        title: const Text('We-Secure Privacy Policy'),
        content: const SingleChildScrollView(
          child: Text(
            'We-Secure performs device audits locally on your phone.\n\n'
            '• No personal files, messages, photos, or browsing history are uploaded.\n'
            '• Scan history, findings, and acknowledgement records are stored locally in an on-device SQLite database.\n'
            '• When checking for updates, We-Secure contacts GitHub Releases (api.github.com and github.com) to check for newer signed APK releases and verify checksums. No scan results or device identifiers are sent.\n'
            '• You can configure history retention or erase all stored We-Secure data at any time using "Delete all app data".\n\n'
            'Important limitation: We-Secure cannot block exploits or guarantee catching all spyware.',
          ),
        ),
        actions: [
          TextButton(
            onPressed: () => Navigator.of(ctx).pop(),
            child: const Text('Close'),
          ),
        ],
      ),
    );
  }
}

class _PermissionRow extends StatelessWidget {
  const _PermissionRow({required this.label, required this.granted});

  final String label;
  final bool granted;

  @override
  Widget build(BuildContext context) {
    final colorScheme = Theme.of(context).colorScheme;
    final semantic = WeSecureSemanticColors.of(context);
    final color = granted ? semantic.healthy : colorScheme.onSurfaceVariant;

    return Padding(
      padding: const EdgeInsets.only(bottom: 8),
      child: Row(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          Padding(
            padding: const EdgeInsets.only(top: 2),
            child: Icon(
              granted ? Icons.check_circle_outline : Icons.cancel_outlined,
              size: 18,
              color: color,
            ),
          ),
          const SizedBox(width: 8),
          Expanded(flex: 2, child: Text(label)),
          const SizedBox(width: 8),
          Flexible(
            child: Text(
              granted ? 'Granted' : 'Not granted',
              textAlign: TextAlign.end,
              style: TextStyle(
                color: color,
                fontWeight: FontWeight.w600,
                fontSize: 12,
              ),
            ),
          ),
        ],
      ),
    );
  }
}
