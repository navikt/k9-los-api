package no.nav.k9.los.domeneadaptere.avstemming.k9

import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import no.nav.k9.los.ManglerFlerområde
import no.nav.k9.los.domeneadaptere.avstemming.k9.punsj.PunsjAvstemmer
import no.nav.k9.los.domeneadaptere.avstemming.k9.punsj.systemklient.PunsjAvstemmingsklient
import no.nav.k9.los.domeneadaptere.avstemming.k9.saksbehandling.Behandlingstilstand
import no.nav.k9.los.domeneadaptere.avstemming.k9.saksbehandling.SakAvstemmer
import no.nav.k9.los.domeneadaptere.eventlager.Fagsystem
import no.nav.k9.los.domeneadaptere.avstemming.k9.saksbehandling.systemklient.SakAvstemmingsklient
import no.nav.k9.los.infrastruktur.abac.IPepClient
import no.nav.k9.los.infrastruktur.abac.cache.PepCacheRepository
import no.nav.k9.los.infrastruktur.idtoken.IIdToken
import no.nav.k9.los.infrastruktur.utils.IkkeImplementertException
import no.nav.k9.los.oppgavedefinisjon.Oppgavestatus
import no.nav.k9.los.oppgavedefinisjon.omraade.Områder
import no.nav.k9.los.oppgaveuthenting.query.OppgaveQueryService
import no.nav.k9.los.oppgaveuthenting.query.QueryRequest
import no.nav.k9.los.oppgaveuthenting.query.QueryTilgang
import no.nav.k9.los.oppgaveuthenting.query.dto.query.FeltverdiOppgavefilter
import no.nav.k9.los.oppgaveuthenting.query.dto.query.OppgaveQuery
import no.nav.k9.los.oppgaveuthenting.query.mapping.EksternFeltverdiOperator
import no.nav.k9.los.oppgaveuthenting.Oppgave
import no.nav.sif.abac.kontrakt.abac.Diskresjonskode
import org.slf4j.LoggerFactory

class AvstemmingsTjeneste(
    private val oppgaveQueryService: OppgaveQueryService,
    private val k9SakAvstemmingsklient: SakAvstemmingsklient,
    private val k9KlageAvstemmingsklient: SakAvstemmingsklient,
    private val k9PunsjAvstemmingsklient: PunsjAvstemmingsklient,
    private val pepCacheRepository: PepCacheRepository,
    private val pepClient: IPepClient,
) {
    private val log = LoggerFactory.getLogger(AvstemmingsTjeneste::class.java)

    suspend fun avstem(fagsystem: Fagsystem, idToken: IIdToken, kode6: Boolean): Avstemmingsrapport {
        log.info("Starter avstemming for fagsystem: $fagsystem")
        val tilgang = QueryTilgang.fraBoolean(kode6)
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
                    val åpneOppgaverDeferred = async { oppgaveQueryService.queryForOppgave(QueryRequest(
                        tilgang,
                        @ManglerFlerområde Områder.K9,
                        query
                    )) }
                    val åpneBehandlingerDeferred = async { k9SakAvstemmingsklient.hentÅpneBehandlinger(idToken) }
                    åpneOppgaver = åpneOppgaverDeferred.await()
                    åpneBehandlinger = åpneBehandlingerDeferred.await()
                }
                SakAvstemmer.regnUtDiff(Fagsystem.K9SAK, filtrerBehandlinger(åpneBehandlinger, kode6), åpneOppgaver)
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
                val åpneOppgaver = oppgaveQueryService.queryForOppgave(QueryRequest(tilgang, @ManglerFlerområde Områder.K9, query))
                SakAvstemmer.regnUtDiff(Fagsystem.K9KLAGE, filtrerBehandlinger(åpneBehandlinger, kode6), åpneOppgaver)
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
                val åpnePunsjOppgaver = oppgaveQueryService.queryForOppgave(QueryRequest(tilgang, Områder.K9, query))
                val kode6Status = pepCacheRepository.hentKode6Status(Områder.K9, uferdigeJournalposter.map { it.eksternId }.toSet())
                // Kildesystemet gir oss ingen personidentifikator for journalposter uten cache-rad.
                val journalposterMedTilgang = uferdigeJournalposter.filter { kode6Status[it.eksternId] == kode6 }

                PunsjAvstemmer.regnUtDiff(journalposterMedTilgang, åpnePunsjOppgaver)
            }
            Fagsystem.UNGSAK, Fagsystem.UNGTILBAKE -> throw IkkeImplementertException("Fagsystem $fagsystem is not implemented yet")
        }
    }

    private suspend fun filtrerBehandlinger(behandlinger: List<Behandlingstilstand>, kode6: Boolean): List<Behandlingstilstand> {
        val cache = pepCacheRepository.hentKode6Status(Områder.K9, behandlinger.map { it.eksternId }.toSet())
        val kode6PerSaksnummer = mutableMapOf<String, Boolean>()
        return behandlinger.filter { behandling ->
            val skjermet = cache[behandling.eksternId] ?: kode6PerSaksnummer.getOrPut(behandling.saksnummer) {
                Diskresjonskode.KODE6 in pepClient.diskresjonskoderForSak(behandling.saksnummer, Områder.K9)
            }
            skjermet == kode6
        }
    }
}
