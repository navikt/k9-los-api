package no.nav.k9.los.infrastruktur.abac.cache

import assertk.assertThat
import assertk.assertions.*
import com.fasterxml.jackson.databind.PropertyNamingStrategies
import com.fasterxml.jackson.module.kotlin.jacksonObjectMapper
import io.mockk.*
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.runTest
import kotliquery.queryOf
import no.nav.helse.dusseldorf.ktor.jackson.dusseldorfConfigured
import no.nav.k9.los.AbstractPostgresTest
import no.nav.k9.los.FeltType
import no.nav.k9.los.buildAndTestConfig
import no.nav.k9.los.domeneadaptere.eventlager.EventNøkkel
import no.nav.k9.los.domeneadaptere.eventlager.Fagsystem
import no.nav.k9.los.domeneadaptere.eventmottak.EventHendelse
import no.nav.k9.los.domeneadaptere.eventmottak.k9.punsj.K9PunsjEventDto
import no.nav.k9.los.domeneadaptere.eventmottak.k9.punsj.K9PunsjEventHandler
import no.nav.k9.los.domeneadaptere.eventmottak.k9.sak.K9SakEventDto
import no.nav.k9.los.domeneadaptere.eventmottak.k9.sak.K9SakEventHandler
import no.nav.k9.los.domeneadaptere.eventtiloppgave.EventTilOppgaveAdapter
import no.nav.k9.los.domeneadaptere.eventtiloppgave.k9.K9Områdesetup
import no.nav.k9.los.infrastruktur.abac.Action
import no.nav.k9.los.infrastruktur.abac.IPepClient
import no.nav.k9.los.infrastruktur.db.Appversjonsvakt
import no.nav.k9.los.infrastruktur.db.TransactionalManager
import no.nav.k9.los.infrastruktur.jobbplanlegger.Jobbplanlegger
import no.nav.k9.los.infrastruktur.jobbplanlegger.PlanlagtJobb
import no.nav.k9.los.infrastruktur.jobbplanlegger.Tidsvindu
import no.nav.k9.los.kodeverk.BehandlingStatus
import no.nav.k9.los.kodeverk.PersonBeskyttelseType
import no.nav.k9.los.oppgavedefinisjon.omraade.Områder
import no.nav.k9.los.oppgaveuthenting.Oppgave
import no.nav.k9.los.oppgaveuthenting.OppgaveRepository
import no.nav.k9.los.oppgaveuthenting.query.OppgaveQueryService
import no.nav.k9.los.oppgaveuthenting.query.QueryRequest
import no.nav.k9.los.oppgaveuthenting.query.QueryTilgang
import no.nav.k9.los.oppgaveuthenting.query.dto.query.EnkelSelectFelt
import no.nav.k9.los.oppgaveuthenting.query.dto.query.FeltverdiOppgavefilter
import no.nav.k9.los.oppgaveuthenting.query.dto.query.OppgaveQuery
import no.nav.k9.los.oppgaveuthenting.query.mapping.EksternFeltverdiOperator
import no.nav.k9.los.saksbehandleradmin.Saksbehandler
import no.nav.k9.sak.typer.AktørId
import no.nav.k9.sak.typer.JournalpostId
import no.nav.sif.abac.kontrakt.abac.Diskresjonskode
import org.intellij.lang.annotations.Language
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Disabled
import org.junit.jupiter.api.Test
import org.koin.core.context.startKoin
import org.koin.core.context.stopKoin
import org.koin.test.KoinTest
import org.koin.test.get
import org.slf4j.Logger
import org.slf4j.LoggerFactory
import java.time.Duration
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.Period
import java.util.*
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

class PepCacheServiceTest : KoinTest, AbstractPostgresTest() {

    val pepClient = mockk<IPepClient>()
    private val logger: Logger = LoggerFactory.getLogger(PepCacheServiceTest::class.java)

    @AfterEach
    fun stoppKoin() {
        stopKoin()
    }

    @BeforeEach
    fun setup() {
        stopKoin()
        startKoin { modules(buildAndTestConfig(dataSource, pepClient)) }

        runBlocking {
            // Gir tilgang til kode6 for å isolere testing av cache-oppdatering
            coEvery { pepClient.harTilgangTilOppgaveV3(any<Oppgave>(), any<Saksbehandler>(), any<Action>()) } returns true
        }

        val områdeSetup = get<K9Områdesetup>()
        områdeSetup.setup()
    }

    fun gjørSakKode6(saksnummer: String) {
        runBlocking {
            coEvery { pepClient.diskresjonskoderForSak(eq(saksnummer), Områder.K9) } returns setOf(Diskresjonskode.KODE6)
        }
    }

    fun gjørSakOrdinær(saksnummer: String) {
        runBlocking {
            coEvery { pepClient.diskresjonskoderForSak(eq(saksnummer), eq(Områder.K9)) } returns setOf()
        }
    }

    fun gjørAktørKode6(aktørId: String) {
        runBlocking {
            coEvery { pepClient.diskresjonskoderForPerson(eq(aktørId), eq(Områder.K9)) } returns setOf(Diskresjonskode.KODE6)
        }
    }

    fun gjørAktørKode7(aktørId: String) {
        runBlocking {
            coEvery { pepClient.diskresjonskoderForPerson(eq(aktørId), eq(Områder.K9)) } returns setOf(Diskresjonskode.KODE7)
        }
    }

    fun gjørAktørOrdinær(aktørId: String) {
        runBlocking {
            coEvery { pepClient.diskresjonskoderForPerson(eq(aktørId), eq(Områder.K9)) } returns setOf()
        }
    }


    @Test
    fun `Alle ordinære eventer på K9sakEventHandler skal oppdatere pepcache for å alltid få med aktørendringer i sak`() {
        val k9sakEventHandler = get<K9SakEventHandler>()
        val pepRepository = get<PepCacheRepository>()

        val saksnummer = "TEST1"
        val eksternId = UUID.randomUUID().toString()
        gjørSakOrdinær(saksnummer)
        k9sakEventHandler.prosesser(lagBehandlingprosessEventMedStatus(eksternId, saksnummer))

        val pepCache = pepRepository.hent(Områder.K9, eksternId)!!
        assertThat(pepCache.kode6).isFalse()
        assertThat(pepCache.kode7).isFalse()
        assertThat(pepCache.egenAnsatt).isFalse()
        assertThat(pepCache.oppdatert).isGreaterThan(LocalDateTime.now().minusMinutes(1))
    }

    @Test
    fun `Alle ordinære eventer på K9punsjEventHandler skal oppdatere pepcache for å alltid få med aktørendringer i sak`() {
        val k9punsjEventHandler =
            get<K9PunsjEventHandler>()
        val pepRepository = get<PepCacheRepository>()
        val oppgaveAdapter = get<EventTilOppgaveAdapter>()

        val aktørId = "1234567890123"
        val eksternId = UUID.randomUUID().toString()
        gjørAktørOrdinær(aktørId)
        k9punsjEventHandler.prosesser(lagPunsjBehandlingprosessEventMedStatus(eksternId, aktørId))
        oppgaveAdapter.oppdaterOppgaveForEksternId(EventNøkkel(Fagsystem.PUNSJ, eksternId))

        val pepCache = pepRepository.hent(Områder.K9, eksternId)!!
        assertThat(pepCache.kode6).isFalse()
        assertThat(pepCache.kode7).isFalse()
        assertThat(pepCache.egenAnsatt).isFalse()
        assertThat(pepCache.oppdatert).isGreaterThan(LocalDateTime.now().minusMinutes(1))
    }

    @Test
    fun `Eventer i K9punsjEventHandler med kode6 skal oppdatere pepcache`() {
        val k9punsjEventHandler =
            get<K9PunsjEventHandler>()
        val pepRepository = get<PepCacheRepository>()
        val oppgaveAdapter = get<EventTilOppgaveAdapter>()

        val aktørId = "1234567890123"
        val eksternId = UUID.randomUUID().toString()
        gjørAktørKode6(aktørId)
        k9punsjEventHandler.prosesser(lagPunsjBehandlingprosessEventMedStatus(eksternId, aktørId))
        oppgaveAdapter.oppdaterOppgaveForEksternId(EventNøkkel(Fagsystem.PUNSJ, eksternId))

        val pepCache = pepRepository.hent(Områder.K9, eksternId)!!
        assertThat(pepCache.kode6).isTrue()
        assertThat(pepCache.kode7).isFalse()
        assertThat(pepCache.egenAnsatt).isFalse()
        assertThat(pepCache.oppdatert).isGreaterThan(LocalDateTime.now().minusMinutes(1))
    }

    @Test
    fun `Eventer i K9punsjEventHandler med kode7 skal oppdatere pepcache`() {
        val k9punsjEventHandler =
            get<K9PunsjEventHandler>()
        val pepRepository = get<PepCacheRepository>()
        val oppgaveAdapter = get<EventTilOppgaveAdapter>()

        val aktørId = "1234567890123"
        val eksternId = UUID.randomUUID().toString()
        gjørAktørKode7(aktørId)
        k9punsjEventHandler.prosesser(lagPunsjBehandlingprosessEventMedStatus(eksternId, aktørId))
        oppgaveAdapter.oppdaterOppgaveForEksternId(EventNøkkel(Fagsystem.PUNSJ, eksternId))

        val pepCache = pepRepository.hent(Områder.K9, eksternId)!!
        assertThat(pepCache.kode6).isFalse()
        assertThat(pepCache.kode7).isTrue()
        assertThat(pepCache.egenAnsatt).isFalse()
        assertThat(pepCache.oppdatert).isGreaterThan(LocalDateTime.now().minusMinutes(1))
    }

    @Test
    fun `Eventer i K9sakEventHandler med kode6 skal oppdatere pepcache`() {
        val k9sakEventHandler = get<K9SakEventHandler>()
        val pepRepository = get<PepCacheRepository>()
        val oppgaveAdapter = get<EventTilOppgaveAdapter>()

        val saksnummer = "TEST2"
        val eksternId = UUID.randomUUID().toString()
        gjørSakKode6(saksnummer)
        k9sakEventHandler.prosesser(lagBehandlingprosessEventMedStatus(eksternId, saksnummer))
        oppgaveAdapter.oppdaterOppgaveForEksternId(EventNøkkel(Fagsystem.K9SAK, eksternId))

        val pepCache = pepRepository.hent(Områder.K9, eksternId)!!
        assertThat(pepCache.kode6).isTrue()
        assertThat(pepCache.kode7).isFalse()
        assertThat(pepCache.egenAnsatt).isFalse()
        assertThat(pepCache.oppdatert).isGreaterThan(LocalDateTime.now().minusMinutes(1))
    }

    @Test
    fun `oppdaterCacheForOppgaverEldreEnn skal oppdatere alle oppgaver eldre enn oppgitt alder`() = runTest {
        val k9sakEventHandler = get<K9SakEventHandler>()
        val pepRepository = spyk(get<PepCacheRepository>())

        val saksnummer = "TEST3"
        gjørSakOrdinær(saksnummer)

        val pepCacheService = PepCacheService(
            pepCacheRepository = pepRepository,
            pepClient = pepClient,
            transactionalManager = get(),
            appversjonsvakt = get(),
        )

        val eksternId = UUID.randomUUID().toString()
        k9sakEventHandler.prosesser(lagBehandlingprosessEventMedStatus(eksternId, saksnummer))

        pepCacheService.oppdaterCacheForÅpneOgVentendeOppgaverEldreEnn(gyldighet = Duration.ofHours(2))
        verify(exactly = 0) { pepRepository.lagreHvisUendret(any(), any(), any()) }

        loggAlleOppgaverMedFelterOgCache()

        coEvery { pepClient.diskresjonskoderForSak(saksnummer, Områder.K9) } returns setOf(Diskresjonskode.SKJERMET)
        val tidspunktForsøktOppdatert = LocalDateTime.now()
        pepCacheService.oppdaterCacheForÅpneOgVentendeOppgaverEldreEnn(gyldighet = Duration.ofNanos(1))

        val slot = slot<PepCache>()
        verify(exactly = 1) { pepRepository.lagreHvisUendret(capture(slot), any(), any()) }
        assertThat(slot.captured.oppdatert).isGreaterThanOrEqualTo(tidspunktForsøktOppdatert)
        val oppdatert = pepRepository.hent(Områder.K9, eksternId)!!
        assertThat(oppdatert.kode7).isFalse()
        assertThat(oppdatert.egenAnsatt).isTrue()
    }

    @Test
    fun `PEP-cachejobben hopper over oppdatering etter at en annen versjon har tatt over`() = runTest {
        val saksnummer = "TEST-OVERTAKELSE"
        val eksternId = UUID.randomUUID().toString()
        val jobb = get<PepCacheService>()
        val repository = get<PepCacheRepository>()
        val hentCache = { repository.hent(Områder.K9, eksternId) }
        gjørSakOrdinær(saksnummer)
        get<K9SakEventHandler>().prosesser(lagBehandlingprosessEventMedStatus(eksternId, saksnummer))
        val førOvertakelse = hentCache()
        assertThat(førOvertakelse?.kode6).isEqualTo(false)
        gjørSakKode6(saksnummer)

        Appversjonsvakt(dataSource, versjon = "ny").taOver()
        jobb.oppdaterCacheForÅpneOgVentendeOppgaverEldreEnn(gyldighet = Duration.ZERO)
        assertThat(hentCache()).isEqualTo(førOvertakelse)

        get<Appversjonsvakt>().taOver()
        jobb.oppdaterCacheForÅpneOgVentendeOppgaverEldreEnn(gyldighet = Duration.ZERO)
        assertThat(hentCache()?.kode6).isEqualTo(true)
    }

    private fun lagOppgave(saksnummer: String, status: BehandlingStatus = BehandlingStatus.UTREDES): String {
        val eksternId = UUID.randomUUID().toString()
        gjørSakOrdinær(saksnummer)
        get<K9SakEventHandler>().prosesser(lagBehandlingprosessEventMedStatus(eksternId, saksnummer, status))
        return eksternId
    }

    private fun gjørSakFeilende(saksnummer: String) {
        coEvery { pepClient.diskresjonskoderForSak(eq(saksnummer), eq(Områder.K9)) } throws IllegalStateException("feil")
    }

    private fun hentKode6(eksternId: String) = get<PepCacheRepository>().hent(Områder.K9, eksternId)?.kode6

    private fun bestilling(maksAntall: Int = 100, minAlder: Period = Period.ZERO) =
        PepCacheLukkedeOppgaverBestilling(maksAntall = maksAntall, minAlderSidenOppfrisking = minAlder)

    @Test
    fun `lukkede oppgaver hentes med eldste oppfrisking først og blar videre fra markøren`() = runTest {
        val service = get<PepCacheService>()
        val første = lagOppgave("SORT-1", BehandlingStatus.AVSLUTTET)
        val andre = lagOppgave("SORT-2", BehandlingStatus.AVSLUTTET)
        lagOppgave("SORT-ÅPEN")
        val grense = LocalDateTime.now()
        val tredje = lagOppgave("SORT-3", BehandlingStatus.AVSLUTTET)

        val side1 = service.hentLukkedeOppgaver(Områder.K9, grense, null, null, PepCacheMarkør.START, antall = 1)
        assertThat(side1.map { it.input.eksternId }).containsExactly(første)
        val side2 = service.hentLukkedeOppgaver(Områder.K9, grense, null, null, side1.last().markør, antall = 10)
        assertThat(side2.map { it.input.eksternId }).containsExactly(andre)
        assertThat(side2.map { it.input.eksternId }).doesNotContain(tredje)
    }

    @Test
    fun `lukkede oppgaver filtreres på ferdigstilt dato`() = runTest {
        val service = get<PepCacheService>()
        lagOppgave("DATO-1", BehandlingStatus.AVSLUTTET)
        val grense = LocalDateTime.now()
        val iMorgen = LocalDate.now().plusDays(1)

        assertThat(service.hentLukkedeOppgaver(Områder.K9, grense, null, iMorgen, PepCacheMarkør.START, 10)).hasSize(1)
        assertThat(service.hentLukkedeOppgaver(Områder.K9, grense, iMorgen, null, PepCacheMarkør.START, 10)).isEmpty()
    }

    @Test
    fun `enkeltfeil hoppes over og resten lagres`() = runTest {
        val a = lagOppgave("FEIL-A")
        val b = lagOppgave("FEIL-B")
        val c = lagOppgave("FEIL-C")
        gjørSakKode6("FEIL-A")
        gjørSakFeilende("FEIL-B")
        gjørSakKode6("FEIL-C")

        val resultat = get<PepCacheService>().oppdaterCacheForÅpneOgVentendeOppgaverEldreEnn(Duration.ZERO, antall = 10)

        assertThat(resultat.avbrutt).isFalse()
        assertThat(resultat.antallBehandlet).isEqualTo(3)
        assertThat(resultat.lagret).containsExactlyInAnyOrder(a, c)
        assertThat(resultat.feilet).containsExactly(b)
        assertThat(hentKode6(b)).isEqualTo(false)
    }

    @Test
    fun `feil på rad avbryter batchen og regnes som feilet`() = runTest {
        val ok = lagOppgave("RAD-OK")
        val feilende = listOf("RAD-1", "RAD-2", "RAD-3", "RAD-4").map { lagOppgave(it).also { _ -> gjørSakFeilende(it) } }
        gjørSakKode6("RAD-OK")
        clearMocks(pepClient, answers = false)

        val resultat = get<PepCacheService>().oppdaterCacheForÅpneOgVentendeOppgaverEldreEnn(Duration.ZERO, antall = 10)

        assertThat(resultat.avbrutt).isTrue()
        assertThat(resultat.antallBehandlet).isEqualTo(1 + PepCacheService.MAKS_FEIL_PÅ_RAD)
        assertThat(resultat.lagret).containsExactly(ok)
        assertThat(resultat.feilet).containsExactly(*feilende.take(PepCacheService.MAKS_FEIL_PÅ_RAD).toTypedArray())
        coVerify(exactly = PepCacheService.MAKS_FEIL_PÅ_RAD + 1) { pepClient.diskresjonskoderForSak(any(), any()) }
    }

    @Test
    fun `åpne-jobben kommer forbi oppgaver med varige feil`() = runTest {
        var nå = LocalDateTime.now()
        val jobb = PepCacheÅpneOppgaverJobb(get(), gyldighet = Duration.ZERO, klokke = { nå })
        listOf("VARIG-1", "VARIG-2", "VARIG-3").forEach { lagOppgave(it); gjørSakFeilende(it) }
        val frisk = lagOppgave("VARIG-OK")
        gjørSakKode6("VARIG-OK")

        jobb.kjør()
        assertThat(hentKode6(frisk)).isEqualTo(false)

        nå = nå.plusMinutes(2)
        jobb.kjør()
        assertThat(hentKode6(frisk)).isEqualTo(true)
    }

    @Test
    fun `feltverdier hentes selv om status og dato på feltradene er utdatert`() = runTest {
        val eksternId = lagOppgave("UTDATERT", BehandlingStatus.AVSLUTTET)
        get<TransactionalManager>().transaction { tx ->
            tx.run(
                queryOf(
                    """
                    update oppgavefelt_verdi_part set ferdigstilt_dato = DATE '2025-06-01'
                    where oppgave_id = (select id from oppgave_v3_part where oppgave_ekstern_id = :eksternId)
                    """.trimIndent(),
                    mapOf("eksternId" to eksternId)
                ).asUpdate
            )
        }

        val oppgaver = get<PepCacheService>().hentLukkedeOppgaver(Områder.K9, LocalDateTime.now(), null, null, PepCacheMarkør.START, 10)

        assertThat(oppgaver.single().input.saksnummer).isEqualTo("UTDATERT")
    }

    @Test
    fun `batchen overskriver ikke en rad som er endret etter at den ble lest`() = runTest {
        val service = get<PepCacheService>()
        val repository = get<PepCacheRepository>()
        val endret = lagOppgave("ENDRET")
        val ny = UUID.randomUUID().toString()
        val lest = repository.hent(Områder.K9, endret)!!.oppdatert
        gjørSakKode6("ENDRET")
        gjørSakKode6("NY")
        get<TransactionalManager>().transaction { tx ->
            repository.lagre(PepCache(endret, Områder.K9, false, false, false, LocalDateTime.now()), tx)
            repository.lagre(PepCache(ny, Områder.K9, false, false, false, LocalDateTime.now()), tx)
        }

        val resultat = service.oppdater(
            listOf(
                PepCacheInput(endret, "ENDRET", emptyList(), Områder.K9, forrigeOppdatert = lest),
                PepCacheInput(ny, "NY", emptyList(), Områder.K9, forrigeOppdatert = null),
            )
        )

        assertThat(resultat.lagret).isEmpty()
        assertThat(hentKode6(endret)).isEqualTo(false)
        assertThat(hentKode6(ny)).isEqualTo(false)
    }

    @Test
    fun `eventflyten overskriver alltid, også en nyere verdi fra jobbene`() {
        val repository = get<PepCacheRepository>()
        val eksternId = UUID.randomUUID().toString()
        val nå = LocalDateTime.now()

        get<TransactionalManager>().transaction { tx ->
            repository.lagre(PepCache(eksternId, Områder.K9, kode6 = false, kode7 = false, egenAnsatt = false, oppdatert = nå), tx)
            repository.lagre(PepCache(eksternId, Områder.K9, kode6 = true, kode7 = false, egenAnsatt = false, oppdatert = nå.minusSeconds(1)), tx)
        }

        assertThat(repository.hent(Områder.K9, eksternId)?.kode6).isEqualTo(true)
    }

    @Test
    fun `lagring som hoppes over fordi eventflyten skrev først, teller mot maksAntall`() = runTest {
        val repository = get<PepCacheRepository>()
        val jobb = PepCacheLukkedeOppgaverJobb(get(), batchstørrelse = 1)
        val første = lagOppgave("SAMTIDIG-1", BehandlingStatus.AVSLUTTET)
        val andre = lagOppgave("SAMTIDIG-2", BehandlingStatus.AVSLUTTET)
        lagOppgave("SAMTIDIG-3", BehandlingStatus.AVSLUTTET)
        gjørSakKode6("SAMTIDIG-2")
        coEvery { pepClient.diskresjonskoderForSak("SAMTIDIG-1", Områder.K9) } coAnswers {
            get<TransactionalManager>().transaction { tx ->
                repository.lagre(PepCache(første, Områder.K9, false, false, false, LocalDateTime.now()), tx)
            }
            setOf(Diskresjonskode.KODE6)
        }
        clearMocks(pepClient, answers = false)

        jobb.bestill(Områder.K9, bestilling(maksAntall = 2))
        repeat(3) { jobb.kjør() }

        val status = jobb.status(Områder.K9)!!
        assertThat(status.tilstand).isEqualTo(PepCacheLukkedeOppgaverTilstand.FERDIG)
        assertThat(status.antallForsøkt).isEqualTo(2)
        assertThat(status.antallLagret).isEqualTo(1)
        assertThat(hentKode6(første)).isEqualTo(false)
        assertThat(hentKode6(andre)).isEqualTo(true)
        coVerify(exactly = 0) { pepClient.diskresjonskoderForSak("SAMTIDIG-3", any()) }
    }

    @Test
    fun `dry-run teller lukkede oppgaver som bestillingen vil oppdatere`() = runTest {
        val service = get<PepCacheService>()
        repeat(3) { lagOppgave("TELL-$it", BehandlingStatus.AVSLUTTET) }
        lagOppgave("TELL-ÅPEN")

        assertThat(service.tellLukkedeOppgaver(Områder.K9, PepCacheLukkedeOppgaverBestilling())).isEqualTo(3)
        assertThat(service.tellLukkedeOppgaver(Områder.K9, PepCacheLukkedeOppgaverBestilling(maksAntall = 2))).isEqualTo(2)
        assertThat(service.tellLukkedeOppgaver(Områder.K9, PepCacheLukkedeOppgaverBestilling(minAlderSidenOppfrisking = Period.ofDays(1)))).isEqualTo(0)
        assertThat(service.tellLukkedeOppgaver(Områder.K9, PepCacheLukkedeOppgaverBestilling(ferdigstiltFom = LocalDate.now().plusDays(1)))).isEqualTo(0)
    }

    @Test
    fun `lukkede-jobben uten begrensninger oppdaterer alle lukkede oppgaver`() = runTest {
        val jobb = PepCacheLukkedeOppgaverJobb(get(), batchstørrelse = 2)
        val saker = listOf("ALLE-1", "ALLE-2", "ALLE-3")
        val lukkede = saker.map { lagOppgave(it, BehandlingStatus.AVSLUTTET) }
        saker.forEach { gjørSakKode6(it) }

        jobb.bestill(Områder.K9, PepCacheLukkedeOppgaverBestilling())
        repeat(3) { jobb.kjør() }

        assertThat(jobb.status(Områder.K9)?.tilstand).isEqualTo(PepCacheLukkedeOppgaverTilstand.FERDIG)
        assertThat(jobb.status(Områder.K9)?.antallLagret).isEqualTo(3)
        assertThat(lukkede.map { hentKode6(it) }).containsExactly(true, true, true)
    }

    @Test
    fun `lukkede-jobben kjører til maks antall og ny bestilling hopper over nylig oppfriskede`() = runTest {
        val jobb = PepCacheLukkedeOppgaverJobb(get(), batchstørrelse = 2)
        val saker = listOf("BESTILT-1", "BESTILT-2", "BESTILT-3")
        val lukkede = saker.map { lagOppgave(it, BehandlingStatus.AVSLUTTET) }
        saker.forEach { gjørSakKode6(it) }

        jobb.kjør()
        assertThat(jobb.status(Områder.K9)).isNull()

        assertThat(jobb.bestill(Områder.K9, bestilling(maksAntall = 2))).isNotNull()
        assertThat(jobb.bestill(Områder.K9, bestilling())).isNull()
        repeat(3) { jobb.kjør() }
        assertThat(jobb.status(Områder.K9)?.tilstand).isEqualTo(PepCacheLukkedeOppgaverTilstand.FERDIG)
        assertThat(jobb.status(Områder.K9)?.antallLagret).isEqualTo(2)
        assertThat(lukkede.map { hentKode6(it) }).containsExactly(true, true, false)

        clearMocks(pepClient, answers = false)
        jobb.bestill(Områder.K9, bestilling(minAlder = Period.ofDays(1)))
        repeat(2) { jobb.kjør() }
        assertThat(jobb.status(Områder.K9)?.tilstand).isEqualTo(PepCacheLukkedeOppgaverTilstand.FERDIG)
        assertThat(jobb.status(Områder.K9)?.antallLagret).isEqualTo(0)
        coVerify(exactly = 0) { pepClient.diskresjonskoderForSak(any(), any()) }
    }

    @Test
    fun `lukkede-jobben stopper når sif-abac-pdp har feilet for lenge`() = runTest {
        var nå = LocalDateTime.now()
        val jobb = PepCacheLukkedeOppgaverJobb(get(), klokke = { nå })
        val saker = listOf("NEDE-1", "NEDE-2", "NEDE-3", "NEDE-4", "NEDE-5", "NEDE-6")
        saker.forEach { lagOppgave(it, BehandlingStatus.AVSLUTTET); gjørSakFeilende(it) }
        nå = LocalDateTime.now()
        jobb.bestill(Områder.K9, bestilling())

        jobb.kjør()
        assertThat(jobb.status(Områder.K9)?.tilstand).isEqualTo(PepCacheLukkedeOppgaverTilstand.PÅGÅR)
        assertThat(jobb.status(Områder.K9)?.antallFeilet).isEqualTo(PepCacheService.MAKS_FEIL_PÅ_RAD)

        nå = nå.plusMinutes(31)
        jobb.kjør()
        assertThat(jobb.status(Områder.K9)?.tilstand).isEqualTo(PepCacheLukkedeOppgaverTilstand.AVBRUTT)
    }

    private fun flyttTilOmråde(eksternId: String, område: Områder) {
        get<TransactionalManager>().transaction { tx ->
            tx.run(
                queryOf(
                    "update oppgave_v3_part set omrade_ekstern_id = :omrade where oppgave_ekstern_id = :eksternId",
                    mapOf("omrade" to område.eksternId, "eksternId" to eksternId)
                ).asUpdate
            )
        }
    }

    @Test
    fun `lukkede-jobben og dry-run tar bare med oppgaver i valgt område`() = runTest {
        val repository = get<PepCacheRepository>()
        val service = get<PepCacheService>()
        val jobb = PepCacheLukkedeOppgaverJobb(service)
        val k9Oppgave = lagOppgave("OMRÅDE-K9", BehandlingStatus.AVSLUTTET)
        val ungOppgave = lagOppgave("OMRÅDE-UNG", BehandlingStatus.AVSLUTTET)
        flyttTilOmråde(ungOppgave, Områder.UNGDOMSPROGRAMYTELSEN)
        gjørSakKode6("OMRÅDE-K9")
        coEvery {
            pepClient.diskresjonskoderForSak("OMRÅDE-UNG", Områder.UNGDOMSPROGRAMYTELSEN)
        } returns setOf(Diskresjonskode.KODE6)

        val bestilling = PepCacheLukkedeOppgaverBestilling()
        assertThat(service.tellLukkedeOppgaver(Områder.K9, bestilling)).isEqualTo(1)
        assertThat(service.tellLukkedeOppgaver(Områder.UNGDOMSPROGRAMYTELSEN, bestilling)).isEqualTo(1)
        assertThat(service.tellLukkedeOppgaver(Områder.AKTIVITETSPENGER, bestilling)).isEqualTo(0)

        jobb.bestill(Områder.UNGDOMSPROGRAMYTELSEN, bestilling)
        jobb.kjør()

        assertThat(jobb.status(Områder.UNGDOMSPROGRAMYTELSEN)?.tilstand).isEqualTo(PepCacheLukkedeOppgaverTilstand.FERDIG)
        assertThat(jobb.status(Områder.UNGDOMSPROGRAMYTELSEN)?.antallLagret).isEqualTo(1)
        assertThat(repository.hent(Områder.UNGDOMSPROGRAMYTELSEN, ungOppgave)?.kode6).isEqualTo(true)
        assertThat(hentKode6(k9Oppgave)).isEqualTo(false)
    }

    @Test
    fun `åpne-jobben setter feilende oppgave i karantene og prøver igjen senere`() = runTest {
        var nå = LocalDateTime.now()
        val jobb = PepCacheÅpneOppgaverJobb(get(), gyldighet = Duration.ZERO, klokke = { nå })
        lagOppgave("KARANTENE-OK")
        val feilende = lagOppgave("KARANTENE-FEIL")
        gjørSakFeilende("KARANTENE-FEIL")
        clearMocks(pepClient, answers = false)

        jobb.kjør()
        jobb.kjør()
        coVerify(exactly = 1) { pepClient.diskresjonskoderForSak("KARANTENE-FEIL", any()) }

        gjørSakKode6("KARANTENE-FEIL")
        nå = nå.plusHours(2)
        jobb.kjør()
        assertThat(hentKode6(feilende)).isEqualTo(true)
    }

    @Test
    @Disabled
    fun `PepCacheService skal oppdatere oppgave når sikkerhetsklassifisering endrer seg`() = runTest {
        val k9sakEventHandler = get<K9SakEventHandler>()
        val pepRepository = get<PepCacheRepository>()
        val oppgaveQueryService = get<OppgaveQueryService>()

        val pepCacheService = PepCacheService(
            pepCacheRepository = pepRepository,
            pepClient = pepClient,
            transactionalManager = get(),
            appversjonsvakt = get(),
        )

        val jobbplanlegger =
            Jobbplanlegger(setOf(PlanlagtJobb.Periodisk("pepcache", 0, Tidsvindu.ÅPENT, 500.milliseconds, 0.seconds) {
                pepCacheService.oppdaterCacheForÅpneOgVentendeOppgaverEldreEnn(gyldighet = Duration.ofNanos(1))
            }), coroutineContext = this.coroutineContext)
        //hvis testen henger, bytt til testScheduler her for å diagnostisere, men vit at testScheduler mest sannsynlig ødelegger testen
        // , så du må mest sannsynlig bytte tilbake til coroutineContext for at timing med jobb opp mot cache-endringer og venting på riktig tilstand skal virke
        jobbplanlegger.start()

        val saksnummer = "TEST4"
        gjørSakOrdinær(saksnummer)

        val eksternId = UUID.randomUUID().toString()
        k9sakEventHandler.prosesser(lagBehandlingprosessEventMedStatus(eksternId, saksnummer))

        assertThat(
            hentOppgaverMedSikkerhetsklassifisering(
                oppgaveQueryService,
                eksternId,
                PersonBeskyttelseType.UGRADERT
            )
        ).isNotEmpty()
        assertThat(
            hentOppgaverMedSikkerhetsklassifisering(
                oppgaveQueryService,
                eksternId,
                PersonBeskyttelseType.UTEN_KODE6
            )
        ).isNotEmpty()
        verify(exactly = 2) { runBlocking { pepClient.harTilgangTilOppgaveV3(any()) } } //oppgaven hentet ut 2 ganger fra kø, gir to kall til pep klient
        assertThat(
            hentOppgaverMedSikkerhetsklassifisering(
                oppgaveQueryService,
                eksternId,
                PersonBeskyttelseType.KODE6
            )
        ).isEmpty()
        verify(exactly = 2) { runBlocking { pepClient.harTilgangTilOppgaveV3(any()) } } //oppgaven var ikke i køa, så gjør ikke ekstra kall til pep-klent

        gjørSakKode6(saksnummer)
        ventPåAntallForsøk(10, "Pepcache") { pepRepository.hent(Områder.K9, eksternId)?.kode6 == true }

        assertThat(
            hentOppgaverMedSikkerhetsklassifisering(
                oppgaveQueryService,
                eksternId,
                PersonBeskyttelseType.UGRADERT
            )
        ).isEmpty()
        assertThat(
            hentOppgaverMedSikkerhetsklassifisering(
                oppgaveQueryService,
                eksternId,
                PersonBeskyttelseType.KODE7_ELLER_EGEN_ANSATT
            )
        ).isEmpty()
        assertThat(
            hentOppgaverMedSikkerhetsklassifisering(
                oppgaveQueryService,
                eksternId,
                PersonBeskyttelseType.UTEN_KODE6
            )
        ).isEmpty()
        assertThat(
            hentOppgaverMedSikkerhetsklassifisering(
                oppgaveQueryService,
                eksternId,
                PersonBeskyttelseType.KODE6
            )
        ).isNotEmpty()

        jobbplanlegger.stopp()
        verify(exactly = 3) {
            runBlocking {
                pepClient.harTilgangTilOppgaveV3(
                    any<Oppgave>(),
                    any<Action>()
                )
            }
        } //oppgaven var bare i kode6-køa, så ble ett ekstra kall til pep-klent
    }

    private fun loggAlleOppgaverMedFelterOgCache() {
        val oppgaveRepository = get<OppgaveRepository>()
        val testRepository = TestRepository()
        val pepCache = get<PepCacheRepository>()

        val transactionalManager = get<TransactionalManager>()
        transactionalManager.transaction { tx ->
            testRepository.hentEksternIdForAlleOppgaver(tx).forEach { eksternId ->
                logger.info("eksternId $eksternId")
                logger.info(
                    "Oppgave: " + oppgaveRepository.hentNyesteOppgaveForEksternId(
                        tx,
                        Områder.K9,
                        eksternId
                    ).felter.joinToString(", ") { it.eksternId + "-" + it.verdi })
                logger.info(
                    "Pep: " + pepCache.hent(Områder.K9, eksternId, tx)
                        ?.run { "kode6-$kode6, kode7-$kode7, egenAnsatt-$egenAnsatt, oppdater-$oppdatert" })
            }
        }
    }

    private fun hentOppgaverMedSikkerhetsklassifisering(
        oppgaveQueryService: OppgaveQueryService,
        eksternId: String,
        sikkerhetsklassifiseringtype: PersonBeskyttelseType
    ): List<Any> {
        val resultat = oppgaveQueryService.query(
            QueryRequest(
                QueryTilgang.SYSTEM,
                Områder.K9,
                OppgaveQuery(
                    select = listOf(EnkelSelectFelt(område = Områder.K9, kode = "ekstern_id")),
                    filtere = listOf(
                        FeltverdiOppgavefilter(
                            område = null,
                            kode = FeltType.PERSONBESKYTTELSE.eksternId,
                            operator = EksternFeltverdiOperator.EQUALS,
                            verdi = listOf(sikkerhetsklassifiseringtype.kode)
                        ),
                        FeltverdiOppgavefilter(
                            område = Områder.K9,
                            kode = FeltType.BEHANDLINGUUID.eksternId,
                            operator = EksternFeltverdiOperator.EQUALS,
                            verdi = listOf(eksternId)
                        )
                    )
                )
            ),
        )

        return resultat
    }

    private fun lagBehandlingprosessEventMedStatus(
        eksternId: String,
        saksnummer: String,
        behandlingStatus: BehandlingStatus = BehandlingStatus.UTREDES,
        eventTid: LocalDateTime = LocalDateTime.now(),
        eventHendelse: EventHendelse = EventHendelse.BEHANDLINGSKONTROLL_EVENT
    ): K9SakEventDto {

        val objectMapper = jacksonObjectMapper()
            .dusseldorfConfigured().setPropertyNamingStrategy(PropertyNamingStrategies.LOWER_CAMEL_CASE)

        @Language("JSON") val json =
            """{
                "merknader": [],
                  "eksternId": "$eksternId",
                  "fagsystem": {
                    "kode": "K9SAK",
                    "kodeverk": "FAGSYSTEM"
                  },
                  "saksnummer": "$saksnummer",
                  "aktørId": "9906098522415",
                  "behandlingId": 1000001,
                  "eventTid": "$eventTid",
                  "eventHendelse": "$eventHendelse",
                  "behandlinStatus": "${behandlingStatus.kode}", 
                  "behandlingstidFrist": "2020-03-31",
                  "behandlingStatus": "${behandlingStatus.kode}",
                  "behandlingSteg": "INREG_AVSL",
                  "behandlendeEnhet": "0300",
                  "ytelseTypeKode": "OMP",
                  "behandlingTypeKode": "BT-002",
                  "opprettetBehandling": "2020-02-20T07:38:49",
                  "aksjonspunktKoderMedStatusListe": {
                    "5009": "OPPR"
                  },
                  "aksjonspunktTilstander": [
                    {
                        "status": {
                        "kode": "OPPR",
                        "kodeverk": "AKSJONSPUNKT_STATUS"
                    },
                    "fristTid": null,
                    "venteårsak": {
                    "kode": "-",
                    "kodeverk": "VENT_AARSAK",
                    "kanVelgesIGui": false
                    },
                    "aksjonspunktKode": "5009"
                    }
                    ]
            }"""

        return objectMapper.readValue(json, K9SakEventDto::class.java)
    }

    private fun lagPunsjBehandlingprosessEventMedStatus(
        eksternId: String,
        aktørId: String,
        eventTid: LocalDateTime = LocalDateTime.now(),
    ): K9PunsjEventDto {

        return K9PunsjEventDto(
            eksternId = UUID.fromString(eksternId),
            journalpostId = JournalpostId("1"),
            eventTid = eventTid,
            aktørId = AktørId(aktørId),
            aksjonspunktKoderMedStatusListe = mutableMapOf(),
        )
    }

    private suspend fun ventPåAntallForsøk(antall: Int, beskrivelse: String = "", f: () -> Boolean) {
        for (i in 0..antall) {
            delay(500.milliseconds)
            if (i == antall) throw IllegalStateException("Ikke oppfylt innen tidsfrist: $beskrivelse")
            if (f()) {
                logger.info("Oppfylt innen tidsfrist: $beskrivelse")
                break
            }
        }
    }
}
