package app.wakeword.service

/** What the listener is doing right now, shown on the settings screen. */
data class LiveStatus(
    val text: String = "",
    /** Loudest sample and best match over the last few seconds, 0..1. */
    val level: Float = 0f,
    val bestScore: Float? = null,
    val lastHeard: String? = null,
)
