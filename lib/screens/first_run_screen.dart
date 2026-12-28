import 'package:material_ui/material_ui.dart';

import '../bridge/we_secure_api.g.dart';
import '../state/we_secure_controller.dart';

class FirstRunScreen extends StatelessWidget {
  const FirstRunScreen({super.key, required this.controller});

  final WeSecureController controller;

  @override
  Widget build(BuildContext context) {
    final theme = Theme.of(context);
    final colorScheme = theme.colorScheme;

    return Scaffold(
      body: SafeArea(
        child: SingleChildScrollView(
          padding: const EdgeInsets.all(24),
          child: Column(
            crossAxisAlignment: CrossAxisAlignment.stretch,
            children: [
              const SizedBox(height: 12),
              Row(
                children: [
                  Container(
                    padding: const EdgeInsets.all(14),
                    decoration: BoxDecoration(
                      color: colorScheme.primaryContainer,
                      borderRadius: BorderRadius.circular(16),
                    ),
                    child: Icon(
                      Icons.verified_user_outlined,
                      size: 32,
                      color: colorScheme.onPrimaryContainer,
                    ),
                  ),
                  const SizedBox(width: 16),
                  Expanded(
                    child: Column(
                      crossAxisAlignment: CrossAxisAlignment.start,
                      children: [
                        Text(
                          'We-Secure',
                          style: theme.textTheme.headlineSmall?.copyWith(
                            fontWeight: FontWeight.bold,
                          ),
                        ),
                        const SizedBox(height: 4),
                        Text(
                          'On-device privacy & spyware audit',
                          style: theme.textTheme.bodyMedium?.copyWith(
                            color: colorScheme.onSurfaceVariant,
                          ),
                        ),
                      ],
                    ),
                  ),
                ],
              ),
              const SizedBox(height: 28),
              Card(
                child: Padding(
                  padding: const EdgeInsets.all(18),
                  child: Column(
                    crossAxisAlignment: CrossAxisAlignment.start,
                    children: [
                      Row(
                        children: [
                          Icon(
                            Icons.check_circle_outline_rounded,
                            color: colorScheme.primary,
                          ),
                          const SizedBox(width: 10),
                          Expanded(
                            child: Text(
                              'What We-Secure checks',
                              style: theme.textTheme.titleMedium?.copyWith(
                                fontWeight: FontWeight.w600,
                              ),
                            ),
                          ),
                        ],
                      ),
                      const SizedBox(height: 12),
                      const _BulletLine(
                        text:
                            'Installed apps and their install source (store vs. sideloaded/unknown source).',
                      ),
                      const _BulletLine(
                        text:
                            'Special accesses such as Accessibility, Notification access, Device Admin, Screen Overlay, and All-Files access.',
                      ),
                      const _BulletLine(
                        text:
                            'Sensitive permissions including Camera, Microphone, Location, Media/Files, and SMS.',
                      ),
                      const _BulletLine(
                        text:
                            'Device security settings, checked locally and stored in an on-device SQLite database.',
                      ),
                      const _BulletLine(
                        text:
                            'Optional app update checks against GitHub Releases (never uploading scan results or personal files).',
                      ),
                    ],
                  ),
                ),
              ),
              const SizedBox(height: 16),
              Card(
                color: colorScheme.errorContainer.withValues(alpha: 0.35),
                child: Padding(
                  padding: const EdgeInsets.all(18),
                  child: Column(
                    crossAxisAlignment: CrossAxisAlignment.start,
                    children: [
                      Row(
                        children: [
                          Icon(
                            Icons.info_outline_rounded,
                            color: colorScheme.error,
                          ),
                          const SizedBox(width: 10),
                          Expanded(
                            child: Text(
                              'What We-Secure cannot do',
                              style: theme.textTheme.titleMedium?.copyWith(
                                fontWeight: FontWeight.w600,
                              ),
                            ),
                          ),
                        ],
                      ),
                      const SizedBox(height: 12),
                      const _BulletLine(
                        text:
                            'We-Secure cannot block attacks or exploits, and it cannot catch all spyware (such as hidden system-level or unknown threats).',
                      ),
                      const _BulletLine(
                        text:
                            'Malware hash scanning and live sensor watching are not included in this build yet.',
                      ),
                      const _BulletLine(
                        text:
                            'If a check cannot run due to missing access, it will be shown as "Not checked" rather than passed.',
                      ),
                    ],
                  ),
                ),
              ),
              const SizedBox(height: 24),
              Text(
                'A Quick Scan runs entirely on your device and needs no special permissions. Audit data stays in local SQLite storage until it expires or you delete it.',
                style: theme.textTheme.bodyMedium?.copyWith(
                  color: colorScheme.onSurfaceVariant,
                ),
              ),
              const SizedBox(height: 16),
              Semantics(
                button: true,
                label: 'Start Quick Scan using no special access',
                child: FilledButton.icon(
                  onPressed: () async {
                    await controller.acknowledgeFirstRun();
                    await controller.startScan(ScanType.quick);
                  },
                  icon: const Icon(Icons.play_arrow_rounded),
                  label: const Text('Start Quick Scan'),
                ),
              ),
              const SizedBox(height: 10),
              Semantics(
                button: true,
                label: 'Continue without scanning yet',
                child: TextButton(
                  onPressed: () async {
                    await controller.acknowledgeFirstRun();
                  },
                  child: const Text('Continue to Home'),
                ),
              ),
            ],
          ),
        ),
      ),
    );
  }
}

class _BulletLine extends StatelessWidget {
  const _BulletLine({required this.text});

  final String text;

  @override
  Widget build(BuildContext context) {
    return Padding(
      padding: const EdgeInsets.only(bottom: 8),
      child: Row(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          const Text('•  '),
          Expanded(
            child: Text(text, style: Theme.of(context).textTheme.bodyMedium),
          ),
        ],
      ),
    );
  }
}
