import 'dart:math' as math;

import 'package:material_ui/material_ui.dart';

/// Crisp resolution-independent Sentinel Aperture brand mark for We-Secure.
class WeSecureBrandMark extends StatelessWidget {
  const WeSecureBrandMark({super.key, this.size = 56});

  final double size;

  @override
  Widget build(BuildContext context) {
    return Semantics(
      label: 'We-Secure shield mark',
      image: true,
      child: SizedBox.square(
        dimension: size,
        child: CustomPaint(painter: _BrandMarkPainter()),
      ),
    );
  }
}

class _BrandMarkPainter extends CustomPainter {
  @override
  void paint(Canvas canvas, Size size) {
    final scale = size.width / 108;
    canvas.save();
    canvas.scale(scale);

    // Matte obsidian rounded tile (#141418 -> #070709)
    final tile = RRect.fromRectAndRadius(
      const Rect.fromLTWH(2, 2, 104, 104),
      const Radius.circular(27),
    );
    canvas.drawRRect(
      tile,
      Paint()
        ..shader = const LinearGradient(
          begin: Alignment.topLeft,
          end: Alignment.bottomRight,
          colors: [Color(0xFF141418), Color(0xFF070709)],
        ).createShader(const Rect.fromLTWH(0, 0, 108, 108)),
    );

    // Subtle hairline border so the obsidian tile separates cleanly on dark AppBars
    canvas.drawRRect(
      tile,
      Paint()
        ..style = PaintingStyle.stroke
        ..strokeWidth = 1.2
        ..color = Color.alphaBlend(
          const Color(0xFFFBBF24).withValues(alpha: 0.28),
          const Color(0xFF2E2E3A),
        ),
    );

    const center = Offset(54, 54);
    const hexRadius = 32.5;
    final hexagon = Path();
    for (var i = 0; i < 6; i++) {
      final angle = (math.pi / 3.0) * i - (math.pi / 2.0);
      final pt = Offset(
        center.dx + hexRadius * math.cos(angle),
        center.dy + hexRadius * math.sin(angle),
      );
      if (i == 0) {
        hexagon.moveTo(pt.dx, pt.dy);
      } else {
        hexagon.lineTo(pt.dx, pt.dy);
      }
    }
    hexagon.close();

    final goldGradient = const LinearGradient(
      begin: Alignment.topLeft,
      end: Alignment.bottomRight,
      colors: [Color(0xFFFBBF24), Color(0xFFD97706)],
    ).createShader(const Rect.fromLTWH(20, 20, 68, 68));

    // Amber-gold sentinel hexagon frame
    canvas.drawPath(
      hexagon,
      Paint()
        ..style = PaintingStyle.stroke
        ..strokeWidth = 4.2
        ..strokeJoin = StrokeJoin.round
        ..shader = goldGradient,
    );

    // Crisp titanium-white optical aperture ring
    canvas.drawCircle(
      center,
      16.8,
      Paint()
        ..style = PaintingStyle.stroke
        ..strokeWidth = 4.2
        ..color = const Color(0xFFFFFFFF),
    );

    // Warm amber-gold center iris
    canvas.drawCircle(center, 6.8, Paint()..shader = goldGradient);

    canvas.restore();
  }

  @override
  bool shouldRepaint(covariant _BrandMarkPainter oldDelegate) => false;
}
