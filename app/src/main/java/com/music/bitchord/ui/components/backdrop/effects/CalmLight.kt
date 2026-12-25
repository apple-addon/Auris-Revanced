package com.music.bitchord.ui.components.backdrop.effects

import com.music.bitchord.ui.components.backdrop.BackdropEffectScope
import com.music.bitchord.ui.components.backdrop.internal.RuntimeShaderEffect
import com.music.bitchord.ui.components.backdrop.isRuntimeShaderSupported
import org.intellij.lang.annotations.Language

/**
 * How bright the glass round the chosen tab may be on a dark bar, 0 to 1.
 *
 * The chosen name is red, and over an orange cover the glass was as bright as
 * the name: "Search" could not be read (2026-12-25). Up to [CALM_FROM] nothing
 * changes, so a dark page looks as it did; what is brighter is held back.
 */
internal const val CALM_FROM = 0.34f
internal const val CALM_SLOPE = 0.12f

/** Holds back what is bright behind a small piece of glass with a coloured word on it. */
internal fun BackdropEffectScope.calmLight() {
    if (!isRuntimeShaderSupported()) return
    effect(RuntimeShaderEffect(obtainRuntimeShader("CalmLight", CalmLightShaderString), "content"))
}

/** Shared with the marker's own shader. */
@Language("AGSL")
internal const val CalmLightFunction = """
float3 calm(float3 c) {
    float m = max(c.r, max(c.g, c.b));
    return m > $CALM_FROM ? c * (($CALM_FROM + (m - $CALM_FROM) * $CALM_SLOPE) / m) : c;
}
"""

@Language("AGSL")
internal const val CalmLightShaderString = """
uniform shader content;
$CalmLightFunction
half4 main(float2 at) {
    float4 c = float4(content.eval(at));
    return half4(half3(calm(c.rgb)), half(c.a));
}
"""
