package no.nav.k9.los.nøkkeltall

import io.mockk.Called
import io.mockk.clearMocks
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import no.nav.k9.los.domeneadaptere.eventtiloppgave.avp.kodeverk.AvpOppgavetypenavn
import no.nav.k9.los.nøkkeltall.avdelingsleder.statusfordeling.AktivitetspengerStatusFordelingService
import no.nav.k9.los.nøkkeltall.avdelingsleder.statusfordeling.K9StatusFordelingService
import no.nav.k9.los.nøkkeltall.avdelingsleder.statusfordeling.StatusFordelingService
import no.nav.k9.los.nøkkeltall.avdelingsleder.statusfordeling.UngStatusFordelingService
import no.nav.k9.los.oppgavedefinisjon.Oppgavestatus
import no.nav.k9.los.oppgavedefinisjon.omraade.Områder
import no.nav.k9.los.oppgaveuthenting.query.OppgaveQueryService
import no.nav.k9.los.oppgaveuthenting.query.QueryRequest
import no.nav.k9.los.oppgaveuthenting.query.QueryTilgang
import no.nav.k9.los.oppgaveuthenting.query.dto.query.Aggregeringsfunksjon
import no.nav.k9.los.oppgaveuthenting.query.dto.query.FeltverdiOppgavefilter
import no.nav.k9.los.oppgaveuthenting.query.dto.query.OppgaveQuery
import no.nav.k9.los.oppgaveuthenting.query.dto.resultat.Aggregertverdi
import no.nav.k9.los.oppgaveuthenting.query.dto.resultat.OppgaveQueryRad
import no.nav.k9.los.oppgaveuthenting.query.dto.resultat.Oppgavefeltverdi
import no.nav.k9.los.oppgaveuthenting.query.mapping.EksternFeltverdiOperator
import no.nav.ung.kodeverk.behandling.BehandlingType
import org.junit.jupiter.api.Test
import kotlin.test.assertEquals
import kotlin.test.assertSame
import kotlin.test.assertTrue

class StatusFordelingServiceTest {
    private val queryService = mockk<OppgaveQueryService>()
    private val k9 = K9StatusFordelingService(queryService)
    private val aktivitetspenger = AktivitetspengerStatusFordelingService(queryService)
    private val service = StatusFordelingService(k9, aktivitetspenger, UngStatusFordelingService(queryService))
    private val del1 = AvpOppgavetypenavn.AKTIVITETSPENGERORDINÆRDEL1.kode
    private val del2 = AvpOppgavetypenavn.AKTIVITETSPENGERORDINÆRDEL2.kode

    @Test
    fun `aktivitetspenger teller samlet og per Nav-enhet med tilsvarende kildespørringer`() {
        val forespørsler = mutableListOf<QueryRequest>()
        every { queryService.query(capture(forespørsler), any()) } answers {
            val query = firstArg<QueryRequest>().oppgaveQuery
            when {
                query.filtere.filterIsInstance<FeltverdiOppgavefilter>().any { it.kode == "behandlingTypekode" } -> emptyList()
                query.filterOrNull("oppgavetype")?.verdi == listOf(del1) -> listOf(rad(Oppgavestatus.AAPEN, 2), rad(Oppgavestatus.VENTER, 3))
                query.filterOrNull("oppgavetype")?.verdi == listOf(del2) -> listOf(rad(Oppgavestatus.AAPEN, 7), rad(Oppgavestatus.UAVKLART, 5))
                else -> listOf(rad(Oppgavestatus.AAPEN, 9), rad(Oppgavestatus.VENTER, 3), rad(Oppgavestatus.UAVKLART, 5))
            }
        }

        val kort = service.hentVerdi(Områder.AKTIVITETSPENGER, kode6 = false).tall

        assertEquals(listOf(
            KodeOgNavn("BEHANDLINGER", "Behandlinger"),
            KodeOgNavn("NAVKONTOR", "Nav-kontor"),
            KodeOgNavn("NAVFORVALTNING", "Nav-forvaltning"),
        ), kort.map { it.tittel })
        assertEquals(listOf(17L, 5L, 12L), kort.map { it.bunnlinje.verdi })
        assertEquals(listOf(9L, 2L, 7L), kort.map { it.topplinje.verdi })
        assertEquals(listOf("venter"), kort[1].linjer.map { it.visningsnavn })
        assertEquals(listOf("uavklart"), kort[2].linjer.map { it.visningsnavn })
        assertTrue(forespørsler.all { it.område == Områder.AKTIVITETSPENGER && it.tilgang == QueryTilgang.UTEN_KODE6 })

        kort.forEachIndexed { indeks, statuskort ->
            val forespørsel = forespørsler[indeks].oppgaveQuery
            assertEquals(forespørsel.filtere, statuskort.bunnlinje.kildespørring.filtere)
            (listOf(statuskort.topplinje, statuskort.bunnlinje) + statuskort.linjer).forEach { linje ->
                assertEquals(forespørsel.filterOrNull("oppgavetype"), linje.kildespørring.filterOrNull("oppgavetype"))
                assertTrue(linje.kildespørring.filtere.none { it is FeltverdiOppgavefilter && it.kode == "personbeskyttelse" })
                assertTrue(linje.kildespørring.select.isEmpty())
            }
            assertEquals(EksternFeltverdiOperator.EQUALS, statuskort.topplinje.kildespørring.filter("oppgavestatus").operator)
            assertEquals(listOf(Oppgavestatus.AAPEN.kode), statuskort.topplinje.kildespørring.filter("oppgavestatus").verdi)
        }
    }

    @Test
    fun `tomme kort utelates mens kort med bare ventende oppgaver beholder åpne lik null`() {
        every { queryService.query(any(), any()) } answers {
            val query = firstArg<QueryRequest>().oppgaveQuery
            if (query.filterOrNull("oppgavetype")?.verdi == listOf(del2) || query.filterOrNull("behandlingTypekode") != null) emptyList()
            else listOf(rad(Oppgavestatus.VENTER, 4))
        }

        val kort = aktivitetspenger.hentVerdi(kode6 = false).tall

        assertEquals(listOf("BEHANDLINGER", "NAVKONTOR"), kort.map { it.tittel.kode })
        assertTrue(kort.all { it.topplinje.verdi == 0L && it.bunnlinje.verdi == 4L })
    }

    @Test
    fun `cache er adskilt mellom områder og kode6 og kan oppdateres`() {
        val forespørsler = mutableListOf<QueryRequest>()
        every { queryService.query(capture(forespørsler), any()) } returns emptyList()
        every { queryService.queryForAntall(any(), any()) } returns 0L

        val utenKode6 = service.hentVerdi(Områder.AKTIVITETSPENGER, false)
        val medKode6 = service.hentVerdi(Områder.AKTIVITETSPENGER, true)
        val k9Verdi = service.hentVerdi(Områder.K9, false)

        assertTrue(forespørsler.any { it.område == Områder.AKTIVITETSPENGER && it.tilgang == QueryTilgang.KUN_KODE6 })
        assertTrue(forespørsler.any { it.område == Områder.K9 })

        clearMocks(queryService, answers = false)
        assertSame(utenKode6, service.hentVerdi(Områder.AKTIVITETSPENGER, false))
        assertSame(medKode6, service.hentVerdi(Områder.AKTIVITETSPENGER, true))
        assertSame(k9Verdi, service.hentVerdi(Områder.K9, false))
        verify { queryService wasNot Called }

        service.oppdaterCache(Områder.AKTIVITETSPENGER, false)
        verify(atLeast = 1) { queryService.query(any(), any()) }

        clearMocks(queryService, answers = false)
        val oppdatert = service.hentVerdi(Områder.AKTIVITETSPENGER, false)
        assertTrue(oppdatert !== utenKode6)
        assertSame(oppdatert, service.hentVerdi(Områder.AKTIVITETSPENGER, false))
        assertSame(medKode6, service.hentVerdi(Områder.AKTIVITETSPENGER, true))
        assertSame(k9Verdi, service.hentVerdi(Områder.K9, false))
        verify { queryService wasNot Called }
    }

    @Test
    fun `UNG viser samlet kort, klager og feilutbetalinger og skiller kode6 i spørring og cache`() {
        val forespørsler = mutableListOf<QueryRequest>()
        every { queryService.query(capture(forespørsler), any()) } answers {
            val request = firstArg<QueryRequest>()
            val behandlingstyper = request.oppgaveQuery.filterOrNull("behandlingTypekode")?.verdi
            when {
                request.tilgang == QueryTilgang.SYSTEM -> error("Statusfordeling skal bruke oppgavestyrerens tilgang")
                request.tilgang == QueryTilgang.KUN_KODE6 -> emptyList()
                behandlingstyper == null -> listOf(
                    rad(Oppgavestatus.AAPEN, 2), rad(Oppgavestatus.VENTER, 3), rad(Oppgavestatus.UAVKLART, 1),
                )
                BehandlingType.KLAGE.kode in behandlingstyper -> listOf(rad(Oppgavestatus.VENTER, 1))
                else -> listOf(rad(Oppgavestatus.AAPEN, 2))
            }
        }
        val område = Områder.UNGDOMSPROGRAMYTELSEN
        val utenKode6 = service.hentVerdi(område, false)
        val medKode6 = service.hentVerdi(område, true)
        val kort = utenKode6.tall

        assertEquals(listOf(
            KodeOgNavn("BEHANDLINGER", "Behandlinger"),
            KodeOgNavn("KLAGE", "Klager"),
            KodeOgNavn("FEILUTBETALING", "Feilutbetalinger"),
        ), kort.map { it.tittel })
        assertEquals(listOf(6L, 1L, 2L), kort.map { it.bunnlinje.verdi })
        val samlet = kort.first()
        val statuslinjer = listOf(samlet.topplinje) + samlet.linjer
        assertEquals(listOf(2L, 3L, 1L), statuslinjer.map { it.verdi })
        val statuser = listOf(Oppgavestatus.AAPEN, Oppgavestatus.VENTER, Oppgavestatus.UAVKLART).map { it.kode }
        assertEquals(statuser, statuslinjer.map { it.kildespørring.filter("oppgavestatus").verdi.single() })
        assertEquals(statuser, samlet.bunnlinje.kildespørring.filter("oppgavestatus").verdi)
        assertEquals(listOf("venter"), kort[1].linjer.map { it.visningsnavn })
        assertTrue(kort[2].linjer.isEmpty())
        assertEquals(
            listOf(BehandlingType.KLAGE.kode, BehandlingType.ANKE.kode),
            kort[1].bunnlinje.kildespørring.filter("behandlingTypekode").verdi,
        )
        assertEquals(
            listOf(BehandlingType.TILBAKEKREVING.kode, BehandlingType.REVURDERING_TILBAKEKREVING.kode),
            kort[2].topplinje.kildespørring.filter("behandlingTypekode").verdi,
        )
        assertTrue(medKode6.tall.isEmpty())
        assertSame(utenKode6, service.hentVerdi(område, false))
        assertSame(medKode6, service.hentVerdi(område, true))
        assertEquals(List(3) { QueryTilgang.UTEN_KODE6 } + List(3) { QueryTilgang.KUN_KODE6 }, forespørsler.map { it.tilgang })
        assertTrue(forespørsler.all { it.område == område })
        kort.forEachIndexed { indeks, statuskort ->
            assertEquals(forespørsler[indeks].oppgaveQuery.filtere, statuskort.bunnlinje.kildespørring.filtere)
        }
    }

    @Test
    fun `K9 beholder sine seks statuskort og egen klagefordeling`() {
        every { queryService.query(any(), any()) } returns listOf(
            rad(Oppgavestatus.AAPEN, 2), rad(Oppgavestatus.VENTER, 3), rad(Oppgavestatus.UAVKLART, 1),
        )
        every { queryService.queryForAntall(any(), any()) } returns 2L

        val kort = service.hentVerdi(Områder.K9, false).tall

        assertEquals(listOf("BEHANDLINGER", "FØRSTEGANG", "REVURDERING", "FEILUTBETALING", "KLAGE", "PUNSJ"), kort.map { it.tittel.kode })
        assertTrue(kort.all { it.bunnlinje.verdi == 6L })
        assertEquals(listOf("venter Kabal", "venter annet", "uavklart"), kort[4].linjer.map { it.visningsnavn })
        assertEquals(listOf(2L, 1L, 1L), kort[4].linjer.map { it.verdi })
        assertTrue(kort.flatMap { listOf(it.topplinje, it.bunnlinje) + it.linjer }.all { linje ->
            linje.kildespørring.filtere.none { it is FeltverdiOppgavefilter && it.kode == "personbeskyttelse" }
        })
    }

    private fun OppgaveQuery.filter(kode: String) = filtere.filterIsInstance<FeltverdiOppgavefilter>().single { it.kode == kode }
    private fun OppgaveQuery.filterOrNull(kode: String) = filtere.filterIsInstance<FeltverdiOppgavefilter>().singleOrNull { it.kode == kode }

    private fun rad(status: Oppgavestatus, antall: Long) = OppgaveQueryRad(
        feltverdier = listOf(Oppgavefeltverdi(null, "oppgavestatus", status.kode)),
        aggregeringer = listOf(Aggregertverdi(Aggregeringsfunksjon.ANTALL, null, null, antall)),
    )
}
