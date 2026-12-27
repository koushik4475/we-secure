import 'package:material_ui/material_ui.dart';

/// A crisp, resolution-independent shield mark shared by the onboarding UI.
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
          colors: [Color(0xFF173452), Color(0xFF071321)],
        ).createShader(const Rect.fromLTWH(0, 0, 108, 108)),
    );

    final shield = Path()
      ..moveTo(54, 13)
      ..cubicTo(66, 20, 76, 23, 86, 25)
      ..lineTo(86, 49)
      ..cubicTo(86, 68, 73, 84, 54, 95)
      ..cubicTo(35, 84, 22, 68, 22, 49)
      ..lineTo(22, 25)
      ..cubicTo(32, 23, 42, 20, 54, 13)
      ..close();
    canvas.drawPath(
      shield,
      Paint()
        ..shader = const LinearGradient(
          begin: Alignment.topLeft,
          end: Alignment.bottomRight,
          colors: [Color(0xFF214B69), Color(0xFF102039)],
        ).createShader(const Rect.fromLTWH(20, 13, 68, 82)),
    );
    canvas.drawPath(
      shield,
      Paint()
        ..style = PaintingStyle.stroke
        ..strokeWidth = 3.5
        ..strokeJoin = StrokeJoin.round
        ..color = const Color(0xFF42E7F5),
    );

    final signal = Path()
      ..moveTo(35, 53)
      ..lineTo(46, 65)
      ..lineTo(54, 46)
      ..lineTo(63, 65)
      ..lineTo(74, 53);
    canvas.drawPath(
      signal,
      Paint()
        ..style = PaintingStyle.stroke
        ..strokeWidth = 5.5
        ..strokeCap = StrokeCap.round
        ..strokeJoin = StrokeJoin.round
        ..color = const Color(0xFFC4FF63),
    );
    canvas.drawCircle(const Offset(54, 34), 2.5, Paint()..color = const Color(0xFF42E7F5));
    canvas.drawCircle(const Offset(77, 45), 2, Paint()..color = const Color(0xFFC4FF63));
    canvas.restore();
  }

  @override
  bool shouldRepaint(covariant _BrandMarkPainter oldDelegate) => false;
}
