package no.nav.k9.los.søkeboks

import no.nav.k9.los.domeneadaptere.eventtiloppgave.k9.kodeverk.K9FagsakYtelseType
import no.nav.k9.los.infrastruktur.abac.IPepClient
import no.nav.k9.los.infrastruktur.pdl.IPdlService
import no.nav.k9.los.infrastruktur.pdl.navn
import no.nav.k9.los.kodeverk.BehandlingStatus
import no.nav.k9.los.oppgavedefinisjon.Oppgavestatus
import no.nav.k9.los.oppgavedefinisjon.omraade.Områder
import no.nav.k9.los.oppgaveuthenting.query.OppgaveQueryService
import no.nav.k9.los.oppgaveuthenting.query.QueryRequest
import no.nav.k9.los.oppgaveuthenting.query.QueryTilgang
import no.nav.k9.los.oppgaveuthenting.query.dto.query.EnkelOrderFelt
import no.nav.k9.los.oppgaveuthenting.query.dto.query.FeltverdiOppgavefilter
import no.nav.k9.los.oppgaveuthenting.query.dto.query.OppgaveQuery
import no.nav.k9.los.oppgaveuthenting.query.mapping.EksternFeltverdiOperator
import no.nav.k9.los.oppgaveuthenting.Oppgave
import no.nav.k9.los.oppgaveuthenting.OppgaveNøkkelDto
import java.time.LocalDateTime

class K9SøkeboksTjeneste(
    private val queryService: OppgaveQueryService,
    private val pdlService: IPdlService,
    private val pepClient: IPepClient,
) {
    suspend fun finnOppgaver(søkeord: String): Søkeresultat {
        val oppgaver = when (søkeord.length) {
            11 -> {
                val pdlResponse = pdlService.identifikator(søkeord)
                if (pdlResponse.ikkeTilgang) return Søkeresultat.IkkeTilgang
                val aktørIder = pdlResponse.aktorId?.data?.hentIdenter?.identer?.map { it.ident } ?: emptyList()
                finnOppgaverForAktørId(aktørIder + søkeord)
            }

            9 -> {
                finnOppgaverForJournalpostId(søkeord)
            }

            else -> finnOppgaverForSaksnummer(søkeord)
        }
        return transformerTilSøkeresultat(oppgaver)
    }

    private suspend fun finnOppgaverForJournalpostId(journalpostId: String): List<Oppgave> {
        val query = OppgaveQuery(
            filtere = listOf(
                FeltverdiOppgavefilter(
                    område = Områder.K9,
                    kode = "journalpostId",
                    operator = EksternFeltverdiOperator.EQUALS,
                    verdi = listOf(journalpostId)
                )
            ), order = listOf(EnkelOrderFelt(Områder.K9, "mottattDato", false))
        )
        return hentOppgaver(query)
    }

    private suspend fun finnOppgaverForSøkersFnr(fnr: String): List<Oppgave> {
        val aktørId =
            pdlService.identifikator(fnr).aktorId?.data?.hentIdenter?.identer?.get(0)?.ident ?: return emptyList()
        val query = OppgaveQuery(
            filtere = listOf(
                FeltverdiOppgavefilter(
                    område = Områder.K9,
                    kode = "aktorId",
                    operator = EksternFeltverdiOperator.IN,
                    verdi = listOf(aktørId, fnr)
                )
            ), order = listOf(EnkelOrderFelt(Områder.K9, "mottattDato", false))
        )
        return hentOppgaver(query)
    }

    private suspend fun finnOppgaverForAktørId(aktørIder: List<String>): List<Oppgave> {
        val query = OppgaveQuery(
            filtere = listOf(
                FeltverdiOppgavefilter(
                    område = Områder.K9,
                    kode = "aktorId",
                    operator = EksternFeltverdiOperator.IN,
                    verdi = aktørIder
                )
            ), order = listOf(EnkelOrderFelt(Områder.K9, "mottattDato", false))
        )
        return hentOppgaver(query)
    }

    private suspend fun finnOppgaverForSaksnummer(saksnummer: String): List<Oppgave> {
        val query = OppgaveQuery(
            filtere = listOf(
                FeltverdiOppgavefilter(
                    område = Områder.K9,
                    kode = "saksnummer",
                    operator = EksternFeltverdiOperator.EQUALS,
                    verdi = listOf(saksnummer.uppercase().replace("O", "o").replace("I", "i"))
                )
            ), order = listOf(EnkelOrderFelt(Områder.K9, "mottattDato", false))
        )
        return hentOppgaver(query)
    }

    private suspend fun hentOppgaver(query: OppgaveQuery): List<Oppgave> {
        val tilgang = QueryTilgang.forSaksbehandler(pepClient.tilganger(Områder.K9).kode6)
        return queryService.queryForOppgave(QueryRequest(tilgang, Områder.K9, query))
    }

    private suspend fun transformerTilSøkeresultat(
        oppgaver: List<Oppgave>,
    ): Søkeresultat {
        if (oppgaver.isEmpty()) {
            return Søkeresultat.TomtResultat
        }

        val aktørId = oppgaver.first().hentVerdi("aktorId")
            ?: return Søkeresultat.TomtResultat

        val (ikkeTilgang, person) = pdlService.person(aktørId)

        if (ikkeTilgang || person == null) {
            return Søkeresultat.IkkeTilgang
        }

        val filtrerteBasertPåSaksnummer = filtrerOppgaverBasertPåSaksnummer(oppgaver)

        val filtrertForTilgang = filtrerteBasertPåSaksnummer.filter {
            pepClient.harTilgangTilOppgaveV3(it)
        }

        if (filtrertForTilgang.isEmpty()) {
            return Søkeresultat.IkkeTilgang
        }

        return Søkeresultat.MedResultat(
            person = SøkeresultatPersonDto(person),
            oppgaver = filtrertForTilgang.mapNotNull { oppgave ->
                transformerOppgave(oppgave, person.navn())
            }
        )
    }

    private fun filtrerOppgaverBasertPåSaksnummer(oppgaver: List<Oppgave>): List<Oppgave> {
        val (oppgaverMedSaksnummer, oppgaverUtenSaksnummer) =
            oppgaver.partition { it.hentVerdi("saksnummer") != null }

        val gruppertPåSaksnummer = oppgaverMedSaksnummer.groupBy { it.hentVerdi("saksnummer")!! }

        val filtrerteMedSaksnummer = gruppertPåSaksnummer.values.map { oppgaverISak ->
            // Finn den ene oppgaven som ikke er lukket (hvis den finnes)
            oppgaverISak.find { it.status != Oppgavestatus.LUKKET } ?: oppgaverISak.first()
        }

        return oppgaverUtenSaksnummer + filtrerteMedSaksnummer
    }

    private fun transformerOppgave(oppgave: Oppgave, navn: String): SøkeresultatOppgaveDto? {
        if (oppgave.hentVerdi("ytelsestype") == "OBSOLETE") {
            return null
        }
        return SøkeresultatOppgaveDto(
            navn = navn,
            oppgaveNøkkel = OppgaveNøkkelDto(oppgave),
            ytelsestype = oppgave.hentVerdi("ytelsestype")?.let { K9FagsakYtelseType.fraKode(it).navn }
                ?: K9FagsakYtelseType.UKJENT.navn,
            saksnummer = oppgave.hentVerdi("saksnummer"),
            hastesak = oppgave.hentVerdi("hastesak") == "true",
            journalpostId = oppgave.hentVerdi("journalpostId"),
            opprettetTidspunkt = oppgave.hentVerdi("registrertDato")?.let { dato -> LocalDateTime.parse(dato) },
            status = oppgave.hentVerdi("behandlingsstatus")
                ?.let { kode -> BehandlingStatus.fraKode(kode).navn }
                ?: oppgave.status.visningsnavn,
            oppgavebehandlingsUrl = oppgave.getOppgaveBehandlingsurl(),
            reservasjonsnøkkel = oppgave.reservasjonsnøkkel,
            fagsakÅr = oppgave.hentVerdi("fagsakÅr")?.toIntOrNull()
        )
    }
}
