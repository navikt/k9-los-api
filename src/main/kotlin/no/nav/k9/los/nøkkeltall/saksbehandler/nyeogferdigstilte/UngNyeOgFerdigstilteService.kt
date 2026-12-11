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
import java.time.format.DateTimeFormatter
import kotlin.time.measureTime

class UngNyeOgFerdigstilteService(
    private val queryService: OppgaveQueryService,
) : NyeOgFerdigstilte {
    override val grupper = listOf(
        KodeOgNavn("ALLE", "Alle behandlinger"),
        KodeOgNavn("KLAGE", "Klager"),
        KodeOgNavn("FEILUTBETALING", "Feilutbetalinger"),
    )
    private val behandlingstyper = mapOf(
        "KLAGE" to setOf(BehandlingType.KLAGE.kode, BehandlingType.ANKE.kode),
        "FEILUTBETALING" to setOf(BehandlingType.TILBAKEKREVING.kode, BehandlingType.REVURDERING_TILBAKEKREVING.kode),
    )
    private val område = Områder.UNGDOMSPROGRAMYTELSEN
    private val cache = Cache<LocalDate, Map<String, NyeOgFerdigstilteResponse>>(1)
    private val log = LoggerFactory.getLogger(UngNyeOgFerdigstilteService::class.java)
    private val datoformat = DateTimeFormatter.ofPattern("dd.MM")

    override fun hentCachetVerdi(gruppe: String): NyeOgFerdigstilteResponse {
        require(grupper.any { it.kode == gruppe }) { "Gruppen finnes ikke for ungdomsprogramytelsen" }
        val dato = LocalDate.now()
        return cache.get(dato)?.value?.getValue(gruppe) ?: NyeOgFerdigstilteResponse(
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

    private fun hentFraDatabase(dato: LocalDate): Map<String, NyeOgFerdigstilteResponse> {
        val dager = sisteSjuDager(dato)
        val nye = dager.map { dag ->
            antallPerBehandlingstype(FeltverdiOppgavefilter(
                område, UngdomsprogramytelsenFelter.Sak.MOTTATT_DATO.id,
                EksternFeltverdiOperator.EQUALS, listOf(dag.toString()),
            ))
        }
        val ferdigstilte = dager.map { dag ->
            antallPerBehandlingstype(
                FeltverdiOppgavefilter(null, "oppgavestatus", EksternFeltverdiOperator.EQUALS, listOf(Oppgavestatus.LUKKET.kode)),
                FeltverdiOppgavefilter(null, "ferdigstiltDato", EksternFeltverdiOperator.EQUALS, listOf(dag.toString())),
            )
        }
        val oppdatert = LocalDateTime.now()
        return grupper.associate { gruppe ->
            fun List<Map<String?, Long>>.antallPerDag() = map { antall ->
                Math.toIntExact(
                    antall.filterKeys { gruppe.kode == "ALLE" || it in behandlingstyper.getValue(gruppe.kode) }.values.sum()
                )
            }
            gruppe.kode to NyeOgFerdigstilteResponse(
                oppdatertTidspunkt = oppdatert,
                grupper = grupper,
                kolonner = dager.map { it.format(datoformat) },
                serier = listOf(
                    NyeOgFerdigstilteSerie("Nye", nye.antallPerDag()),
                    NyeOgFerdigstilteSerie("Ferdigstilte", ferdigstilte.antallPerDag()),
                ),
            )
        }
    }

    private fun sisteSjuDager(dato: LocalDate): List<LocalDate> = dato.minusDays(6).datesUntil(dato.plusDays(1)).toList()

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
