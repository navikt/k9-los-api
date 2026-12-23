package no.nav.k9.los.infrastruktur.abac.cache

import org.slf4j.LoggerFactory
import java.time.Duration
import java.time.LocalDateTime

/**
 * Holder PEP-cachen for åpne og ventende oppgaver oppdatert. Gir aldri opp: når sif-abac-pdp er nede,
 * venter jobben lenger og lenger mellom forsøkene, opptil [PepCacheTilbakeholdelse.MAKS_PAUSE].
 * Oppgaver som feiler settes i karantene, slik at de ikke blokkerer resten av køen.
 */
class PepCacheÅpneOppgaverJobb(
    private val pepCacheService: PepCacheService,
    private val antall: Int = 100,
    private val gyldighet: Duration = Duration.ofHours(23),
    private val karantenetid: Duration = Duration.ofHours(1),
    private val klokke: () -> LocalDateTime = LocalDateTime::now,
) {
    private val log = LoggerFactory.getLogger(PepCacheÅpneOppgaverJobb::class.java)
    private val tilbakeholdelse = PepCacheTilbakeholdelse(klokke)
    private val karantene = mutableMapOf<String, LocalDateTime>()

    suspend fun kjør() {
        if (tilbakeholdelse.erPause()) return

        karantene.values.removeIf { it <= klokke() }
        val resultat = pepCacheService.oppdaterCacheForÅpneOgVentendeOppgaverEldreEnn(
            gyldighet = gyldighet,
            antall = antall,
            unntattEksternIder = karantene.keys.toSet(),
        )
        if (!resultat.appversjonAktiv) return

        resultat.feilet.forEach { karantene[it] = klokke() + karantenetid }

        if (resultat.avbrutt) {
            val varighet = tilbakeholdelse.avbrutt()
            val melding = "$JOBBNAVN: kall mot sif-abac-pdp har feilet på rad i $varighet. Prøver igjen senere"
            if (varighet >= MAKS_VARIGHET_FØR_ERROR) log.error(melding) else log.warn(melding)
        } else {
            tilbakeholdelse.nullstill()
        }
    }

    companion object {
        const val JOBBNAVN = "PepCacheÅpneOppgaver"
        private val MAKS_VARIGHET_FØR_ERROR: Duration = Duration.ofMinutes(30)
    }
}
