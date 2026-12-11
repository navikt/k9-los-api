package no.nav.k9.los.nøkkeltall.avdelingsleder.inngangogferdigstilte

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
import kotlin.time.measureTime

class UngInngangOgFerdigstilteService(
    private val queryService: OppgaveQueryService,
) : InngangOgFerdigstilte {
    private val område = Områder.UNGDOMSPROGRAMYTELSEN
    private val cache = Cache<LocalDate, InngangOgFerdigstilteResponse>(1)
    private val log = LoggerFactory.getLogger(UngInngangOgFerdigstilteService::class.java)

    override fun hentCachetVerdi(): InngangOgFerdigstilteResponse =
        cache.get(LocalDate.now())?.value ?: InngangOgFerdigstilteResponse(null, emptyList(), emptyList(), emptyList())

    override fun oppdaterCache(scope: CoroutineScope) {
        scope.launch(Dispatchers.IO) {
            val dato = LocalDate.now()
            val tidBrukt = measureTime {
                cache.set(dato, CacheObject(hentFraDatabase(dato), dato.plusDays(1).atStartOfDay()))
            }
            log.info("Oppdaterte inngang og ferdigstilte for ungdomsprogramytelsen på $tidBrukt")
        }
    }

    private fun hentFraDatabase(dato: LocalDate): InngangOgFerdigstilteResponse {
        val hovedgruppe = KodeOgNavn("ALLE", "Alle behandlinger")
        val undergruppe = KodeOgNavn("TOTALT", "Totalt")
        val perioder = mapOf(
            "idag" to dato,
            "sisteUke" to dato.minusWeeks(1),
            "siste2Uker" to dato.minusWeeks(2),
            "siste4Uker" to dato.minusWeeks(4),
        )
        val serier = perioder.mapValues { (_, fraDato) ->
            val inngang = tell(
                FeltverdiOppgavefilter(
                    område, UngdomsprogramytelsenFelter.Sak.MOTTATT_DATO.id,
                    EksternFeltverdiOperator.GREATER_THAN_OR_EQUALS, listOf(fraDato.toString()),
                ),
            )
            val ferdigstilte = tell(
                FeltverdiOppgavefilter(null, "oppgavestatus", EksternFeltverdiOperator.EQUALS, listOf(Oppgavestatus.LUKKET.kode)),
                FeltverdiOppgavefilter(null, "ferdigstiltDato", EksternFeltverdiOperator.GREATER_THAN_OR_EQUALS, listOf(fraDato.toString())),
            )
            InngangOgFerdigstilteKortDto(InngangOgFerdigstilteLinjeDto("Inngang", inngang)) to
                InngangOgFerdigstilteKortDto(InngangOgFerdigstilteLinjeDto("Ferdigstilt", ferdigstilte))
        }
        return InngangOgFerdigstilteResponse(
            oppdatertTidspunkt = LocalDateTime.now(),
            hovedgrupper = listOf(hovedgruppe),
            undergrupper = listOf(undergruppe),
            tall = listOf(InngangOgFerdigstilteDto(hovedgruppe.kode, undergruppe.kode, serier)),
        )
    }

    private fun tell(vararg filtre: FeltverdiOppgavefilter): Long =
        queryService.queryForAntall(QueryRequest(QueryTilgang.SYSTEM, område, OppgaveQuery(filtere = filtre.toList())))
}
