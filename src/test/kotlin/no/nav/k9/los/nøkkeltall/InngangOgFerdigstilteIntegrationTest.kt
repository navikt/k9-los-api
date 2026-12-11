package no.nav.k9.los.nøkkeltall

import kotlinx.coroutines.runBlocking
import no.nav.k9.los.AbstractK9LosIntegrationTest
import no.nav.k9.los.domeneadaptere.eventtiloppgave.avp.AvpOmrådesetup
import no.nav.k9.los.domeneadaptere.eventtiloppgave.avp.kodeverk.AvpBehandlendeEnhet
import no.nav.k9.los.domeneadaptere.eventtiloppgave.avp.kodeverk.AvpOppgavetypenavn
import no.nav.k9.los.domeneadaptere.eventtiloppgave.avp.oppgavedefinisjon.AktivitetspengerOppgavetyper
import no.nav.k9.los.domeneadaptere.eventtiloppgave.ung.UngOmrådesetup
import no.nav.k9.los.domeneadaptere.eventtiloppgave.ung.kodeverk.UngOppgavetypenavn
import no.nav.k9.los.infrastruktur.db.TransactionalManager
import no.nav.k9.los.nøkkeltall.avdelingsleder.inngangogferdigstilte.InngangOgFerdigstilteService
import no.nav.k9.los.nøkkeltall.saksbehandler.nyeogferdigstilte.NyeOgFerdigstilteService
import no.nav.k9.los.oppgavedefinisjon.Oppgavestatus
import no.nav.k9.los.oppgavedefinisjon.omraade.OmrådeRepository
import no.nav.k9.los.oppgavedefinisjon.omraade.Områder
import no.nav.k9.los.oppgavedefinisjon.oppgavetype.OppgavetypeRepository
import no.nav.k9.los.oppgavedefinisjon.oppgavetype.OppgavetypeTjeneste
import no.nav.k9.los.oppgavemottak.AktivOgPartisjonertOppgaveAjourholdTjeneste
import no.nav.k9.los.oppgavemottak.OppgaveFeltverdi
import no.nav.k9.los.oppgavemottak.OppgaveV3
import no.nav.k9.los.oppgavemottak.OppgaveV3Repository
import no.nav.ung.kodeverk.behandling.BehandlingType
import org.junit.jupiter.api.Test
import org.koin.test.get
import java.time.LocalDate
import java.util.UUID
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class InngangOgFerdigstilteIntegrationTest : AbstractK9LosIntegrationTest() {
    @Test
    fun `UNG teller mottatte og lukkede behandlinger samlet og for klager og feilutbetalinger`() {
        get<UngOmrådesetup>().setup()
        get<AvpOmrådesetup>().setup()
        val ung = Områder.UNGDOMSPROGRAMYTELSEN
        val ungType = UngOppgavetypenavn.UNGDOMSPROGRAMYTELSENORDINÆR.kode
        val førstegang = BehandlingType.FØRSTEGANGSSØKNAD.kode
        lagreOppgave(ungType, førstegang, mottattDagerSiden = 0, område = ung)
        lagreOppgave(ungType, førstegang, mottattDagerSiden = 6, ferdigstiltDagerSiden = 0, område = ung)
        lagreOppgave(ungType, førstegang, mottattDagerSiden = 8, ferdigstiltDagerSiden = 7, område = ung)
        lagreOppgave(
            UngOppgavetypenavn.UNGDOMSPROGRAMYTELSENKLAGE.kode, BehandlingType.KLAGE.kode,
            mottattDagerSiden = 0, ferdigstiltDagerSiden = 0, område = ung,
        )
        lagreOppgave(
            UngOppgavetypenavn.UNGDOMSPROGRAMYTELSENTILBAKE.kode, BehandlingType.TILBAKEKREVING.kode,
            mottattDagerSiden = 10, ferdigstiltDagerSiden = 3, område = ung,
        )
        lagreOppgave(AvpOppgavetypenavn.AKTIVITETSPENGERORDINÆRDEL2.kode, førstegang, mottattDagerSiden = 0, ferdigstiltDagerSiden = 0)

        val avdelingsleder = get<InngangOgFerdigstilteService>()
        val saksbehandler = get<NyeOgFerdigstilteService>()
        runBlocking {
            avdelingsleder.oppdaterCache(ung, this)
            saksbehandler.oppdaterCache(ung, this)
        }

        val inngangOgFerdigstilte = avdelingsleder.hentCachetVerdi(ung)
        assertEquals(listOf("TOTALT", "KLAGE", "FEILUTBETALING"), inngangOgFerdigstilte.undergrupper.map { it.kode })
        val forventetPerUndergruppe = mapOf(
            "TOTALT" to (listOf(2L, 3L, 5L, 5L) to listOf(2L, 4L, 4L, 4L)),
            "KLAGE" to (listOf(1L, 1L, 1L, 1L) to listOf(1L, 1L, 1L, 1L)),
            "FEILUTBETALING" to (listOf(0L, 0L, 1L, 1L) to listOf(0L, 1L, 1L, 1L)),
        )
        for ((undergruppe, antall) in forventetPerUndergruppe) {
            val perioder = inngangOgFerdigstilte.tall.single { it.hovedgruppe == "ALLE" && it.undergruppe == undergruppe }.serier.values
            assertEquals(antall.first, perioder.map { it.first.hovedtall.verdi }, undergruppe)
            assertEquals(antall.second, perioder.map { it.second.hovedtall.verdi }, undergruppe)
        }

        val forventetPerGruppe = mapOf(
            "ALLE" to (listOf(1, 0, 0, 0, 0, 0, 2) to listOf(0, 0, 0, 1, 0, 0, 2)),
            "KLAGE" to (listOf(0, 0, 0, 0, 0, 0, 1) to listOf(0, 0, 0, 0, 0, 0, 1)),
            "FEILUTBETALING" to (listOf(0, 0, 0, 0, 0, 0, 0) to listOf(0, 0, 0, 1, 0, 0, 0)),
        )
        for ((gruppe, antall) in forventetPerGruppe) {
            val dagstall = saksbehandler.hentCachetVerdi(ung, gruppe)
            assertEquals(listOf("ALLE", "KLAGE", "FEILUTBETALING"), dagstall.grupper.map { it.kode })
            assertEquals(7, dagstall.kolonner.size)
            assertEquals(antall.first, dagstall.serier.single { it.navn == "Nye" }.data, gruppe)
            assertEquals(antall.second, dagstall.serier.single { it.navn == "Ferdigstilte" }.data, gruppe)
        }
    }

    @Test
    fun `inngang og ferdigstilte avgrenser område periode Nav-enhet og behandlingstype`() {
        get<AvpOmrådesetup>().setup()
        get<no.nav.k9.los.domeneadaptere.eventtiloppgave.k9.K9Områdesetup>().setup()
        val del1 = AvpOppgavetypenavn.AKTIVITETSPENGERORDINÆRDEL1.kode
        val del2 = AvpOppgavetypenavn.AKTIVITETSPENGERORDINÆRDEL2.kode
        val førstegang = BehandlingType.FØRSTEGANGSSØKNAD.kode
        val revurdering = BehandlingType.REVURDERING.kode
        val falkenborg = AvpBehandlendeEnhet.FALKENBORG.kode
        val lerkendal = AvpBehandlendeEnhet.LERKENDAL.kode
        lagreOppgave(del1, førstegang, mottattDagerSiden = 0, behandlendeEnhet = falkenborg)
        lagreOppgave(del2, revurdering, mottattDagerSiden = 7, ferdigstiltDagerSiden = 0, behandlendeEnhet = AvpBehandlendeEnhet.STYRINGSENHET.kode)
        lagreOppgave(del1, revurdering, mottattDagerSiden = 14, ferdigstiltDagerSiden = 7, behandlendeEnhet = lerkendal)
        lagreOppgave(del2, førstegang, mottattDagerSiden = 28, ferdigstiltDagerSiden = 14)
        lagreOppgave(del2, førstegang, mottattDagerSiden = 29, ferdigstiltDagerSiden = 28)
        lagreOppgave(del1, førstegang, mottattDagerSiden = 40, ferdigstiltDagerSiden = 29, behandlendeEnhet = falkenborg)
        lagreOppgave(del2, revurdering, mottattDagerSiden = 29)
        lagreOppgave("k9sak", førstegang, mottattDagerSiden = 0, ferdigstiltDagerSiden = 0, område = Områder.K9)

        val service = get<InngangOgFerdigstilteService>()
        runBlocking { service.oppdaterCache(Områder.AKTIVITETSPENGER, this) }
        val verdi = service.hentCachetVerdi(Områder.AKTIVITETSPENGER)
        val totalt = verdi.tall.single { it.hovedgruppe == "ALLE" && it.undergruppe == "TOTALT" }

        assertEquals(listOf(1L, 2L, 3L, 4L), totalt.serier.values.map { it.first.hovedtall.verdi })
        assertEquals(listOf(1L, 2L, 3L, 4L), totalt.serier.values.map { it.second.hovedtall.verdi })
        val førstegangIdag = verdi.tall.single { it.hovedgruppe == "ALLE" && it.undergruppe == "FØRSTEGANG" }.serier.getValue("idag")
        assertEquals(1L, førstegangIdag.first.hovedtall.verdi)
        assertEquals(0L, førstegangIdag.second.hovedtall.verdi)
        val forventetPerGruppe = mapOf(
            "NAVKONTOR" to (listOf(1L, 1L, 2L, 2L) to listOf(0L, 1L, 1L, 1L)),
            AvpBehandlendeEnhet.FALKENBORG.name to (listOf(1L, 1L, 1L, 1L) to listOf(0L, 0L, 0L, 0L)),
            AvpBehandlendeEnhet.LERKENDAL.name to (listOf(0L, 0L, 1L, 1L) to listOf(0L, 1L, 1L, 1L)),
            "NAVFORVALTNING" to (listOf(0L, 1L, 1L, 2L) to listOf(1L, 1L, 2L, 3L)),
        )
        for ((gruppe, antall) in forventetPerGruppe) {
            val rad = verdi.tall.single { it.hovedgruppe == gruppe && it.undergruppe == "TOTALT" }
            assertEquals(antall.first, rad.serier.values.map { it.first.hovedtall.verdi })
            assertEquals(antall.second, rad.serier.values.map { it.second.hovedtall.verdi })
        }
        assertTrue(verdi.tall.all { rad -> rad.serier.values.all { it.first.linjer.isEmpty() && it.second.linjer.isEmpty() } })
        for ((periode, kort) in totalt.serier) {
            val delkort = verdi.tall
                .filter { it.hovedgruppe in setOf("NAVKONTOR", "NAVFORVALTNING") && it.undergruppe == "TOTALT" }
                .map { it.serier.getValue(periode) }
            assertEquals(kort.first.hovedtall.verdi, delkort.sumOf { it.first.hovedtall.verdi })
            assertEquals(kort.second.hovedtall.verdi, delkort.sumOf { it.second.hovedtall.verdi })
        }
    }

    @Test
    fun `klager og feilutbetalinger telles utenfor ordinære oppgavetyper i alle perioder`() {
        get<AvpOmrådesetup>().setup()
        val klage = AvpOppgavetypenavn.AKTIVITETSPENGERKLAGE.kode
        val feilutbetaling = "test-feilutbetaling"
        // Testdefinisjoner inntil eventmottaket støtter disse oppgavetypene.
        val definisjon = AktivitetspengerOppgavetyper.tilDto("http://localhost")
        val mal = definisjon.oppgavetyper.first()
        get<OppgavetypeTjeneste>().oppdater(definisjon.copy(
            oppgavetyper = definisjon.oppgavetyper + setOf(mal.copy(id = klage), mal.copy(id = feilutbetaling)),
        ))
        lagreOppgave(klage, BehandlingType.KLAGE.kode, mottattDagerSiden = 0, ferdigstiltDagerSiden = 0)
        lagreOppgave(klage, BehandlingType.ANKE.kode, mottattDagerSiden = 7, ferdigstiltDagerSiden = 7)
        lagreOppgave(feilutbetaling, BehandlingType.TILBAKEKREVING.kode, mottattDagerSiden = 14, ferdigstiltDagerSiden = 14)
        lagreOppgave(feilutbetaling, BehandlingType.REVURDERING_TILBAKEKREVING.kode, mottattDagerSiden = 28, ferdigstiltDagerSiden = 28)
        lagreOppgave(feilutbetaling, BehandlingType.TILBAKEKREVING.kode, mottattDagerSiden = 29, ferdigstiltDagerSiden = 29)

        val service = get<InngangOgFerdigstilteService>()
        runBlocking { service.oppdaterCache(Områder.AKTIVITETSPENGER, this) }
        val verdi = service.hentCachetVerdi(Områder.AKTIVITETSPENGER)
        val forventedeAntall = mapOf(
            "TOTALT" to listOf(1L, 2L, 3L, 4L),
            "KLAGE" to listOf(1L, 2L, 2L, 2L),
            "FEILUTBETALING" to listOf(0L, 0L, 1L, 2L),
        )
        for ((undergruppe, antall) in forventedeAntall) {
            val rad = verdi.tall.single { it.hovedgruppe == "ALLE" && it.undergruppe == undergruppe }
            assertEquals(antall, rad.serier.values.map { it.first.hovedtall.verdi })
            assertEquals(antall, rad.serier.values.map { it.second.hovedtall.verdi })
        }
        assertTrue(verdi.tall.filter { it.hovedgruppe != "ALLE" }.all { rad ->
            rad.serier.values.all { it.first.hovedtall.verdi == 0L && it.second.hovedtall.verdi == 0L }
        })
    }

    private fun lagreOppgave(
        type: String,
        behandlingstype: String,
        mottattDagerSiden: Long,
        ferdigstiltDagerSiden: Long? = null,
        område: Områder = Områder.AKTIVITETSPENGER,
        behandlendeEnhet: String? = null,
    ) {
        get<TransactionalManager>().transaction { tx ->
            val områdeDefinisjon = get<OmrådeRepository>().hentOmråde(område, tx)
            val oppgavetype = get<OppgavetypeRepository>().hent(områdeDefinisjon, tx).oppgavetyper.single { it.eksternId == type }
            fun felt(kode: String, verdi: String) = OppgaveFeltverdi(
                null, oppgavetype.oppgavefelter.single { it.feltDefinisjon.eksternId == kode }, verdi, null,
            )
            val id = UUID.randomUUID().toString()
            val oppgave = OppgaveV3(
                eksternId = id,
                eksternVersjon = "1",
                oppgavetype = oppgavetype,
                status = if (ferdigstiltDagerSiden == null) Oppgavestatus.AAPEN else Oppgavestatus.LUKKET,
                endretTidspunkt = LocalDate.now().minusDays(ferdigstiltDagerSiden ?: 0).atStartOfDay(),
                kildeområde = område,
                reservasjonsnøkkel = id,
                aktiv = true,
                felter = listOfNotNull(
                    felt("mottattDato", LocalDate.now().minusDays(mottattDagerSiden).atStartOfDay().toString()),
                    felt("behandlingTypekode", behandlingstype),
                    behandlendeEnhet?.let { felt("behandlendeEnhet", it) },
                ),
            )
            get<OppgaveV3Repository>().nyOppgaveversjon(oppgave, tx)
            get<AktivOgPartisjonertOppgaveAjourholdTjeneste>().ajourholdOppgave(oppgave, 0, tx)
        }
    }
}
