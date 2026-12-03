package app.farvater.vpn.ui.ios

import androidx.compose.ui.graphics.Color

object GlassTokens {
    const val SHEEN_DARK_ALPHA = 0.07f
    const val SHEEN_LIGHT_ALPHA = 0.28f
    const val SHEEN_END_FRACTION = 0.55f

    const val SHADOW_DARK_ALPHA = 0.5f
    const val SHADOW_LIGHT_ALPHA = 0.26f

    const val TINT_DARK_ALPHA = 0.5f
    const val TINT_LIGHT_ALPHA = 0.66f
    const val CONTROL_DARK_ALPHA = 0.13f
    const val CONTROL_LIGHT_ALPHA = 0.92f

    const val RIM_DARK_LEADING_ALPHA = 0.42f
    const val RIM_DARK_SECOND_ALPHA = 0.08f
    const val RIM_DARK_THIRD_ALPHA = 0.04f
    const val RIM_DARK_TRAILING_ALPHA = 0.24f
    const val RIM_LIGHT_SECOND_ALPHA = 0.55f
    const val RIM_LIGHT_THIRD_ALPHA = 0.05f
    const val RIM_LIGHT_TRAILING_ALPHA = 0.09f

    val RimDark: List<Color> = listOf(
        Color.White.copy(alpha = RIM_DARK_LEADING_ALPHA),
        Color.White.copy(alpha = RIM_DARK_SECOND_ALPHA),
        Color.White.copy(alpha = RIM_DARK_THIRD_ALPHA),
        Color.White.copy(alpha = RIM_DARK_TRAILING_ALPHA),
    )
    val RimLight: List<Color> = listOf(
        Color.White,
        Color.White.copy(alpha = RIM_LIGHT_SECOND_ALPHA),
        Color.Black.copy(alpha = RIM_LIGHT_THIRD_ALPHA),
        Color.Black.copy(alpha = RIM_LIGHT_TRAILING_ALPHA),
    )

    const val STROKE_WIDTH_DP = 1f
    const val MIN_DRAW_DIMENSION = 1f
}

object GlassShaderTokens {
    const val SOURCE = """
uniform shader content;
uniform float2 size;
uniform float2 origin;
uniform float radius;
uniform float height;
uniform float amount;

float box(float2 p, float2 h, float r) {
    float2 q = abs(p) - h + float2(r);
    return length(max(q, 0.0)) + min(max(q.x, q.y), 0.0) - r;
}

half4 main(float2 coord) {
    float2 h = size * 0.5;
    float2 p = coord - origin - h;
    float inner = -box(p, h, radius);
    if (inner <= 0.0 || inner >= height) {
        return content.eval(coord);
    }
    float dx = box(p + float2(1.0, 0.0), h, radius) - box(p - float2(1.0, 0.0), h, radius);
    float dy = box(p + float2(0.0, 1.0), h, radius) - box(p - float2(0.0, 1.0), h, radius);
    float2 n = float2(dx, dy);
    float len = length(n);
    if (len < 0.0001) {
        return content.eval(coord);
    }
    n = n / len;
    float t = 1.0 - inner / height;
    float k = 1.0 - sqrt(max(1.0 - t * t, 0.0));
    return content.eval(coord - n * k * amount);
}
"""
}
