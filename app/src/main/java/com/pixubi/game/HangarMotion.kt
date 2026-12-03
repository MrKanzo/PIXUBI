package com.pixubi.game

import kotlin.math.sin

internal data class HangarPose(val x: Float = 0f, val y: Float = 0f, val rotation: Float = 0f,
    val scaleX: Float = 1f, val scaleY: Float = 1f, val alpha: Float = 1f)

/** Web portrait motion remains separate from the existing articulated Android renderers. */
internal object HangarMotion {
    fun pose(kind: String, action: String, millis: Long): HangarPose {
        val t = (millis.coerceAtLeast(0) % 4200) / 4200f
        val wave = ((1 - kotlin.math.cos(t * 2 * Math.PI)) / 2).toFloat()
        if (action == "IDLE") return when (kind) {
            "hover" -> HangarPose(y = -.05f * wave, rotation = wave)
            "heavy" -> HangarPose(y = -.0125f * wave, scaleY = 1 - .015f * wave)
            "organic" -> HangarPose(rotation = -wave, scaleX = 1 + .025f * wave, scaleY = 1 - .02f * wave)
            else -> HangarPose(y = -.025f * wave)
        }
        val pulse = sin((millis.coerceAtLeast(0) % 1000) / 1000f * Math.PI).toFloat()
        val sway = sin((millis.coerceAtLeast(0) % 1000) / 1000f * 2 * Math.PI).toFloat()
        return when (kind) {
            "hover" -> HangarPose(x = .06f * sway, y = -.1f * pulse, rotation = -7f * sway)
            "heavy" -> HangarPose(x = .04f * sway, y = .02f * pulse, rotation = -3f * sway,
                scaleX = 1 + .035f * pulse, scaleY = 1 - .05f * pulse)
            "organic" -> HangarPose(x = .05f * sway, rotation = -6f * sway,
                scaleX = 1 + .08f * sway, scaleY = 1 - .08f * sway)
            "phase" -> HangarPose(x = .06f * sway, alpha = 1 - .5f * pulse)
            "utility" -> HangarPose(x = .04f * sway, y = -.02f * pulse, rotation = -4f * sway)
            else -> HangarPose(x = .06f * sway, y = -.04f * pulse, rotation = -5f * sway,
                scaleX = if (action == "ATTACK") 1 + .08f * pulse else 1f,
                scaleY = if (action == "ATTACK") 1 + .08f * pulse else 1f)
        }
    }
}
