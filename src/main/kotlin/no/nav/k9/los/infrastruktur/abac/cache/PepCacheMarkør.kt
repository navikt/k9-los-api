package no.nav.k9.los.infrastruktur.abac.cache

import java.time.LocalDateTime

/** Posisjon i gjennomgangen av lukkede oppgaver, sortert på sist oppdatert i PEP-cachen og deretter oppgave-id. */
data class PepCacheMarkør(val oppdatert: LocalDateTime, val id: Long) {
    companion object {
        /** Oppgaver uten rad i PEP-cachen sorteres som om de ble oppdatert på dette tidspunktet. */
        val ALDRI_OPPDATERT: LocalDateTime = LocalDateTime.of(1970, 1, 1, 0, 0)
        val START = PepCacheMarkør(ALDRI_OPPDATERT, 0)
    }
}
