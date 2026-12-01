package no.nav.k9.los.domeneadaptere.k9.eventmottak

import assertk.assertThat
import assertk.assertions.isEqualTo
import com.fasterxml.jackson.module.kotlin.readValue
import no.nav.k9.kodeverk.behandling.aksjonspunkt.AksjonspunktStatus
import no.nav.k9.los.AbstractK9LosIntegrationTest
import no.nav.k9.los.domeneadaptere.eventtiloppgave.k9.K9Områdesetup
import no.nav.k9.los.domeneadaptere.eventmottak.k9.tilbakekrav.K9TilbakeEventDto
import no.nav.k9.los.domeneadaptere.eventmottak.k9.tilbakekrav.K9TilbakeEventHandler
import no.nav.k9.los.infrastruktur.db.TransactionalManager
import no.nav.k9.los.infrastruktur.utils.LosObjectMapper
import no.nav.k9.los.domeneadaptere.eventtiloppgave.k9.kodeverk.K9FagsakYtelseType
import no.nav.k9.los.oppgavedefinisjon.Oppgavestatus
import no.nav.k9.los.oppgavedefinisjon.omraade.Områder
import no.nav.k9.los.oppgaveuthenting.query.OppgaveQueryService
import no.nav.k9.los.oppgaveuthenting.query.QueryRequest
import no.nav.k9.los.oppgaveuthenting.query.QueryTilgang
import no.nav.k9.los.oppgaveuthenting.query.dto.query.OppgaveQuery
import no.nav.k9.los.oppgaveuthenting.query.dto.query.FeltverdiOppgavefilter
import no.nav.k9.los.oppgaveuthenting.query.mapping.EksternFeltverdiOperator
import no.nav.k9.los.oppgaveuthenting.OppgaveRepository
import org.intellij.lang.annotations.Language
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.koin.test.get


class K9TilbakeEventHandlerTest : AbstractK9LosIntegrationTest() {

    lateinit var k9TilbakeEventHandler: K9TilbakeEventHandler
    lateinit var oppgaveRepository: OppgaveRepository
    lateinit var oppgaveQueryService: OppgaveQueryService
    lateinit var transactionalManager: TransactionalManager

    @BeforeEach
    fun setup() {
        get<K9Områdesetup>().setup()
        k9TilbakeEventHandler = get<K9TilbakeEventHandler>()
        oppgaveRepository = get<OppgaveRepository>()
        oppgaveQueryService = get<OppgaveQueryService>()
        transactionalManager = get<TransactionalManager>()
    }

    private fun hentOppgaveForEksternId(eksternId: String): no.nav.k9.los.oppgaveuthenting.Oppgave? {
        return transactionalManager.transaction { tx ->
            oppgaveRepository.hentNyesteOppgaveForEksternIdHvisFinnes(tx, Områder.K9, eksternId)
        }
    }

    private fun deserialiser(json: String): K9TilbakeEventDto =
        LosObjectMapper.instance.readValue<K9TilbakeEventDto>(json)

    @Test
    fun `Skal sette oppgave til VENTER når behandlingen har aktivt autopunkt`() {
        val json = lagK9TilbakeEvent(
            K9FagsakYtelseType.OMSORGSPENGER,
            mapOf(
                "5030" to AksjonspunktStatus.UTFØRT,
                "7002" to AksjonspunktStatus.UTFØRT,
                "7001" to AksjonspunktStatus.OPPRETTET,
                "7003" to AksjonspunktStatus.OPPRETTET
            ))

        val event = deserialiser(json)

        k9TilbakeEventHandler.prosesser(event)

        val oppgaveV3 = hentOppgaveForEksternId("29cbdc33-0e59-4559-96a8-c2154bf17e5a")
        assertThat(oppgaveV3!!.status).isEqualTo(Oppgavestatus.VENTER)
    }

    @Test
    fun `Skal ikke lage oppgave for FRISINN`() {
        val json = lagK9TilbakeEvent(
            K9FagsakYtelseType.FRISINN,
            mapOf(
                "7003" to AksjonspunktStatus.UTFØRT,
                "5004" to AksjonspunktStatus.OPPRETTET
            )
        )

        val event = deserialiser(json)

        k9TilbakeEventHandler.prosesser(event)

        val antall = oppgaveQueryService.queryForAntall(
            QueryRequest(
                QueryTilgang.SYSTEM,
                Områder.K9,
                OppgaveQuery(
                    listOf(
                        FeltverdiOppgavefilter(Områder.K9, "behandlingUuid", EksternFeltverdiOperator.EQUALS, listOf("29cbdc33-0e59-4559-96a8-c2154bf17e5a")),
                    )
                )
            )
        )
        assertThat(antall).isEqualTo(0L)
    }

    @Test
    fun `Skal lage oppgave for PSB`() {
        val json = lagK9TilbakeEvent(
            K9FagsakYtelseType.PLEIEPENGER_SYKT_BARN,
            mapOf(
                "7003" to AksjonspunktStatus.UTFØRT,
                "5004" to AksjonspunktStatus.OPPRETTET
            )
        )

        val event = deserialiser(json)

        k9TilbakeEventHandler.prosesser(event)

        val oppgaveV3 = hentOppgaveForEksternId("29cbdc33-0e59-4559-96a8-c2154bf17e5a")
        assertThat(oppgaveV3!!.status).isEqualTo(Oppgavestatus.AAPEN)
    }

    @Test
    fun `Støtte tilbakekreving med beslutter aksjonspunkt`() {

        val json = lagK9TilbakeEvent(
            K9FagsakYtelseType.PLEIEPENGER_SYKT_BARN,
            mapOf(
                "7002" to AksjonspunktStatus.UTFØRT,
                "7003" to AksjonspunktStatus.UTFØRT,
                "5002" to AksjonspunktStatus.UTFØRT,
                "5003" to AksjonspunktStatus.UTFØRT,
                "5004" to AksjonspunktStatus.UTFØRT,
                "5005" to AksjonspunktStatus.OPPRETTET
            )
        )

        val event = deserialiser(json)

        k9TilbakeEventHandler.prosesser(event)

        val oppgaveV3 = hentOppgaveForEksternId("29cbdc33-0e59-4559-96a8-c2154bf17e5a")
        assertThat(oppgaveV3!!.status).isEqualTo(Oppgavestatus.AAPEN)
    }

    fun lagK9TilbakeEvent(ytelsetype: K9FagsakYtelseType, aksjonspunkter: Map<String, AksjonspunktStatus>): String {
        val aksjonspunkString = aksjonspunkter
            .map { (aksjonspunkt, status) -> "\"$aksjonspunkt\": \"${status.kode}\"" }
            .joinToString(",")
        @Language("JSON") val json =
            """{
          "eksternId": "29cbdc33-0e59-4559-96a8-c2154bf17e5a",
          "fagsystem": "K9TILBAKE",
          "saksnummer": "63P3S",
          "aktørId": "1073276027910",
          "behandlingId": null,
          "eventTid": "2020-09-11T11:50:51.189546",
          "eventHendelse": "AKSJONSPUNKT_OPPRETTET",
          "behandlinStatus": null,
          "behandlingStatus": "UTRED",
          "behandlingSteg": "FAKTFEILUTSTEG",
          "behandlendeEnhet": "4863",
          "ytelseTypeKode": "${ytelsetype.kode}",
          "behandlingTypeKode": "BT-007",
          "opprettetBehandling": "2020-09-11T11:50:49.025",
          "aksjonspunktKoderMedStatusListe": {$aksjonspunkString},
          "href": "/k9/tilbake/fagsak/63P3S/behandling/202/?punkt=default&fakta=default",
          "førsteFeilutbetaling": "2020-06-01",
          "feilutbetaltBeløp": 616,
          "ansvarligSaksbehandlerIdent": null
        }   """

        return json
    }
}
