package no.nav.k9.los.infrastruktur.abac.cache

import java.time.Duration
import java.time.LocalDateTime

/** Pause med økende lengde etter avbrutte batcher, slik at jobbene ikke kaller sif-abac-pdp ofte når den er nede. */
internal class PepCacheTilbakeholdelse(
    private val klokke: () -> LocalDateTime,
) {
    private var avbruddPåRad = 0
    private var førsteAvbrudd: LocalDateTime? = null
    private var pauseTil: LocalDateTime? = null

    @Synchronized
    fun erPause(): Boolean = pauseTil?.let { klokke() < it } ?: false

    /** Registrerer et avbrudd og returnerer hvor lenge avbruddene på rad har vart. */
    @Synchronized
    fun avbrutt(): Duration {
        val nå = klokke()
        val start = førsteAvbrudd ?: nå.also { førsteAvbrudd = it }
        pauseTil = nå + minOf(FØRSTE_PAUSE.multipliedBy(1L shl minOf(avbruddPåRad, 10)), MAKS_PAUSE)
        avbruddPåRad++
        return Duration.between(start, nå)
    }

    @Synchronized
    fun nullstill() {
        avbruddPåRad = 0
        førsteAvbrudd = null
        pauseTil = null
    }

    companion object {
        private val FØRSTE_PAUSE: Duration = Duration.ofMinutes(1)
        val MAKS_PAUSE: Duration = Duration.ofMinutes(30)
    }
}
