import 'package:material_ui/material_ui.dart';

import '../state/we_secure_controller.dart';

class SettingsScreen extends StatelessWidget {
  const SettingsScreen({
    super.key,
    required this.controller,
  });

  final WeSecureController controller;

  @override
  Widget build(BuildContext context) {
    final theme = Theme.of(context);
    final colorScheme = theme.colorScheme;
    final watch = controller.watchStatus;
    final perms = controller.permissionStatus;

    return ListView(
      padding: const EdgeInsets.all(16),
      children: [
        Card(
          child: Semantics(
            toggled: watch?.enabled ?? false,
            label: 'Live Watch switch',
            child: SwitchListTile(
              title: const Text('Live Watch'),
              subtitle: Text(
                watch?.statusText ?? 'Live Watch status unavailable.',
              ),
              value: watch?.enabled ?? false,
              onChanged: (watch?.supportedInBuild ?? false)
                  ? (value) => controller.setWatch(value)
                  : null,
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
                  'Trusted apps',
                  style: theme.textTheme.titleMedium?.copyWith(
                    fontWeight: FontWeight.w600,
                  ),
                ),
                const SizedBox(height: 10),
                if (controller.trustedApps.isEmpty)
                  Text(
                    'No trusted apps yet.',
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
                  leading: Icon(Icons.delete_forever_outlined,
                      color: colorScheme.error),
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
      ],
    );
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
  const _PermissionRow({
    required this.label,
    required this.granted,
  });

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
