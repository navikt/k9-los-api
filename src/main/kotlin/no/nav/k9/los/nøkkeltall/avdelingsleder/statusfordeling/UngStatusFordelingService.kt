package no.nav.k9.los.nøkkeltall.avdelingsleder.statusfordeling

import no.nav.k9.los.infrastruktur.utils.Cache
import no.nav.k9.los.infrastruktur.utils.CacheObject
import no.nav.k9.los.nøkkeltall.KodeOgNavn
import no.nav.k9.los.oppgavedefinisjon.Oppgavestatus
import no.nav.k9.los.oppgavedefinisjon.omraade.Områder
import no.nav.k9.los.oppgaveuthenting.query.OppgaveQueryService
import no.nav.k9.los.oppgaveuthenting.query.QueryRequest
import no.nav.k9.los.oppgaveuthenting.query.QueryTilgang
import no.nav.k9.los.oppgaveuthenting.query.dto.query.Aggregeringsfunksjon
import no.nav.k9.los.oppgaveuthenting.query.dto.query.AggregertSelectFelt
import no.nav.k9.los.oppgaveuthenting.query.dto.query.EnkelSelectFelt
import no.nav.k9.los.oppgaveuthenting.query.dto.query.FeltverdiOppgavefilter
import no.nav.k9.los.oppgaveuthenting.query.dto.query.OppgaveQuery
import no.nav.k9.los.oppgaveuthenting.query.mapping.EksternFeltverdiOperator
import org.slf4j.LoggerFactory
import java.time.LocalDateTime
import kotlin.time.Duration.Companion.minutes
import kotlin.time.measureTime
import kotlin.time.toJavaDuration

class UngStatusFordelingService(
    private val queryService: OppgaveQueryService,
) : StatusFordeling {
    private val cache = Cache<Boolean, StatusFordelingResponse>(2)
    private val cacheLevetid = 5.minutes.toJavaDuration()
    private val log = LoggerFactory.getLogger(UngStatusFordelingService::class.java)

    override fun hentVerdi(kode6: Boolean): StatusFordelingResponse =
        cache.hent(kode6, cacheLevetid) { hentFraDatabase(kode6) }

    override fun oppdaterCache(kode6: Boolean) {
        val tidBrukt = measureTime {
            cache.set(kode6, CacheObject(hentFraDatabase(kode6), LocalDateTime.now().plus(cacheLevetid)))
        }
        log.info("Oppdaterte statusfordeling for ungdomsprogramytelsen på $tidBrukt")
    }

    private fun hentFraDatabase(kode6: Boolean): StatusFordelingResponse {
        val aktiveStatuser = FeltverdiOppgavefilter(
            null, "oppgavestatus", EksternFeltverdiOperator.IN,
            listOf(Oppgavestatus.AAPEN.kode, Oppgavestatus.VENTER.kode, Oppgavestatus.UAVKLART.kode),
        )
        val totalspørring = OppgaveQuery(filtere = listOf(aktiveStatuser))
        val resultat = queryService.query(
            QueryRequest(
                QueryTilgang.fraBoolean(kode6),
                Områder.UNGDOMSPROGRAMYTELSEN,
                totalspørring.copy(
                    select = listOf(
                        EnkelSelectFelt(null, "oppgavestatus"),
                        AggregertSelectFelt(Aggregeringsfunksjon.ANTALL),
                    ),
                ),
            ),
        )
        val antallPerStatus = resultat.associate { rad ->
            val status = checkNotNull(rad.feltverdier.first().verdi).toString()
            val antall = checkNotNull(rad.aggregeringer.first { it.type == Aggregeringsfunksjon.ANTALL }.verdi) as Long
            status to antall
        }

        fun statuslinje(navn: String, status: Oppgavestatus): StatuslinjeDto {
            val statusfilter = FeltverdiOppgavefilter(
                null, "oppgavestatus", EksternFeltverdiOperator.EQUALS, listOf(status.kode),
            )
            return StatuslinjeDto(navn, antallPerStatus[status.kode] ?: 0L, OppgaveQuery(listOf(statusfilter)))
        }

        val kort = StatuskortDto(
            tittel = KodeOgNavn("BEHANDLINGER", "Behandlinger"),
            topplinje = statuslinje("åpne", Oppgavestatus.AAPEN),
            linjer = listOf(
                statuslinje("venter", Oppgavestatus.VENTER),
                statuslinje("uavklart", Oppgavestatus.UAVKLART),
            ).filter { it.verdi > 0 },
            bunnlinje = StatuslinjeDto("totalt", antallPerStatus.values.sum(), totalspørring),
        )
        return StatusFordelingResponse(
            oppdatertTidspunkt = LocalDateTime.now(),
            tall = listOf(kort).filter { it.bunnlinje.verdi > 0 },
        )
    }
}
