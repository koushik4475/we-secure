import 'package:flutter/services.dart';
import 'package:material_ui/material_ui.dart';

import 'screens/apps_screen.dart';
import 'screens/alerts_screen.dart';
import 'screens/first_run_screen.dart';
import 'screens/home_screen.dart';
import 'screens/live_watch_screen.dart';
import 'screens/privacy_screen.dart';
import 'screens/results_screen.dart';
import 'screens/scan_progress_screen.dart';
import 'screens/settings_screen.dart';
import 'state/we_secure_controller.dart';
import 'theme/app_theme.dart';
import 'widgets/we_secure_brand_mark.dart';

void main() {
  WidgetsFlutterBinding.ensureInitialized();
  runApp(const WeSecureApp());
}

class WeSecureApp extends StatefulWidget {
  const WeSecureApp({super.key, this.controller});

  final WeSecureController? controller;

  @override
  State<WeSecureApp> createState() => _WeSecureAppState();
}

class _WeSecureAppState extends State<WeSecureApp> {
  late final WeSecureController _controller;
  late final bool _ownsController;

  @override
  void initState() {
    super.initState();
    _ownsController = widget.controller == null;
    _controller = widget.controller ?? WeSecureController();
    _controller.loadAll();
  }

  @override
  void dispose() {
    if (_ownsController) {
      _controller.dispose();
    }
    super.dispose();
  }

  @override
  Widget build(BuildContext context) {
    return AnimatedBuilder(
      animation: _controller,
      builder: (context, _) {
        final themeMode = _controller.themeMode;
        final platformBrightness = MediaQuery.platformBrightnessOf(context);
        final isDark = switch (themeMode) {
          ThemeMode.dark => true,
          ThemeMode.light => false,
          ThemeMode.system => platformBrightness == Brightness.dark,
        };
        final overlayStyle = (isDark
                ? SystemUiOverlayStyle.light
                : SystemUiOverlayStyle.dark)
            .copyWith(
          statusBarColor: Colors.transparent,
          systemNavigationBarColor:
              isDark ? const Color(0xFF121218) : const Color(0xFFFFFFFF),
          systemNavigationBarIconBrightness:
              isDark ? Brightness.light : Brightness.dark,
        );

        return AnnotatedRegion<SystemUiOverlayStyle>(
          value: overlayStyle,
          child: MaterialApp(
            restorationScopeId: 'we_secure',
            title: 'We-Secure',
            theme: AppTheme.light(),
            darkTheme: AppTheme.dark(),
            themeMode: themeMode,
            home: _buildHome(),
          ),
        );
      },
    );
  }

  Widget _buildHome() {
    if (_controller.isLoading && !_controller.acknowledgedFirstRun) {
      return const Scaffold(
        body: Center(child: CircularProgressIndicator()),
      );
    }

    if (!_controller.acknowledgedFirstRun) {
      if (_controller.errorMessage != null) {
        return Scaffold(
          body: SafeArea(
            child: Center(
              child: SingleChildScrollView(
                padding: const EdgeInsets.all(24),
                child: Column(
                  mainAxisSize: MainAxisSize.min,
                  children: [
                    const Text(
                      'Could not load your security data. Unlock your phone and try again.',
                      textAlign: TextAlign.center,
                    ),
                    const SizedBox(height: 16),
                    FilledButton(
                      onPressed: _controller.loadAll,
                      child: const Text('Try again'),
                    ),
                  ],
                ),
              ),
            ),
          ),
        );
      }
      return FirstRunScreen(controller: _controller);
    }

    if (_controller.isScanning) {
      return ScanProgressScreen(controller: _controller);
    }

    return MainShell(controller: _controller);
  }
}

class MainShell extends StatefulWidget {
  const MainShell({super.key, required this.controller});

  final WeSecureController controller;

  @override
  State<MainShell> createState() => _MainShellState();
}

class _MainShellState extends State<MainShell> with RestorationMixin {
  final RestorableInt _selectedIndex = RestorableInt(0);
  bool _routeDispatchScheduled = false;

  @override
  String get restorationId => 'main_shell';

  @override
  void initState() {
    super.initState();
    widget.controller.addListener(_onControllerChanged);
    _schedulePendingRouteCheck();
  }

  @override
  void didUpdateWidget(covariant MainShell oldWidget) {
    super.didUpdateWidget(oldWidget);
    if (oldWidget.controller != widget.controller) {
      oldWidget.controller.removeListener(_onControllerChanged);
      widget.controller.addListener(_onControllerChanged);
    }
    _schedulePendingRouteCheck();
  }

  @override
  void restoreState(RestorationBucket? oldBucket, bool initialRestore) {
    registerForRestoration(_selectedIndex, 'selected_tab');
  }

  @override
  void dispose() {
    widget.controller.removeListener(_onControllerChanged);
    _selectedIndex.dispose();
    super.dispose();
  }

  void _onControllerChanged() {
    _schedulePendingRouteCheck();
  }

  void _schedulePendingRouteCheck() {
    if (_routeDispatchScheduled || widget.controller.pendingRoute == null) {
      return;
    }
    _routeDispatchScheduled = true;
    WidgetsBinding.instance.addPostFrameCallback((_) {
      _routeDispatchScheduled = false;
      if (!mounted) return;
      final route = widget.controller.pendingRoute;
      if (route == null) return;
      widget.controller.clearPendingRoute();
      if (route == 'alerts') {
        setState(() => _selectedIndex.value = 3);
      } else if (route == 'live_watch') {
        _openLiveWatch();
      }
    });
  }

  void _quickLeave() {
    Navigator.of(context).popUntil((route) => route.isFirst);
    setState(() => _selectedIndex.value = 0);
  }

  void _openLiveWatch() {
    Navigator.of(context).push(
      MaterialPageRoute<void>(
        builder: (_) => LiveWatchScreen(
          controller: widget.controller,
          onQuickLeave: _quickLeave,
        ),
      ),
    );
  }

  static const _titles = [
    'We-Secure',
    'Privacy',
    'Audited Apps',
    'Alerts',
    'Settings',
  ];

  @override
  Widget build(BuildContext context) {
    final pages = [
      HomeScreen(
        controller: widget.controller,
        onOpenLiveWatch: _openLiveWatch,
        onOpenResults: () => Navigator.of(context).push(
          MaterialPageRoute<void>(
            builder: (_) => Scaffold(
              appBar: AppBar(
                title: const Text('Results'),
                actions: [
                  IconButton(
                    onPressed: _quickLeave,
                    tooltip: 'Quick Leave',
                    icon: const Icon(Icons.exit_to_app_rounded),
                  ),
                ],
              ),
              body: ResultsScreen(controller: widget.controller),
            ),
          ),
        ),
      ),
      PrivacyScreen(
        controller: widget.controller,
        onOpenLiveWatch: _openLiveWatch,
      ),
      AppsScreen(controller: widget.controller),
      AlertsScreen(controller: widget.controller),
      SettingsScreen(
        controller: widget.controller,
        onQuickLeave: _quickLeave,
      ),
    ];

    return Scaffold(
      appBar: AppBar(
        title: Row(
          children: [
            const WeSecureBrandMark(size: 26),
            const SizedBox(width: 10),
            Expanded(
              child: Text(
                _titles[_selectedIndex.value],
                maxLines: 1,
                overflow: TextOverflow.ellipsis,
              ),
            ),
          ],
        ),
        actions: [
          Semantics(
            button: true,
            label: 'Quick Leave',
            child: IconButton(
              onPressed: _quickLeave,
              tooltip: 'Quick Leave',
              icon: const Icon(Icons.exit_to_app_rounded),
            ),
          ),
        ],
      ),
      body: Column(
        children: [
          if (widget.controller.screenCaptureNotice != null)
            MaterialBanner(
              backgroundColor: Theme.of(context).colorScheme.surfaceContainerHigh,
              dividerColor: Theme.of(context).colorScheme.outlineVariant,
              leading: Icon(
                Icons.screenshot_monitor_outlined,
                color: Theme.of(context).colorScheme.error,
              ),
              content: Text(widget.controller.screenCaptureNotice!),
              actions: [
                TextButton(
                  onPressed: widget.controller.dismissScreenCaptureNotice,
                  child: const Text('Dismiss'),
                ),
              ],
            ),
          if (widget.controller.errorMessage != null)
            MaterialBanner(
              backgroundColor: Theme.of(context).colorScheme.surfaceContainerHigh,
              dividerColor: Theme.of(context).colorScheme.outlineVariant,
              content: Text(widget.controller.errorMessage!),
              actions: [
                TextButton(
                  onPressed: widget.controller.clearError,
                  child: const Text('Dismiss'),
                ),
              ],
            ),
          Expanded(child: pages[_selectedIndex.value]),
        ],
      ),
      bottomNavigationBar: NavigationBar(
        selectedIndex: _selectedIndex.value,
        onDestinationSelected: (index) {
          setState(() => _selectedIndex.value = index);
        },
        destinations: const [
          NavigationDestination(
            icon: Icon(Icons.home_outlined),
            selectedIcon: Icon(Icons.home_rounded),
            label: 'Home',
          ),
          NavigationDestination(
            icon: Icon(Icons.privacy_tip_outlined),
            selectedIcon: Icon(Icons.privacy_tip_rounded),
            label: 'Privacy',
          ),
          NavigationDestination(
            icon: Icon(Icons.apps_outlined),
            selectedIcon: Icon(Icons.apps_rounded),
            label: 'Apps',
          ),
          NavigationDestination(
            icon: Icon(Icons.notifications_outlined),
            selectedIcon: Icon(Icons.notifications_rounded),
            label: 'Alerts',
          ),
          NavigationDestination(
            icon: Icon(Icons.settings_outlined),
            selectedIcon: Icon(Icons.settings_rounded),
            label: 'Settings',
          ),
        ],
      ),
    );
  }
}
