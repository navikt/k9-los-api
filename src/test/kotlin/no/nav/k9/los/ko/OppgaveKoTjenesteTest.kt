package no.nav.k9.los.ko

import assertk.assertThat
import assertk.assertions.containsExactly
import assertk.assertions.hasSize
import assertk.assertions.isEqualTo
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.runBlocking
import no.nav.k9.los.infrastruktur.abac.Action
import no.nav.k9.los.infrastruktur.abac.IPepClient
import no.nav.k9.los.infrastruktur.db.TransactionalManager
import no.nav.k9.los.infrastruktur.idtoken.IdTokenLocal
import no.nav.k9.los.infrastruktur.pdl.IPdlService
import no.nav.k9.los.ko.db.OppgaveKoRepository
import no.nav.k9.los.ko.dto.OppgaveIKøDto
import no.nav.k9.los.ko.dto.OppgaveKo
import no.nav.k9.los.ko.dto.OppgaverIKøDto
import no.nav.k9.los.kodeverk.BehandlingType
import no.nav.k9.los.oppgavedefinisjon.Oppgavestatus
import no.nav.k9.los.oppgavedefinisjon.feltdefinisjon.FeltdefinisjonTjeneste
import no.nav.k9.los.oppgavedefinisjon.feltdefinisjon.Synlighet
import no.nav.k9.los.oppgavedefinisjon.omraade.Område
import no.nav.k9.los.oppgavedefinisjon.omraade.Områder
import no.nav.k9.los.oppgavedefinisjon.oppgavetype.Oppgavetype
import no.nav.k9.los.oppgaveuthenting.query.Avgrensning
import no.nav.k9.los.oppgaveuthenting.query.OppgaveQueryService
import no.nav.k9.los.oppgaveuthenting.query.QueryRequest
import no.nav.k9.los.oppgaveuthenting.query.QueryTilgang
import no.nav.k9.los.oppgaveuthenting.query.dto.query.EnkelOrderFelt
import no.nav.k9.los.oppgaveuthenting.query.dto.query.EnkelSelectFelt
import no.nav.k9.los.oppgaveuthenting.query.dto.query.OppgaveQuery
import no.nav.k9.los.oppgaveuthenting.query.dto.resultat.Oppgavefeltverdi
import no.nav.k9.los.oppgaveuthenting.query.dto.felter.Oppgavefelt as QueryFelt
import no.nav.k9.los.reservasjon.ReservasjonV3Tjeneste
import no.nav.k9.los.saksbehandleradmin.SaksbehandlerRepository
import no.nav.k9.los.oppgaveuthenting.Oppgave
import no.nav.k9.los.oppgaveuthenting.Oppgavefelt
import no.nav.k9.los.oppgaveuthenting.sammendrag.OppgaveSammendragDtoBuilder
import no.nav.k9.los.oppgaveuthenting.sammendrag.KodeOgNavnDto
import no.nav.k9.los.oppgaveuthenting.sammendrag.OppgaveSammendragDto
import no.nav.k9.los.oppgaveuthenting.OppgaveNøkkelDto
import org.junit.jupiter.api.Test
import java.time.LocalDateTime

class OppgaveKoTjenesteTest {

    @Test
    fun `hentOppgaverFraKøSammendrag bruker paginering og felles builder etter pep-filtrering`() = runBlocking {
        verifiserSammendragMedPaginering(limit = 10, offset = 0)
        verifiserSammendragMedPaginering(limit = 100, offset = 25)
    }

    private suspend fun verifiserSammendragMedPaginering(limit: Long, offset: Long) {
        val oppgaveKoRepository = mockk<OppgaveKoRepository>()
        val oppgaveQueryService = mockk<OppgaveQueryService>()
        val pepClient = mockk<IPepClient>()
        val builder = mockk<OppgaveSammendragDtoBuilder>()
        val oppgave = oppgave("med-tilgang", "SAK-1")
        val kø = OppgaveKo(
            id = 1L,
            versjon = 1L,
            tittel = "Testkø",
            beskrivelse = "",
            oppgaveQuery = OppgaveQuery(filtere = emptyList(), order = emptyList()),
            frittValgAvOppgave = false,
            saksbehandlerIds = emptyList(),
            saksbehandlere = emptyList(),
            endretTidspunkt = null,
            skjermet = false,
            område = Områder.K9,
        )
        val sammendrag = OppgaveSammendragDto(
            oppgaveNøkkel = OppgaveNøkkelDto(oppgave),
            reservasjonsnøkkel = oppgave.reservasjonsnøkkel,
            person = null,
            ytelse = null,
            behandlingstype = null,
            saksnummer = "SAK-1",
            journalpostId = null,
            fagsakÅr = null,
            opprettetTidspunkt = null,
            oppgavestatus = KodeOgNavnDto("AAPEN", "Åpen"),
            behandlingsstatus = null,
            oppgavebehandlingsUrl = null,
            hastesak = false,
        )
        every { oppgaveKoRepository.hent(Områder.K9, false, 1L) } returns kø
        every { oppgaveQueryService.queryForOppgave(any()) } returns listOf(oppgave)
        coEvery { pepClient.harTilgangTilOppgaveV3(Områder.K9, any(), oppgave, Action.read) } returns true
        coEvery { builder.bygg(listOf(oppgave), emptyMap()) } returns listOf(sammendrag)
        val tjeneste = OppgaveKoTjeneste(
            transactionalManager = mockk<TransactionalManager>(relaxed = true),
            oppgaveKoRepository = oppgaveKoRepository,
            oppgaveQueryService = oppgaveQueryService,
            reservasjonV3Tjeneste = mockk<ReservasjonV3Tjeneste>(relaxed = true),
            saksbehandlerRepository = mockk<SaksbehandlerRepository>(relaxed = true),
            pdlService = mockk<IPdlService>(relaxed = true),
            pepClient = pepClient,
            køpåvirkendeHendelseChannel = Channel(Channel.UNLIMITED),
            feltdefinisjonTjeneste = mockk<FeltdefinisjonTjeneste>(relaxed = true),
            oppgaveSammendragDtoBuilder = builder,
        )

        val resultat = tjeneste.hentOppgaverFraKøSammendrag(Områder.K9, false, IdTokenLocal(), 1L, limit, true, offset)

        assertThat(resultat).containsExactly(sammendrag)
        verify(exactly = 1) {
            oppgaveQueryService.queryForOppgave(
                QueryRequest(QueryTilgang.UTEN_KODE6, Områder.K9, kø.oppgaveQuery, true, Avgrensning(limit, offset))
            )
        }
        coVerify(exactly = 1) { builder.bygg(listOf(oppgave), emptyMap()) }
    }

    @Test
    fun `hentOppgaverFraKø filtrerer med pep`() = runBlocking {
        val oppgaveKoRepository = mockk<OppgaveKoRepository>()
        val oppgaveQueryService = mockk<OppgaveQueryService>()
        val pepClient = mockk<IPepClient>()

        val tjeneste = OppgaveKoTjeneste(
            transactionalManager = mockk<TransactionalManager>(relaxed = true),
            oppgaveKoRepository = oppgaveKoRepository,
            oppgaveQueryService = oppgaveQueryService,
            reservasjonV3Tjeneste = mockk<ReservasjonV3Tjeneste>(relaxed = true),
            saksbehandlerRepository = mockk<SaksbehandlerRepository>(relaxed = true),
            pdlService = mockk<IPdlService>(relaxed = true),
            pepClient = pepClient,
            køpåvirkendeHendelseChannel = Channel(Channel.UNLIMITED),
            feltdefinisjonTjeneste = mockk<FeltdefinisjonTjeneste>(relaxed = true),
            oppgaveSammendragDtoBuilder = mockk<OppgaveSammendragDtoBuilder>(relaxed = true),
        )

        val kø = OppgaveKo(
            id = 1L,
            versjon = 1L,
            tittel = "Testkø",
            beskrivelse = "",
            oppgaveQuery = OppgaveQuery(filtere = emptyList(), order = listOf(EnkelOrderFelt(område = Områder.K9, kode = "mottattDato", økende = false))),
            frittValgAvOppgave = false,
            saksbehandlerIds = emptyList(),
            saksbehandlere = emptyList(),
            endretTidspunkt = null,
            skjermet = false,
            område = Områder.K9,
        )

        val utenTilgang = oppgave("uten-tilgang", "SAK-1")
        val førsteMedTilgang = oppgave("med-tilgang-1", "SAK-2")

        every { oppgaveKoRepository.hent(Områder.K9, false, 1L) } returns kø
        coEvery { pepClient.harTilgangTilKode6() } returns false
        every {
            oppgaveQueryService.queryForOppgave(
                QueryRequest(tilgang = QueryTilgang.UTEN_KODE6, oppgaveQuery = kø.oppgaveQuery,
                    fjernReserverte = true,
                    avgrensning = Avgrensning.maxAntall(2),
                    område = Områder.K9,
                )
            )
        } returns listOf(utenTilgang, førsteMedTilgang)
        coEvery { pepClient.harTilgangTilOppgaveV3(Områder.K9, any(), utenTilgang, Action.read) } returns false
        coEvery { pepClient.harTilgangTilOppgaveV3(Områder.K9, any(), førsteMedTilgang, Action.read) } returns true

        val resultat = tjeneste.hentOppgaverFraKø(
            oppgaveKoId = 1L,
            ønsketAntallOppgaver = 2L,
            område = Områder.K9,
            idToken = IdTokenLocal(),
            fjernReserverte = true,
        )

        assertThat(resultat.rader).hasSize(1)
        assertThat(resultat.rader.mapNotNull { it["id"] }).containsExactly("SAK-2")
        coVerify(exactly = 1) {
            oppgaveQueryService.queryForOppgave(
                QueryRequest(tilgang = QueryTilgang.UTEN_KODE6, oppgaveQuery = kø.oppgaveQuery,
                    fjernReserverte = true,
                    avgrensning = Avgrensning.maxAntall(2),
                    område = Områder.K9,
                )
            )
        }
    }

    @Test
    fun `køvisning returnerer sorteringsverdier bare for tilgjengelige oppgaver`() = runBlocking {
        val område = Områder.K9
        val tilgang = QueryTilgang.UTEN_KODE6
        val avgrensning = Avgrensning(10, 0)
        val kode = "mottattDato"
        val dato = "2026-01-15T11:30:00"
        val sortering = EnkelOrderFelt(område, kode, true)
        val kø = mockk<OppgaveKo>()
        val repository = mockk<OppgaveKoRepository>()
        val queryService = mockk<OppgaveQueryService>()
        val pepClient = mockk<IPepClient>()
        val builder = mockk<OppgaveSammendragDtoBuilder>()
        val tjeneste = OppgaveKoTjeneste(
            mockk(), repository, queryService, mockk(), mockk(), mockk(), pepClient, Channel(), mockk(), builder,
        )
        val skjult = oppgave("skjult", "SAK-1")
        val synlig = oppgave("synlig", "SAK-2")
        val sammendrag = mockk<OppgaveSammendragDto>()
        every { kø.id } returns 1L
        every { repository.hent(område, false, 1L) } returns kø
        every { queryService.hentAlleFelter(område, tilgang, false) } returns listOf(
            QueryFelt(område, kode, "Mottatt dato", "Timestamp", Synlighet.UNDER_STREKEN, verdiforklaringer = emptyList())
        )
        coEvery { pepClient.harTilgangTilOppgaveV3(område, any(), skjult, Action.read) } returns false
        coEvery { pepClient.harTilgangTilOppgaveV3(område, any(), synlig, Action.read) } returns true
        coEvery { builder.bygg(listOf(synlig), emptyMap()) } returns listOf(sammendrag)

        every { kø.oppgaveQuery } returns OppgaveQuery(filtere = emptyList(), order = listOf(sortering))
        every {
            queryService.queryForOppgaveMedFeltverdier(match { request ->
                val select = request.oppgaveQuery.select.singleOrNull() as? EnkelSelectFelt
                request.tilgang == tilgang && request.område == område && request.fjernReserverte &&
                    request.avgrensning == avgrensning && request.oppgaveQuery.order == listOf(sortering) &&
                    select?.område == område && select?.kode == kode
            })
        } returns listOf(
            skjult to listOf(Oppgavefeltverdi(område, kode, "2026-01-14T11:30:00")),
            synlig to listOf(Oppgavefeltverdi(område, kode, dato)),
        )
        assertThat(tjeneste.hentOppgaverFraKøMedSorteringskolonne(område, false, IdTokenLocal(), 1L, avgrensning))
            .isEqualTo(OppgaverIKøDto(KodeOgNavnDto(kode, "Mottatt dato"), listOf(OppgaveIKøDto(sammendrag, dato))))

        val utenSortering = OppgaveQuery(filtere = emptyList(), order = emptyList())
        every { kø.oppgaveQuery } returns utenSortering
        every {
            queryService.queryForOppgaveMedFeltverdier(QueryRequest(tilgang, område, utenSortering, true, avgrensning))
        } returns listOf(synlig to emptyList())
        assertThat(tjeneste.hentOppgaverFraKøMedSorteringskolonne(område, false, IdTokenLocal(), 1L, avgrensning))
            .isEqualTo(OppgaverIKøDto(null, listOf(OppgaveIKøDto(sammendrag, null))))
    }

    private fun oppgave(eksternId: String, saksnummer: String): Oppgave {
        val oppgavetype = mockk<Oppgavetype>()
        every { oppgavetype.eksternId } returns "k9sak"
        every { oppgavetype.område } returns Område(id = 1, eksternId = Områder.K9.eksternId)
        every { oppgavetype.oppgavebehandlingsUrlTemplate } returns null

        return Oppgave(
            eksternId = eksternId,
            eksternVersjon = "1",
            reservasjonsnøkkel = eksternId,
            oppgavetype = oppgavetype,
            status = Oppgavestatus.AAPEN,
            endretTidspunkt = LocalDateTime.now(),
            felter = listOf(
                Oppgavefelt(
                    eksternId = "saksnummer",
                    område = Områder.K9,
                    listetype = false,
                    påkrevd = false,
                    verdi = saksnummer,
                    verdiBigInt = null,
                ),
                Oppgavefelt(
                    eksternId = "behandlingTypekode",
                    område = Områder.K9,
                    listetype = false,
                    påkrevd = false,
                    verdi = BehandlingType.FORSTEGANGSSOKNAD.kode,
                    verdiBigInt = null,
                ),
            ),
        )
    }
}
