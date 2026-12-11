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
import no.nav.k9.los.oppgaveuthenting.query.dto.query.Aggregeringsfunksjon
import no.nav.k9.los.oppgaveuthenting.query.dto.query.AggregertSelectFelt
import no.nav.k9.los.oppgaveuthenting.query.dto.query.EnkelSelectFelt
import no.nav.k9.los.oppgaveuthenting.query.dto.query.FeltverdiOppgavefilter
import no.nav.k9.los.oppgaveuthenting.query.dto.query.OppgaveQuery
import no.nav.k9.los.oppgaveuthenting.query.mapping.EksternFeltverdiOperator
import no.nav.ung.kodeverk.behandling.BehandlingType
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
    private val hovedgruppe = KodeOgNavn("ALLE", "Alle behandlinger")
    private val undergrupper = listOf(
        KodeOgNavn("TOTALT", "Totalt"),
        KodeOgNavn("KLAGE", "Klager"),
        KodeOgNavn("FEILUTBETALING", "Feilutbetalinger"),
    )
    private val behandlingstyper = mapOf(
        "KLAGE" to setOf(BehandlingType.KLAGE.kode, BehandlingType.ANKE.kode),
        "FEILUTBETALING" to setOf(BehandlingType.TILBAKEKREVING.kode, BehandlingType.REVURDERING_TILBAKEKREVING.kode),
    )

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
        val perioder = linkedMapOf(
            "idag" to dato,
            "sisteUke" to dato.minusWeeks(1),
            "siste2Uker" to dato.minusWeeks(2),
            "siste4Uker" to dato.minusWeeks(4),
        )
        val inngang = perioder.mapValues { (_, fraDato) ->
            antallPerBehandlingstype(
                FeltverdiOppgavefilter(
                    område, UngdomsprogramytelsenFelter.Sak.MOTTATT_DATO.id,
                    EksternFeltverdiOperator.GREATER_THAN_OR_EQUALS, listOf(fraDato.toString()),
                ),
            )
        }
        val ferdigstilte = perioder.mapValues { (_, fraDato) ->
            antallPerBehandlingstype(
                FeltverdiOppgavefilter(null, "oppgavestatus", EksternFeltverdiOperator.EQUALS, listOf(Oppgavestatus.LUKKET.kode)),
                FeltverdiOppgavefilter(null, "ferdigstiltDato", EksternFeltverdiOperator.GREATER_THAN_OR_EQUALS, listOf(fraDato.toString())),
            )
        }

        fun Map<String?, Long>.kort(navn: String, undergruppe: String) = InngangOgFerdigstilteKortDto(
            InngangOgFerdigstilteLinjeDto(
                navn,
                filterKeys { undergruppe == "TOTALT" || it in behandlingstyper.getValue(undergruppe) }.values.sum(),
            ),
        )

        return InngangOgFerdigstilteResponse(
            oppdatertTidspunkt = LocalDateTime.now(),
            hovedgrupper = listOf(hovedgruppe),
            undergrupper = undergrupper,
            tall = undergrupper.map { undergruppe ->
                InngangOgFerdigstilteDto(
                    hovedgruppe.kode,
                    undergruppe.kode,
                    perioder.mapValues { (periode, _) ->
                        inngang.getValue(periode).kort("Inngang", undergruppe.kode) to
                            ferdigstilte.getValue(periode).kort("Ferdigstilt", undergruppe.kode)
                    },
                )
            },
        )
    }

    private fun antallPerBehandlingstype(vararg filtre: FeltverdiOppgavefilter): Map<String?, Long> =
        queryService.query(
            QueryRequest(
                QueryTilgang.SYSTEM,
                område,
                OppgaveQuery(
                    filtere = filtre.toList(),
                    select = listOf(
                        EnkelSelectFelt(område, UngdomsprogramytelsenFelter.Behandling.TYPEKODE.id),
                        AggregertSelectFelt(Aggregeringsfunksjon.ANTALL),
                    ),
                ),
            )
        ).associate { rad ->
            rad.feltverdier.find { it.kode == UngdomsprogramytelsenFelter.Behandling.TYPEKODE.id }?.verdi?.toString() to
                checkNotNull(rad.aggregeringer.first { it.type == Aggregeringsfunksjon.ANTALL }.verdi) as Long
        }
}
