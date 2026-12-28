import 'package:material_ui/material_ui.dart';

import '../bridge/we_secure_api.g.dart';
import '../state/we_secure_controller.dart';
import 'history_screen.dart';

class SettingsScreen extends StatelessWidget {
  const SettingsScreen({super.key, required this.controller});

  final WeSecureController controller;

  @override
  Widget build(BuildContext context) {
    final theme = Theme.of(context);
    final colorScheme = theme.colorScheme;
    final watch = controller.watchStatus;
    final perms = controller.permissionStatus;
    final updateInfo = controller.updateInfo;
    final isCheckingForUpdate = controller.isCheckingForUpdate;

    final hasBaseline = controller.latestCompletedScan != null;
    return ListView(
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
        if (watch != null)
          Card(
            child: Padding(
              padding: const EdgeInsets.all(16),
              child: Text(
                'Notifications: ${watch.canNotify == true ? 'available' : 'system alerts off or unverified'}. Last successful check: ${watch.lastSuccessMs == null ? 'none' : DateTime.fromMillisecondsSinceEpoch(watch.lastSuccessMs!).toLocal()}. ${watch.lastError == null ? '' : 'Last error: ${watch.lastError}'} In-app findings remain available.',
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
                      appBar: AppBar(title: const Text('Scan History')),
                      body: HistoryScreen(controller: controller),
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
                const SizedBox(height: 6),
                Text(
                  'We-Secure opens GitHub Releases but does not install updates. Verify app-release.apk with app-release.apk.sha256 before installing.',
                  style: theme.textTheme.bodySmall?.copyWith(
                    color: colorScheme.onSurfaceVariant,
                  ),
                ),
                const SizedBox(height: 12),
                Wrap(
                  spacing: 12,
                  runSpacing: 8,
                  children: [
                    FilledButton.tonalIcon(
                      onPressed: isCheckingForUpdate
                          ? null
                          : () => controller.checkForUpdate(force: true),
                      icon: isCheckingForUpdate
                          ? const SizedBox(
                              width: 16,
                              height: 16,
                              child: CircularProgressIndicator(strokeWidth: 2),
                            )
                          : const Icon(Icons.refresh_rounded),
                      label: const Text('Check for updates'),
                    ),
                    if (updateInfo?.updateAvailable == true)
                      FilledButton(
                        onPressed: controller.openUpdateReleasePage,
                        child: const Text('View Update'),
                      ),
                  ],
                ),
              ],
            ),
          ),
        ),
      ],
    );
  }

  String _updateStatusText(AppUpdateInfo? updateInfo) {
    if (updateInfo == null) {
      return 'Not checked yet.';
    }
    final error = updateInfo.error;
    if (error != null && error.isNotEmpty) {
      return 'Update check failed: $error';
    }
    if (updateInfo.updateAvailable) {
      return 'Update available: ${updateInfo.latestVersion ?? 'New release'}';
    }
    return 'You are on the latest version';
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
            '• Scan history, findings, and trusted app lists are stored only on your device.\n'
            '• No online lookup is performed in this version.\n'
            '• You can erase all stored We-Secure data at any time using "Delete all app data".\n\n'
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
    final color = granted ? colorScheme.primary : colorScheme.onSurfaceVariant;

    return Padding(
      padding: const EdgeInsets.only(bottom: 8),
      child: Row(
        children: [
          Icon(
            granted ? Icons.check_circle_outline : Icons.cancel_outlined,
            size: 18,
            color: color,
          ),
          const SizedBox(width: 8),
          Expanded(child: Text(label)),
          Text(
            granted ? 'Granted' : 'Not granted',
            style: TextStyle(
              color: color,
              fontWeight: FontWeight.w600,
              fontSize: 12,
            ),
          ),
        ],
      ),
    );
  }
}
