package dev.sharknado55.serenitylauncher

import android.graphics.RuntimeShader
import android.graphics.Shader
import androidx.annotation.RequiresApi
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color

/** True where nothing lies between the glass and the wallpaper, so liquid glass can show it clearly. */
val LocalClear = staticCompositionLocalOf { false }

/**
 * Bends the wallpaper towards the edges of a pane, like thick glass with a round rim, splits its colours at the corners,
 * and lights the edge where it faces the light or turns away from it.
 * All panes share one shader: Android takes a copy of its numbers with every draw.
 *
 * The distance, bending, colour splitting and highlight formulas come from Backdrop by Kyant
 * (https://github.com/Kyant0/AndroidLiquidGlass), Copyright 2025 Kyant, Apache License 2.0, see assets/licences/backdrop-Apache-2.0.txt.
 * Changed for Serenity: one radius for all corners, drawn in screen space, and bending and highlight in one pass.
 */
@RequiresApi(33)
object Lens {
    /** What both shaders share: the numbers the user can set, and how a bent place gets its colour. */
    private const val GLASS = """
        uniform shader image;
        uniform float rim;
        uniform float amount;
        uniform float line;
        uniform float vivid;
        uniform float split;
        uniform float shine;
        uniform float4 tint;

        half3 rich(half3 c) {
            float grey = dot(c, half3(0.299, 0.587, 0.114));
            return mix(clamp(mix(half3(grey), c, vivid), 0.0, 1.0), half3(tint.rgb), tint.a);
        }

        /** [t] goes from 0 where the rim begins to 1 at the edge, [way] and [side] point outwards. */
        half4 bent(float2 p, float t, float inside, float2 way, float2 side, float corner) {
            float2 by = -(1.0 - sqrt(max(1.0 - t * t, 0.0))) * amount * way;
            float2 to = p + by;
            float2 apart = split * by * corner;

            half3 red = image.eval(to + apart).rgb;
            half3 orange = image.eval(to + apart * 0.667).rgb;
            half3 yellow = image.eval(to + apart * 0.333).rgb;
            half3 green = image.eval(to).rgb;
            half3 cyan = image.eval(to - apart * 0.333).rgb;
            half3 blue = image.eval(to - apart * 0.667).rgb;
            half3 purple = image.eval(to - apart).rgb;
            half3 o = half3(
                (red.r + orange.r + yellow.r) / 3.5 + purple.r / 7.0,
                orange.g / 7.0 + (yellow.g + green.g + cyan.g) / 3.5,
                (cyan.b + blue.b + purple.b) / 3.0);

            float facing = abs(dot(side, float2(0.5, 0.866)));
            float edge = 1.0 - smoothstep(line * 0.6, line * 1.6, inside);
            o = rich(o) + half3(shine * ((0.10 + 0.55 * facing) * edge + 0.07 * facing * t * t * t));
            return half4(min(o, half3(1.0)), 1.0);
        }
    """

    private class Glass(code: String) {
        val shader = RuntimeShader(GLASS + code)
        private var image: Shader? = null

        /** [least] is the shorter side. Small things have a thinner rim than large ones. */
        fun set(picture: Shader, least: Float, dp: Float, tint: Color) {
            if (image !== picture) { image = picture; shader.setInputShader("image", picture) }
            val store = calm.store
            val wide = 0.2f + store.rim / 62.5f
            shader.setFloatUniform("rim", minOf(30 * dp * wide, least * minOf(0.42f * wide, 0.49f)).coerceAtLeast(1f))
            shader.setFloatUniform("amount", minOf(72 * dp, least * 0.95f) * store.bend / 50f)
            shader.setFloatUniform("vivid", 1 + store.vivid / 100f)
            shader.setFloatUniform("split", store.split / 100f)
            shader.setFloatUniform("shine", store.shine / 50f)
            shader.setFloatUniform("line", dp)
            shader.setFloatUniform("tint", tint.red, tint.green, tint.blue, tint.alpha)
        }
    }

    private val pane = Glass(
        """
        uniform float2 at;
        uniform float2 size;
        uniform float corner;

        float away(float2 c, float2 mid) {
            float2 q = abs(c) - (mid - float2(corner));
            return length(max(q, 0.0)) - corner + min(max(q.x, q.y), 0.0);
        }

        float2 outwards(float2 c, float2 mid, float radius) {
            float2 q = abs(c) - (mid - float2(radius));
            if (q.x >= 0.0 || q.y >= 0.0) return sign(c) * normalize(max(q, 0.0) + 0.0001);
            float x = step(q.y, q.x);
            return sign(c) * float2(x, 1.0 - x);
        }

        half4 main(float2 p) {
            float2 mid = size * 0.5;
            float2 c = p - at - mid;
            float inside = -min(away(c, mid), 0.0);
            if (inside >= rim) return half4(rich(image.eval(p).rgb), 1.0);
            float2 side = outwards(c, mid, min(corner * 1.5, min(mid.x, mid.y)));
            float2 way = normalize(side + 0.35 * normalize(c + 0.001));
            return bent(p, 1.0 - inside / rim, inside, way, side, c.x * c.y / (mid.x * mid.y));
        }
        """,
    )

    /** For shapes that flow into each other: the distance to all of them together, soft where they meet. */
    private val melted = Glass(
        """
        uniform float4 box[$MOST];
        uniform float bow[$MOST];
        uniform float soft;

        float one(float2 p, float4 b, float r) {
            float2 q = abs(p - b.xy) - b.zw + r;
            return length(max(q, 0.0)) + min(max(q.x, q.y), 0.0) - r;
        }

        float away(float2 p) {
            float d = 100000.0;
            for (int i = 0; i < $MOST; i++) {
                float e = one(p, box[i], bow[i]);
                float near = max(soft - abs(d - e), 0.0) / soft;
                d = min(d, e) - near * near * soft * 0.25;
            }
            return d;
        }

        half4 main(float2 p) {
            float inside = -min(away(p), 0.0);
            if (inside >= rim) return half4(rich(image.eval(p).rgb), 1.0);
            float2 side = float2(away(p + float2(1.5, 0.0)) - away(p - float2(1.5, 0.0)), away(p + float2(0.0, 1.5)) - away(p - float2(0.0, 1.5)));
            side = side / max(length(side), 0.001);
            return bent(p, 1.0 - inside / rim, inside, side, side, 1.6 * side.x * side.y);
        }
        """,
    )

    /** [dp] is the size of one dp. */
    fun over(picture: Shader, x: Float, y: Float, w: Float, h: Float, corner: Float, dp: Float, tint: Color = Color.Transparent): Shader {
        pane.set(picture, minOf(w, h), dp, tint)
        pane.shader.setFloatUniform("at", x, y)
        pane.shader.setFloatUniform("size", w, h)
        pane.shader.setFloatUniform("corner", corner)
        return pane.shader
    }

    /** One lens over several [blobs], up to [MOST] of them. */
    fun over(picture: Shader, blobs: List<Blob>, dp: Float): Shader {
        melted.set(picture, blobs.maxOf { it.area.minDimension }, dp, Color.Transparent)
        val box = FloatArray(MOST * 4) { if (it % 4 < 2) -90_000f else 0f }
        val bow = FloatArray(MOST)
        blobs.take(MOST).forEachIndexed { i, blob ->
            box[i * 4] = blob.area.center.x
            box[i * 4 + 1] = blob.area.center.y
            box[i * 4 + 2] = blob.area.width / 2
            box[i * 4 + 3] = blob.area.height / 2
            bow[i] = blob.corner.coerceAtMost(blob.area.minDimension / 2)
        }
        melted.shader.setFloatUniform("box", box)
        melted.shader.setFloatUniform("bow", bow)
        melted.shader.setFloatUniform("soft", 14 * dp)
        return melted.shader
    }
}

private const val MOST = 7

/** A rounded part of a shape that flows, for the lens over it. */
class Blob(val area: Rect, val corner: Float)
