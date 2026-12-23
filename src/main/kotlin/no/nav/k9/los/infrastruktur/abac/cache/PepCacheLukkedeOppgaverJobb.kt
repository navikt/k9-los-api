package no.nav.k9.los.infrastruktur.abac.cache

import no.nav.k9.los.oppgavedefinisjon.omraade.Områder
import org.slf4j.LoggerFactory
import java.time.Duration
import java.time.LocalDateTime

/**
 * Oppdaterer PEP-cachen for lukkede oppgaver i ett område, eldste oppdatering først. Gjør ingenting før noen bestiller via
 * forvaltningsendepunktet `pep-cache/lukkede-oppgaver`.
 *
 * Bestillingen ligger i minnet og forsvinner ved omstart. En ny bestilling med samme parametre fortsetter i praksis
 * der forrige slapp, fordi oppgaver som er oppdatert innenfor [PepCacheLukkedeOppgaverBestilling.minAlderSidenOppfrisking]
 * hoppes over.
 *
 * Bare én kjøring om gangen på tvers av områdene, og bare siste bestilling huskes.
 */
class PepCacheLukkedeOppgaverJobb(
    private val pepCacheService: PepCacheService,
    private val batchstørrelse: Int = 100,
    private val klokke: () -> LocalDateTime = LocalDateTime::now,
) {
    private val log = LoggerFactory.getLogger(PepCacheLukkedeOppgaverJobb::class.java)
    private val tilbakeholdelse = PepCacheTilbakeholdelse(klokke)
    private val lås = Any()
    private var status: PepCacheLukkedeOppgaverStatus? = null

    /** Returnerer null hvis en kjøring allerede pågår, uansett område. */
    fun bestill(
        område: Områder,
        bestilling: PepCacheLukkedeOppgaverBestilling,
    ): PepCacheLukkedeOppgaverStatus? = synchronized(lås) {
        if (status?.tilstand == PepCacheLukkedeOppgaverTilstand.PÅGÅR) return null
        val nå = klokke()
        tilbakeholdelse.nullstill()
        PepCacheLukkedeOppgaverStatus(
            område = område,
            bestilling = bestilling,
            grense = bestilling.grense(nå),
            tilstand = PepCacheLukkedeOppgaverTilstand.PÅGÅR,
            markør = PepCacheMarkør.START,
            antallLagret = 0,
            antallFeilet = 0,
            antallForsøkt = 0,
            startet = nå,
            avsluttet = null,
        ).also {
            status = it
            log.info("$JOBBNAVN: startet i $område med $bestilling")
        }
    }

    /** Returnerer null, og stopper ingenting, hvis siste bestilling ikke gjelder [område]. */
    fun stopp(område: Områder): PepCacheLukkedeOppgaverStatus? = synchronized(lås) {
        status(område)?.takeIf { it.tilstand == PepCacheLukkedeOppgaverTilstand.PÅGÅR }?.let {
            status = it.avslutt(PepCacheLukkedeOppgaverTilstand.STOPPET)
        }
        status(område)
    }

    /** Returnerer null hvis siste bestilling ikke gjelder [område]. */
    fun status(område: Områder): PepCacheLukkedeOppgaverStatus? = synchronized(lås) { status?.takeIf { it.område == område } }

    fun pågåendeOmråde(): Områder? = synchronized(lås) {
        status?.takeIf { it.tilstand == PepCacheLukkedeOppgaverTilstand.PÅGÅR }?.område
    }

    suspend fun kjør() {
        val nåværende = synchronized(lås) { status }
            ?.takeIf { it.tilstand == PepCacheLukkedeOppgaverTilstand.PÅGÅR } ?: return
        if (tilbakeholdelse.erPause()) return

        val bestilling = nåværende.bestilling
        val gjenstår = bestilling.maksAntall?.let { it - nåværende.antallForsøkt } ?: Int.MAX_VALUE
        val antall = minOf(batchstørrelse, gjenstår)
        val oppgaver = pepCacheService.hentLukkedeOppgaver(
            område = nåværende.område,
            grense = nåværende.grense,
            ferdigstiltFom = bestilling.ferdigstiltFom,
            ferdigstiltTom = bestilling.ferdigstiltTom,
            etter = nåværende.markør,
            antall = antall,
        )
        val resultat = pepCacheService.oppdater(oppgaver.map { it.input })
        if (!resultat.appversjonAktiv) return

        var oppdatert = nåværende.copy(
            markør = oppgaver.getOrNull(resultat.antallBehandlet - 1)?.markør ?: nåværende.markør,
            antallLagret = nåværende.antallLagret + resultat.lagret.size,
            antallFeilet = nåværende.antallFeilet + resultat.feilet.size,
            antallForsøkt = nåværende.antallForsøkt + resultat.antallBehandlet,
        )
        if (resultat.avbrutt) {
            val varighet = tilbakeholdelse.avbrutt()
            if (varighet >= MAKS_VARIGHET_AVBRUDD) {
                log.error("$JOBBNAVN: kall mot sif-abac-pdp har feilet på rad i $varighet. Stopper kjøringen")
                oppdatert = oppdatert.avslutt(PepCacheLukkedeOppgaverTilstand.AVBRUTT)
            } else {
                log.warn("$JOBBNAVN: kall mot sif-abac-pdp har feilet på rad i $varighet. Prøver igjen senere")
            }
        } else {
            tilbakeholdelse.nullstill()
            if (oppgaver.size < antall || oppgaver.size >= gjenstår) {
                oppdatert = oppdatert.avslutt(PepCacheLukkedeOppgaverTilstand.FERDIG)
                log.info("$JOBBNAVN: ferdig. Lagret ${oppdatert.antallLagret}, feilet ${oppdatert.antallFeilet}")
            }
        }

        synchronized(lås) {
            if (status === nåværende) status = oppdatert
        }
    }

    private fun PepCacheLukkedeOppgaverStatus.avslutt(tilstand: PepCacheLukkedeOppgaverTilstand) =
        copy(tilstand = tilstand, avsluttet = klokke())

    companion object {
        const val JOBBNAVN = "PepCacheLukkedeOppgaver"
        private val MAKS_VARIGHET_AVBRUDD: Duration = Duration.ofMinutes(30)
    }
}
