package no.nav.k9.los.infrastruktur.abac.cache

import io.opentelemetry.api.trace.Span
import io.opentelemetry.extension.kotlin.asContextElement
import io.opentelemetry.instrumentation.annotations.WithSpan
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotliquery.TransactionalSession
import no.nav.k9.los.infrastruktur.abac.IPepClient
import no.nav.k9.los.infrastruktur.abac.SifAbacPdpHttpException
import no.nav.k9.los.infrastruktur.db.Appversjonsvakt
import no.nav.k9.los.infrastruktur.db.TransactionalManager
import no.nav.k9.los.oppgavedefinisjon.Oppgavestatus
import no.nav.k9.los.oppgavedefinisjon.omraade.Områder
import no.nav.sif.abac.kontrakt.abac.Diskresjonskode
import org.slf4j.LoggerFactory
import java.time.Duration
import java.time.LocalDate
import java.time.LocalDateTime

class PepCacheService(
    private val pepClient: IPepClient,
    private val pepCacheRepository: PepCacheRepository,
    private val transactionalManager: TransactionalManager,
    private val appversjonsvakt: Appversjonsvakt,
) {
    private val log = LoggerFactory.getLogger(PepCacheService::class.java)

    @WithSpan
    suspend fun oppdaterCacheForÅpneOgVentendeOppgaverEldreEnn(
        gyldighet: Duration = Duration.ofHours(23),
        antall: Int = 1,
        unntattEksternIder: Set<String> = emptySet(),
    ): PepCacheBatchresultat {
        val oppgaver = transactionalManager.transactionSuspend { tx ->
            pepCacheRepository.hentOppgaverMedStatusOgPepCacheEldreEnn(
                tidspunkt = LocalDateTime.now() - gyldighet,
                antall = antall,
                status = setOf(Oppgavestatus.VENTER, Oppgavestatus.AAPEN),
                tx = tx,
                unntattEksternIder = unntattEksternIder,
            )
        }
        return oppdater(oppgaver)
    }

    suspend fun hentLukkedeOppgaver(
        område: Områder,
        grense: LocalDateTime,
        ferdigstiltFom: LocalDate?,
        ferdigstiltTom: LocalDate?,
        etter: PepCacheMarkør,
        antall: Int,
    ): List<PepCacheLukketOppgave> = transactionalManager.transactionSuspend { tx ->
        pepCacheRepository.hentLukkedeOppgaverMedPepCacheEldreEnn(område, grense, ferdigstiltFom, ferdigstiltTom, etter, antall, tx)
    }

    /** Antall lukkede oppgaver i [område] en bestilling vil forsøke å oppdatere hvis den startes nå. */
    suspend fun tellLukkedeOppgaver(område: Områder, bestilling: PepCacheLukkedeOppgaverBestilling): Long {
        val antall = transactionalManager.transactionSuspend { tx ->
            pepCacheRepository.tellLukkedeOppgaverMedPepCacheEldreEnn(
                område, bestilling.grense(LocalDateTime.now()), bestilling.ferdigstiltFom, bestilling.ferdigstiltTom, tx
            )
        }
        return bestilling.maksAntall?.let { minOf(antall, it.toLong()) } ?: antall
    }

    /**
     * Slår opp oppgavene mot sif-abac-pdp én om gangen, utenfor transaksjon, og lagrer resultatet samlet.
     * En oppgave som feiler hoppes over, og gammel verdi i cachen blir stående.
     * Feiler [MAKS_FEIL_PÅ_RAD] oppgaver på rad, avbrytes batchen. Feilrekken regnes som feilet, slik at
     * oppgaver med varige feil ikke blokkerer køen.
     * Oppgaver som er endret i cachen etter at batchen leste dem, lagres ikke.
     */
    @WithSpan
    suspend fun oppdater(oppgaver: List<PepCacheInput>): PepCacheBatchresultat {
        if (oppgaver.isEmpty()) return PepCacheBatchresultat.TOM

        val nyeCacher = mutableListOf<Pair<PepCache, LocalDateTime?>>()
        val feilet = mutableListOf<String>()
        var feilPåRad = 0
        var avbrutt = false

        for (oppgave in oppgaver) {
            try {
                nyeCacher += lagPepCacheFra(oppgave) to oppgave.forrigeOppdatert
                feilPåRad = 0
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                val årsak = if (e is SifAbacPdpHttpException) "HTTP ${e.status}" else e.javaClass.simpleName
                log.warn("Oppdatering av PEP-cache feilet for oppgave ${oppgave.eksternId} i ${oppgave.område} ($årsak)")
                feilet += oppgave.eksternId
                if (++feilPåRad >= MAKS_FEIL_PÅ_RAD) {
                    avbrutt = true
                    break
                }
            }
        }

        val lagret = if (nyeCacher.isEmpty()) emptyList() else transactionalManager.transactionSuspend { tx ->
            if (!appversjonsvakt.erAktiv(tx)) return@transactionSuspend null
            nyeCacher.filter { (cache, forrige) -> pepCacheRepository.lagreHvisUendret(cache, forrige, tx) }
                .map { (cache, _) -> cache.eksternId }
        }

        return PepCacheBatchresultat(
            antallBehandlet = nyeCacher.size + feilet.size,
            lagret = lagret.orEmpty(),
            feilet = feilet,
            avbrutt = avbrutt,
            appversjonAktiv = lagret != null,
        )
    }

    suspend fun oppdater(tx: TransactionalSession, oppgave: PepCacheInput): PepCache {
        return lagPepCacheFra(oppgave).also { nyPepCache -> pepCacheRepository.lagre(nyPepCache, tx) }
    }

    private suspend fun lagPepCacheFra(oppgaveIdOgAktører: PepCacheInput): PepCache {
        val pep = PepCache(
            eksternId = oppgaveIdOgAktører.eksternId,
            område = oppgaveIdOgAktører.område,
            kode6 = false,
            kode7 = false,
            egenAnsatt = false,
            oppdatert = LocalDateTime.now()
        )

        return if (oppgaveIdOgAktører.saksnummer != null) {
            pep.oppdater(oppgaveIdOgAktører.saksnummer, oppgaveIdOgAktører.område)
        } else {
            pep.oppdater(oppgaveIdOgAktører.aktører, oppgaveIdOgAktører.område)
        }
    }

    private suspend fun PepCache.oppdater(saksnummer: String, område: Områder): PepCache {
        return oppdaterFra(pepClient.diskresjonskoderForSak(saksnummer, område))
    }

    private suspend fun PepCache.oppdater(aktører: List<String>, område: Områder): PepCache {
        return coroutineScope {
            val requests = aktører.map {
                async(Span.current().asContextElement()) {
                    pepClient.diskresjonskoderForPerson(it, område)
                }
            }

            oppdaterFra(requests.awaitAll().flatten())
        }
    }

    private fun PepCache.oppdaterFra(diskresjonskoder: Collection<Diskresjonskode>): PepCache = oppdater(
        kode6 = Diskresjonskode.KODE6 in diskresjonskoder,
        kode7 = Diskresjonskode.KODE7 in diskresjonskoder,
        egenAnsatt = Diskresjonskode.SKJERMET in diskresjonskoder,
    )

    companion object {
        const val MAKS_FEIL_PÅ_RAD = 3
    }
}

data class PepCacheInput(
    val eksternId: String,
    val saksnummer: String?,
    val aktører: List<String>,
    val område: Områder,
    /** Når raden i PEP-cachen sist ble oppdatert da oppgaven ble lest, eller null hvis raden manglet. Brukes av jobbene. */
    val forrigeOppdatert: LocalDateTime? = null,
)
