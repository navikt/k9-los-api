package no.nav.k9.los.infrastruktur.abac.cache

import io.opentelemetry.api.trace.Span
import io.opentelemetry.extension.kotlin.asContextElement
import io.opentelemetry.instrumentation.annotations.WithSpan
import kotlinx.coroutines.*
import kotliquery.TransactionalSession
import no.nav.k9.los.infrastruktur.abac.IPepClient
import no.nav.k9.los.infrastruktur.db.Appversjonsvakt
import no.nav.k9.los.infrastruktur.db.TransactionalManager
import no.nav.k9.los.oppgavedefinisjon.Oppgavestatus
import no.nav.k9.los.oppgavedefinisjon.omraade.Områder
import no.nav.sif.abac.kontrakt.abac.Diskresjonskode
import java.time.Duration
import java.time.LocalDateTime

class PepCacheService(
    private val pepClient: IPepClient,
    private val pepCacheRepository: PepCacheRepository,
    private val transactionalManager: TransactionalManager,
    private val appversjonsvakt: Appversjonsvakt,
) {

    @WithSpan
    suspend fun oppdaterCacheForÅpneOgVentendeOppgaverEldreEnn(gyldighet: Duration = Duration.ofHours(23)) {
        oppdaterCacheForOppgaverMedStatusEldreEnn(gyldighet, setOf(Oppgavestatus.VENTER, Oppgavestatus.AAPEN))
    }

    private suspend fun oppdaterCacheForOppgaverMedStatusEldreEnn(
        gyldighet: Duration = Duration.ofHours(23),
        status: Set<Oppgavestatus>
    ) {
        transactionalManager.transactionSuspend { tx ->
            if (!appversjonsvakt.erAktiv(tx)) return@transactionSuspend
            val oppgaverSomMåOppdateres = pepCacheRepository.hentOppgaverMedStatusOgPepCacheEldreEnn(
                tidspunkt = LocalDateTime.now() - gyldighet,
                antall = 1,
                status = status,
                tx
            )
            oppgaverSomMåOppdateres.forEach { oppgave -> oppdater(tx, oppgave) }
        }
    }

    suspend fun oppdater(tx: TransactionalSession, oppgave: PepCacheInput): PepCache {
        return lagPepCacheFra(oppgave).also { nyPepCache -> pepCacheRepository.lagre(nyPepCache, tx) }
    }

    private suspend fun lagPepCacheFra(oppgaveIdOgAktører: PepCacheInput): PepCache {
        val pep = PepCache(
            eksternId = oppgaveIdOgAktører.eksternId,
            område = oppgaveIdOgAktører.område,
            kode6 = false,
            kode7EllerEgenAnsatt = false,
            oppdatert = LocalDateTime.now()
        )

        return if (oppgaveIdOgAktører.saksnummer != null) {
            pep.oppdater(oppgaveIdOgAktører.saksnummer, oppgaveIdOgAktører.område)
        } else {
            pep.oppdater(oppgaveIdOgAktører.aktører, oppgaveIdOgAktører.område)
        }
    }

    private suspend fun PepCache.oppdater(saksnummer: String, område: Områder): PepCache {
        val diskresjonskoder = pepClient.diskresjonskoderForSak(saksnummer, område)

        val kode7ellerEgenAnsatt =
            diskresjonskoder.contains(Diskresjonskode.KODE7) || diskresjonskoder.contains(Diskresjonskode.SKJERMET)
        return oppdater(
            kode6 = diskresjonskoder.contains(Diskresjonskode.KODE6),
            kode7EllerEgenAnsatt = kode7ellerEgenAnsatt,
        )
    }

    private suspend fun PepCache.oppdater(aktører: List<String>, område: Områder): PepCache {
        return coroutineScope {
            val requests = aktører.map {
                async(Span.current().asContextElement()) {
                    pepClient.diskresjonskoderForPerson(it, område)
                }
            }

            val diskresjonskoder = requests
                .awaitAll()
                .flatten()

            val kode7ellerEgenAnsatt =
                diskresjonskoder.contains(Diskresjonskode.KODE7) || diskresjonskoder.contains(Diskresjonskode.SKJERMET)
            oppdater(
                kode6 = diskresjonskoder.contains(Diskresjonskode.KODE6),
                kode7EllerEgenAnsatt = kode7ellerEgenAnsatt,
            )
        }
    }
}

data class PepCacheInput(
    val eksternId: String,
    val saksnummer: String?,
    val aktører: List<String>,
    val område: Områder,
)
