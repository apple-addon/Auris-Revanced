package com.music.bitchord.ui.components.backdrop.effects

import com.music.bitchord.ui.components.backdrop.BackdropEffectScope
import com.music.bitchord.ui.components.backdrop.RuntimeShader
import com.music.bitchord.ui.components.backdrop.internal.RuntimeShaderEffect
import com.music.bitchord.ui.components.backdrop.isRuntimeShaderSupported
import org.intellij.lang.annotations.Language

/**
 * The piece of glass round the chosen tab, in pixels of the bar. A marker that is not flowing has no tail
 * ([tailHalfWidth] 0) and stands alone.
 */
internal class TabMarkerGlass {
    var x = 0f
    var halfWidth = 0f
    var halfHeight = 0f
    var tailX = 0f
    var tailHalfWidth = 0f
    var tailHalfHeight = 0f
    /** 0 to 1. */
    var neck = 0f
    /** Radians; to the right is positive. */
    var lightAngle = 0f
    /** Half the marker's height at rest: what every size in the shader goes by. */
    var restHalfHeight = 1f
    /** Cut like crystal, its rim bending the bar behind it; otherwise a drop of water with the light in its foot. */
    var crystal = false
    /** The crystal's reflection along the top of a drop; it swings with the light. */
    var topShine = false
    var lightTheme = false
}

/** Draws [glass] over the recorded bar, and nothing of the bar itself. */
internal fun BackdropEffectScope.tabMarker(glass: TabMarkerGlass) {
    if (!isRuntimeShaderSupported() || glass.restHalfHeight <= 0f) return
    val shader = obtainRuntimeShader("TabMarker", TabMarkerShaderString)
    shader.setTabMarker(size.width, size.height, glass)
    effect(RuntimeShaderEffect(shader, "content"))
}

internal fun RuntimeShader.setTabMarker(width: Float, height: Float, glass: TabMarkerGlass) {
    // The look was drawn on a bar whose marker is 164 pixels high.
    val unit = glass.restHalfHeight / 82f
    val y = height / 2f / unit
    val flows = glass.tailHalfWidth > 0f
    val tailX = if (flows) glass.tailX else glass.x
    setFloatUniform("unit", unit)
    setFloatUniform("bar", width / unit, height / unit)
    setFloatUniform("lead", glass.x / unit, y, glass.halfWidth / unit, glass.halfHeight / unit)
    setFloatUniform("tail", tailX / unit, y, glass.tailHalfWidth / unit, glass.tailHalfHeight / unit)
    setFloatUniform("neck", glass.neck * 34f)
    setFloatUniform("swing", glass.lightAngle)
    setFloatUniform("crystal", if (glass.crystal) 1f else 0f)
    setFloatUniform("shine", if (glass.topShine) 1f else 0f)
    setFloatUniform("pale", if (glass.lightTheme) 1f else 0f)
}

@Language("AGSL")
internal const val TabMarkerShaderString = """
uniform shader content;
uniform float unit;
uniform float2 bar;
uniform float4 lead;
uniform float4 tail;
uniform float neck;
uniform float swing;
uniform float crystal;
uniform float shine;
uniform float pale;

float capsule(float2 p, float2 c, float2 h) {
    float r = min(h.x, h.y);
    return length(max(abs(p - c) - (h - r), 0.0)) - r;
}

float melt(float a, float b, float k) {
    float h = clamp(0.5 + 0.5 * (b - a) / k, 0.0, 1.0);
    return mix(b, a, h) - k * h * (1.0 - h);
}

float outline(float2 p) {
    float d = capsule(p, lead.xy, lead.zw);
    if (tail.z > 3.0) {
        float apart = abs(lead.x - tail.x);
        float k = max(26.0 * clamp(apart / 60.0, 0.0, 1.0), 0.5);
        float e = capsule(p, tail.xy, tail.zw);
        if (neck > 0.5) {
            float along = clamp((p.x - min(lead.x, tail.x)) / max(apart, 0.01), 0.0, 1.0);
            float2 on = float2(min(lead.x, tail.x) + along * apart, lead.y);
            e = melt(e, length(p - on) - neck, k);
        }
        d = melt(d, e, k);
    }
    return d;
}

// The bar at p, never past its edge: there is nothing to bend beyond it.
float4 barAt(float2 p) {
    float r = bar.y * 0.5;
    float2 c = float2(clamp(p.x, r, bar.x - r), r);
    float2 v = p - c;
    float l = length(v);
    float within = r - 3.0;
    if (l > within) p = c + v * (within / l);
    return float4(content.eval(p * unit));
}

float3 saturated(float3 c, float s) {
    float l = dot(c, float3(0.213, 0.715, 0.072));
    return l + (c - l) * s;
}

float bell(float x) { return exp(-x * x); }

half4 main(float2 at) {
    float2 p = at / unit;
    float2 reach = float2(max(lead.z, tail.z) + abs(lead.x - tail.x) * 0.5 + 48.0, 132.0);
    if (capsule(p, (lead.xy + tail.xy) * 0.5, reach) > 0.0) return half4(0.0);

    float d = outline(p);
    float2 n = float2(outline(p + float2(0.6, 0.0)) - outline(p - float2(0.6, 0.0)),
                      outline(p + float2(0.0, 0.6)) - outline(p - float2(0.0, 0.6)));
    n /= max(length(n), 0.0001);
    float t = max(-d, 0.0);
    float inside = clamp(0.5 - d * unit, 0.0, 1.0);
    float4 here = barAt(p);
    float3 c = here.rgb;
    float a = here.a;
    float light;
    float shade;

    if (crystal > 0.5) {
        float e = clamp(1.0 - t / 24.0, 0.0, 1.0);
        float2 bend = n * (1.0 - sqrt(max(1.0 - e * e, 0.0)));
        c = float3(barAt(p + bend * 38.0).r, barAt(p + bend * 46.0).g, barAt(p + bend * 55.0).b);
        c = saturated(c, 1.25);
        float facing = dot(n, float2(-0.5, -0.866));
        float rim = pow(max(facing, 0.0), 2.0) + 0.65 * pow(max(-facing, 0.0), 2.4);
        c = c + (a - c) * 0.05;
        c *= 1.0 - 0.28 * exp(-t / 7.0) * clamp(0.4 - facing, 0.0, 1.0);
        light = rim * bell((t - 1.3) / 1.5) * 0.9 + rim * exp(-t / 9.0) * 0.2 + 0.13 * bell((t - 1.0) / 1.2);
        shade = 0.36 * exp(-max(d - 2.0 * n.y, 0.0) / 9.0);
    } else {
        // Between two drops each has its own foot.
        float w = tail.z > 3.0 ? smoothstep(-30.0, 30.0, distance(p, lead.xy) - distance(p, tail.xy)) : 0.0;
        float2 middle = mix(lead.xy, tail.xy, w);
        float2 half_ = max(mix(lead.zw, tail.zw, w), 1.0);
        float2 down = float2(sin(swing), cos(swing));
        float foot = dot(n, down);
        float low = clamp(0.5 + 0.5 * dot((p - middle) / half_, down), 0.0, 1.0);
        c = saturated(c, 1.35);
        c = c + (a - c) * clamp(0.03 + 0.10 * low * low + bell((t - 5.0) / 5.0) * pow(max(foot, 0.0), 2.0) * 0.42, 0.0, 1.0);
        light = bell((t - 1.2) / 1.3) * (0.10 + 0.88 * pow(max(foot, 0.0), 1.3) + (1.0 - shine) * 0.45 * pow(max(-n.y, 0.0), 6.0));
        // The crystal's reflection from the upper left, turned as far as the light below has swung.
        float2 up = float2(-0.5 * down.y - 0.866 * down.x, 0.5 * down.x - 0.866 * down.y);
        float rim = shine * pow(max(dot(n, up), 0.0), 2.0);
        light += rim * bell((t - 1.3) / 1.5) * 0.9 + rim * exp(-t / 9.0) * 0.2;
        shade = 0.30 * exp(-max(d, 0.0) / 8.0) * clamp(0.5 + n.y, 0.0, 1.0);
    }

    // On a light bar white light does not show: there the glass is a little darker than the bar round it.
    c *= 1.0 - pale * (0.07 + 0.12 * exp(-t / 6.0));
    c = clamp(c + (a - c) * clamp(light, 0.0, 1.0), 0.0, a);
    shade *= (1.0 - 0.45 * pale) * (1.0 - inside) * float4(content.eval(at)).a;
    return half4(half3(c * inside), half(a * inside + shade));
}
"""
