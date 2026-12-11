package no.nav.k9.los.nøkkeltall.saksbehandler.nyeogferdigstilte

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import no.nav.k9.los.domeneadaptere.eventtiloppgave.ung.oppgavedefinisjon.UngdomsprogramytelsenFelter
import no.nav.k9.los.infrastruktur.utils.Cache
import no.nav.k9.los.infrastruktur.utils.CacheObject
import no.nav.k9.los.nøkkeltall.KodeOgNavn
import no.nav.k9.los.oppgavedefinisjon.Oppgavestatus
import no.nav.k9.los.oppgavedefinisjon.omraade.Områder
import no.nav.k9.los.oppgaveuthenting.query.OppgaveQueryService
import no.nav.k9.los.oppgaveuthenting.query.QueryRequest
import no.nav.k9.los.oppgaveuthenting.query.QueryTilgang
import no.nav.k9.los.oppgaveuthenting.query.dto.query.FeltverdiOppgavefilter
import no.nav.k9.los.oppgaveuthenting.query.dto.query.OppgaveQuery
import no.nav.k9.los.oppgaveuthenting.query.mapping.EksternFeltverdiOperator
import org.slf4j.LoggerFactory
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import kotlin.time.measureTime

class UngNyeOgFerdigstilteService(
    private val queryService: OppgaveQueryService,
) : NyeOgFerdigstilte {
    override val grupper = listOf(KodeOgNavn("ALLE", "Alle behandlinger"))
    private val område = Områder.UNGDOMSPROGRAMYTELSEN
    private val cache = Cache<LocalDate, NyeOgFerdigstilteResponse>(1)
    private val log = LoggerFactory.getLogger(UngNyeOgFerdigstilteService::class.java)
    private val datoformat = DateTimeFormatter.ofPattern("dd.MM")

    override fun hentCachetVerdi(gruppe: String): NyeOgFerdigstilteResponse {
        require(gruppe == grupper.single().kode) { "Gruppen finnes ikke for ungdomsprogramytelsen" }
        val dato = LocalDate.now()
        return cache.get(dato)?.value ?: NyeOgFerdigstilteResponse(
            oppdatertTidspunkt = null,
            grupper = grupper,
            kolonner = sisteSjuDager(dato).map { it.format(datoformat) },
        )
    }

    override fun oppdaterCache(scope: CoroutineScope) {
        scope.launch(Dispatchers.IO) {
            val dato = LocalDate.now()
            val tidBrukt = measureTime {
                cache.set(dato, CacheObject(hentFraDatabase(dato), dato.plusDays(1).atStartOfDay()))
            }
            log.info("Oppdaterte nye og ferdigstilte for ungdomsprogramytelsen på $tidBrukt")
        }
    }

    private fun hentFraDatabase(dato: LocalDate): NyeOgFerdigstilteResponse {
        val dager = sisteSjuDager(dato)
        val nye = dager.map { dag ->
            tell(FeltverdiOppgavefilter(
                område, UngdomsprogramytelsenFelter.Sak.MOTTATT_DATO.id,
                EksternFeltverdiOperator.EQUALS, listOf(dag.toString()),
            ))
        }
        val ferdigstilte = dager.map { dag ->
            tell(
                FeltverdiOppgavefilter(null, "oppgavestatus", EksternFeltverdiOperator.EQUALS, listOf(Oppgavestatus.LUKKET.kode)),
                FeltverdiOppgavefilter(null, "ferdigstiltDato", EksternFeltverdiOperator.EQUALS, listOf(dag.toString())),
            )
        }
        return NyeOgFerdigstilteResponse(
            oppdatertTidspunkt = LocalDateTime.now(),
            grupper = grupper,
            kolonner = dager.map { it.format(datoformat) },
            serier = listOf(NyeOgFerdigstilteSerie("Nye", nye), NyeOgFerdigstilteSerie("Ferdigstilte", ferdigstilte)),
        )
    }

    private fun sisteSjuDager(dato: LocalDate): List<LocalDate> = dato.minusDays(6).datesUntil(dato.plusDays(1)).toList()

    private fun tell(vararg filtre: FeltverdiOppgavefilter): Int = Math.toIntExact(
        queryService.queryForAntall(QueryRequest(QueryTilgang.SYSTEM, område, OppgaveQuery(filtere = filtre.toList()))),
    )
}
