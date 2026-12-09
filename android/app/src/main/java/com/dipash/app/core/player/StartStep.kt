package com.dipash.app.core.player

/**
 * The small line at the lower centre while a video starts. Each step is a real state, never a timer: add-ons are
 * being asked for streams (looking), a stream is chosen and the player is opening it (connecting), the player has
 * opened it and knows its tracks but no picture yet (rolling). Gone once the picture shows, on a failure, or when
 * nothing is starting. Same wording as iOS (`StartStep`).
 */
enum class StartStep {
    LOOKING, CONNECTING, ROLLING;

    enum class Kind { MOVIE, EPISODE, VIDEO }

    fun text(kind: Kind): String = when (this) {
        LOOKING -> "Hunting for sources…"
        CONNECTING -> "Got one · warming it up"
        ROLLING -> when (kind) {
            Kind.MOVIE -> "Here we go · rolling the movie"
            Kind.EPISODE -> "Here we go · starting the episode"
            Kind.VIDEO -> "Here we go"
        }
    }

    companion object {
        /** The step for the state now; null when there is a picture, a failure, or nothing starting. */
        fun now(finding: Boolean, playerOpen: Boolean, opened: Boolean, picture: Boolean, failed: Boolean): StartStep? =
            if (failed || picture) null
            else if (playerOpen) (if (opened) ROLLING else CONNECTING)
            else if (finding) LOOKING
            else null

        fun kind(isMovie: Boolean?, episode: Boolean): Kind = when {
            episode -> Kind.EPISODE
            isMovie == true -> Kind.MOVIE
            else -> Kind.VIDEO
        }

        private val EPISODE_KEY = Regex("^tt\\d+:\\d+:\\d+$")
        private val MOVIE_KEY = Regex("^tt\\d+$")

        /**
         * What the player is starting, from its video id: "tt123:1:4" (IMDb show, season, episode) is an episode,
         * "tt123" a film; anything else (a local file, a server video, a link) is just a video.
         */
        fun kindForKey(key: String): Kind =
            kind(isMovie = MOVIE_KEY.matches(key), episode = EPISODE_KEY.matches(key))
    }
}

/** When the rating plate's lines come in, one after another: the rating first, then each warning, the source last. */
object Stagger {
    const val STEP_MS = 180
    const val FADE_MS = 220

    fun delayMs(index: Int, reduceMotion: Boolean): Int = if (reduceMotion) 0 else maxOf(0, index) * STEP_MS
}
