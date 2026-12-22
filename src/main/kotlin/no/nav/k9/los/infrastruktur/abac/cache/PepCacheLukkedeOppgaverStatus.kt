package no.nav.k9.los.infrastruktur.abac.cache

import java.time.LocalDateTime

data class PepCacheLukkedeOppgaverStatus(
    val bestilling: PepCacheLukkedeOppgaverBestilling,
    /** Oppgaver med PEP-cache oppdatert før dette tidspunktet oppdateres. */
    val grense: LocalDateTime,
    val tilstand: PepCacheLukkedeOppgaverTilstand,
    val markør: PepCacheMarkør,
    val antallLagret: Int,
    val antallFeilet: Int,
    val startet: LocalDateTime,
    val avsluttet: LocalDateTime?,
) {
    val antallForsøkt: Int get() = antallLagret + antallFeilet
}
