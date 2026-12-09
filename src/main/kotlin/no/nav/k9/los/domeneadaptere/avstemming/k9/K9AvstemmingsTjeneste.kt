package no.nav.k9.los.domeneadaptere.avstemming.k9

import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import no.nav.k9.los.ManglerFlerområde
import no.nav.k9.los.domeneadaptere.avstemming.k9.punsj.PunsjAvstemmer
import no.nav.k9.los.domeneadaptere.avstemming.k9.punsj.systemklient.PunsjAvstemmingsklient
import no.nav.k9.los.domeneadaptere.avstemming.k9.saksbehandling.Behandlingstilstand
import no.nav.k9.los.domeneadaptere.avstemming.k9.saksbehandling.SakAvstemmer
import no.nav.k9.los.domeneadaptere.avstemming.k9.saksbehandling.systemklient.SakAvstemmingsklient
import no.nav.k9.los.domeneadaptere.eventlager.Fagsystem
import no.nav.k9.los.infrastruktur.idtoken.IIdToken
import no.nav.k9.los.infrastruktur.utils.IkkeImplementertException
import no.nav.k9.los.oppgavedefinisjon.Oppgavestatus
import no.nav.k9.los.oppgavedefinisjon.omraade.Områder
import no.nav.k9.los.oppgaveuthenting.Oppgave
import no.nav.k9.los.oppgaveuthenting.query.OppgaveQueryService
import no.nav.k9.los.oppgaveuthenting.query.QueryRequest
import no.nav.k9.los.oppgaveuthenting.query.QueryTilgang
import no.nav.k9.los.oppgaveuthenting.query.dto.query.FeltverdiOppgavefilter
import no.nav.k9.los.oppgaveuthenting.query.dto.query.OppgaveQuery
import no.nav.k9.los.oppgaveuthenting.query.mapping.EksternFeltverdiOperator
import org.slf4j.LoggerFactory

class AvstemmingsTjeneste(
    private val oppgaveQueryService: OppgaveQueryService,
    private val k9SakAvstemmingsklient: SakAvstemmingsklient,
    private val k9KlageAvstemmingsklient: SakAvstemmingsklient,
    private val k9PunsjAvstemmingsklient: PunsjAvstemmingsklient,
) {
    private val log = LoggerFactory.getLogger(AvstemmingsTjeneste::class.java)

    suspend fun avstem(fagsystem: Fagsystem, idToken: IIdToken): Avstemmingsrapport {
        log.info("Starter avstemming for fagsystem: $fagsystem")
        return when (fagsystem) {
            Fagsystem.K9SAK -> {
                val query = OppgaveQuery(
                    filtere = listOf(
                        FeltverdiOppgavefilter(
                            null,
                            "oppgavetype",
                            operator = EksternFeltverdiOperator.EQUALS,
                            verdi = listOf("k9sak"),
                        ),
                        FeltverdiOppgavefilter(
                            null,
                            "oppgavestatus",
                            operator = EksternFeltverdiOperator.IN,
                            verdi = listOf(Oppgavestatus.AAPEN, Oppgavestatus.VENTER, Oppgavestatus.UAVKLART),
                        )
                    )
                )
                var åpneOppgaver: List<Oppgave>
                var åpneBehandlinger: List<Behandlingstilstand>
                coroutineScope {
                    val åpneOppgaverDeferred = async {
                        oppgaveQueryService.queryForOppgave(
                            QueryRequest(
                                QueryTilgang.SYSTEM,
                                @ManglerFlerområde Områder.K9,
                                query
                            )
                        )
                    }
                    val åpneBehandlingerDeferred = async { k9SakAvstemmingsklient.hentÅpneBehandlinger(idToken) }
                    åpneOppgaver = åpneOppgaverDeferred.await()
                    åpneBehandlinger = åpneBehandlingerDeferred.await()
                }
                SakAvstemmer.regnUtDiff(Fagsystem.K9SAK, åpneBehandlinger, åpneOppgaver)
            }

            Fagsystem.K9KLAGE -> {
                log.info("Henter åpne behandlinger fra K9Klage")
                val åpneBehandlinger = k9KlageAvstemmingsklient.hentÅpneBehandlinger(idToken)
                log.info("Mottatt åpne behandlinger fra K9Klage")

                val query = OppgaveQuery(
                    filtere = listOf(
                        FeltverdiOppgavefilter(
                            null,
                            "oppgavetype",
                            operator = EksternFeltverdiOperator.EQUALS,
                            verdi = listOf("k9klage"),
                        ),
                        FeltverdiOppgavefilter(
                            null,
                            "oppgavestatus",
                            operator = EksternFeltverdiOperator.IN,
                            verdi = listOf(Oppgavestatus.AAPEN, Oppgavestatus.VENTER, Oppgavestatus.UAVKLART),
                        )
                    )
                )
                val åpneOppgaver =
                    oppgaveQueryService.queryForOppgave(QueryRequest(QueryTilgang.SYSTEM, @ManglerFlerområde Områder.K9, query))
                SakAvstemmer.regnUtDiff(Fagsystem.K9KLAGE, åpneBehandlinger, åpneOppgaver)
            }

            Fagsystem.K9TILBAKE -> throw IkkeImplementertException()
            Fagsystem.PUNSJ -> {
                log.info("Henter åpne behandlinger fra K9Punsj")
                val uferdigeJournalposter = k9PunsjAvstemmingsklient.hentUferdigeJournalposter()
                log.info("Mottatt åpne behandlinger fra K9Punsj")

                val query = OppgaveQuery(
                    filtere = listOf(
                        FeltverdiOppgavefilter(
                            null,
                            "oppgavetype",
                            operator = EksternFeltverdiOperator.EQUALS,
                            verdi = listOf("k9punsj"),
                        ),
                        FeltverdiOppgavefilter(
                            null,
                            "oppgavestatus",
                            operator = EksternFeltverdiOperator.IN,
                            verdi = listOf(Oppgavestatus.AAPEN, Oppgavestatus.VENTER, Oppgavestatus.UAVKLART),
                        )
                    )
                )
                val åpnePunsjOppgaver = oppgaveQueryService.queryForOppgave( QueryRequest(QueryTilgang.SYSTEM, Områder.K9, query))

                PunsjAvstemmer.regnUtDiff(uferdigeJournalposter, åpnePunsjOppgaver)
            }

            Fagsystem.UNGSAK, Fagsystem.UNGTILBAKE -> throw IkkeImplementertException("Fagsystem $fagsystem is not implemented yet")
        }
    }
}
