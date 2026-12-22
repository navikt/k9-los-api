package no.nav.k9.los.infrastruktur.abac.cache

import no.nav.k9.los.oppgavedefinisjon.omraade.Områder
import java.time.LocalDateTime

data class PepCacheLukkedeOppgaverStatus(
    val område: Områder,
    val bestilling: PepCacheLukkedeOppgaverBestilling,
    /** Oppgaver med PEP-cache oppdatert før dette tidspunktet oppdateres. */
    val grense: LocalDateTime,
    val tilstand: PepCacheLukkedeOppgaverTilstand,
    val markør: PepCacheMarkør,
    val antallLagret: Int,
    val antallFeilet: Int,
    /** Antall oppgaver slått opp mot sif-abac-pdp. Tar også med oppgaver som ikke ble lagret fordi de var endret av eventflyten. */
    val antallForsøkt: Int,
    val startet: LocalDateTime,
    val avsluttet: LocalDateTime?,
)
