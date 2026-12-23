package no.nav.k9.los.infrastruktur.abac.cache

enum class PepCacheLukkedeOppgaverTilstand {
    PÅGÅR,
    FERDIG,
    STOPPET,
    /** Stoppet fordi kall mot sif-abac-pdp har feilet for lenge. */
    AVBRUTT,
}
