package com.pixubi.game

/** Optional capability. Old firmware replies BAD and retains the bitmap protocol. */
internal class SdHqSession {
    var supported = false
        private set
    var active = false
        private set
    fun negotiate(command: (String) -> String) {
        reset()
        supported = command("SDHQCAP") == "SDHQ/1"
    }
    fun refresh(command: (String) -> String): Boolean {
        active = supported && command("SDHQ") == "SDHQ/1|READY"
        return active
    }
    fun reset() { supported = false; active = false }
}

internal object SdHqActions {
    fun normalized(action: String) = when (action) {
        "TWIN_IDLE", "TWIN_SHIVER" -> "IDLE"
        "CAMP_WALK", "CAMP_RETURN" -> "WALK"
        "CAMP_LIGHT", "CAMP_WARM" -> "CROUCH"
        "HOVER", "BIO_FLIGHT" -> "FLY"
        else -> action
    }
}
